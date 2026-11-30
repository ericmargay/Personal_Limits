package com.ericmargay.limits.core

import com.ericmargay.limits.platform.nowMillis
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Endpoint de tokens del cliente público de cada proveedor. Son los mismos
 * identificadores que usa el cliente oficial (Claude Code, Codex CLI, grok-cli),
 * así que el refresh token sirve sin client secret.
 */
private data class TokenEndpoint(
    val url: String,
    val clientId: String,
    /** xAI espera formulario; Anthropic y OpenAI, JSON. */
    val formEncoded: Boolean,
)

private fun tokenEndpoint(provider: ProviderID): TokenEndpoint? = when (provider) {
    ProviderID.CLAUDE -> TokenEndpoint(
        url = "https://platform.claude.com/v1/oauth/token",
        clientId = "9d1c250a-e61b-44d9-88ed-5944d1962f5e",
        formEncoded = false,
    )
    ProviderID.CODEX -> TokenEndpoint(
        url = "https://auth.openai.com/oauth/token",
        clientId = "app_EMoamEEZ73f0CkXaXp7hrann",
        formEncoded = false,
    )
    ProviderID.GROK -> TokenEndpoint(
        url = "https://auth.x.ai/oauth2/token",
        clientId = "b1a00492-073a-47ea-816f-4c329264a828",
        formEncoded = true,
    )
    ProviderID.CURSOR, ProviderID.COPILOT -> null
}

/**
 * Renueva los tokens de Claude, Codex y Grok con su refresh_token.
 *
 * El refresh token rota en cada uso, así que las renovaciones se serializan y se
 * relee el almacén dentro de la sección crítica: si otro refresco ya cambió el
 * token, se devuelve el nuevo sin gastar el refresh token dos veces.
 */
class TokenRefresher(
    private val http: Http,
    private val credentials: CredentialStore,
) {
    private val mutex = Mutex()

    /** Token utilizable ahora: se renueva antes de usarlo si ya caducó. */
    suspend fun fresh(account: AccountKey): Credential {
        val stored = credentials.load(account) ?: throw ProviderError.NotConnected()
        if (!stored.isExpired) return stored
        if (stored.refreshToken.isNullOrBlank()) {
            throw if (stored.source == Credential.Source.MANUAL) {
                ProviderError.ManualTokenExpired()
            } else {
                ProviderError.SessionExpired()
            }
        }
        return refresh(account, stored)
    }

    /** Fuerza la renovación, p. ej. tras un 401 del endpoint de uso. */
    suspend fun refresh(account: AccountKey, stale: Credential): Credential = mutex.withLock {
        val existing = credentials.load(account) ?: throw ProviderError.NotConnected()
        if (existing.accessToken != stale.accessToken) return@withLock existing

        val refreshToken = existing.refreshToken?.takeIf { it.isNotBlank() }
            ?: throw ProviderError.SessionExpired()
        val endpoint = tokenEndpoint(account.provider) ?: throw ProviderError.SessionExpired()

        val fields = buildMap {
            put("grant_type", "refresh_token")
            put("refresh_token", refreshToken)
            put("client_id", endpoint.clientId)
            // Se repite el scope CONCEDIDO (no el pedido): Claude rechaza
            // org:create_api_key con invalid_scope porque nunca lo concede.
            existing.scope?.takeIf { it.isNotEmpty() }?.let { put("scope", it) }
        }

        val response = try {
            http.postToken(endpoint.url) {
                if (endpoint.formEncoded) {
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody(formBody(fields))
                } else {
                    contentType(ContentType.Application.Json)
                    setBody(StoreJson.encodeToString(fields))
                }
            }
        } catch (error: ProviderError.Unauthorized) {
            // El refresh token ya no vale (caducado o revocado).
            throw ProviderError.SessionExpired()
        }

        val renewed = existing.withTokenResponse(response, refreshToken)
        credentials.save(account, renewed)
        renewed
    }
}

private fun Credential.withTokenResponse(response: JsonObject, refreshTokenUsed: String): Credential {
    val access = response.str("access_token")
        ?: throw ProviderError.BadResponse("respuesta de token sin access_token")

    var label = accountLabel
    var accountId = accountID
    // OpenAI manda un id_token con el correo y el id de cuenta de ChatGPT,
    // que la API de uso necesita como ChatGPT-Account-Id.
    Jwt.claims(response.str("id_token"))?.let { claims ->
        Jwt.email(claims)?.let { label = it }
        Jwt.chatGptAccountId(claims)?.let { accountId = it }
    }
    response.obj("account")?.str("email_address")?.let { label = it }

    return copy(
        accessToken = access,
        // El refresh token rota: si no viene uno nuevo se conserva el usado.
        refreshToken = response.str("refresh_token") ?: refreshTokenUsed,
        expiresAt = response.num("expires_in")?.let { nowMillis() + (it * 1000).toLong() } ?: expiresAt,
        scope = response.str("scope") ?: scope,
        accountLabel = label,
        accountID = accountId,
    )
}

/** Lectura de claims de un JWT SIN verificar la firma: solo etiquetas e ids. */
internal object Jwt {
    @OptIn(ExperimentalEncodingApi::class)
    fun claims(token: String?): JsonObject? {
        if (token.isNullOrBlank()) return null
        val payload = token.split('.').getOrNull(1) ?: return null
        return runCatching {
            val normalized = payload.replace('-', '+').replace('_', '/')
            val padding = "=".repeat((4 - normalized.length % 4) % 4)
            val bytes = Base64.decode(normalized + padding)
            Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject
        }.getOrNull()
    }

    fun email(claims: JsonObject): String? =
        claims.str("email") ?: claims.objWithSuffix("/profile")?.str("email")

    fun chatGptAccountId(claims: JsonObject): String? =
        claims.objWithSuffix("/auth")?.str("chatgpt_account_id") ?: claims.str("chatgpt_account_id")

    private fun JsonObject.objWithSuffix(suffix: String): JsonObject? =
        entries.firstOrNull { it.key.endsWith(suffix) }?.value as? JsonObject
}
