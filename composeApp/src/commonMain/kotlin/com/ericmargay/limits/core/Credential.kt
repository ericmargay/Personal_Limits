package com.ericmargay.limits.core

import com.ericmargay.limits.platform.nowMillis
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Tokens de un proveedor. */
@Serializable
data class Credential(
    val accessToken: String,
    val refreshToken: String? = null,
    /** Epoch millis. */
    val expiresAt: Long? = null,
    val scope: String? = null,
    val accountLabel: String? = null,
    /** Codex: `ChatGPT-Account-Id` obligatorio en la API de uso. */
    val accountID: String? = null,
    val plan: String? = null,
    val source: Source = Source.OAUTH,
) {
    @Serializable
    enum class Source {
        @SerialName("oauth") OAUTH,
        @SerialName("manual") MANUAL,
    }

    /** Se considera caducado 5 min antes para no competir con la fecha límite. */
    val isExpired: Boolean
        get() = expiresAt?.let { nowMillis() >= it - 300_000 } ?: false
}

/**
 * Acepta el contenido de `~/.claude/.credentials.json`, de `~/.codex/auth.json`
 * o un token suelto. Si el archivo trae refresh_token, la app lo usa para
 * renovar la sesión cuando caduque.
 */
object CredentialImport {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(provider: ProviderID, raw: String): Credential {
        val text = raw.trim()
        if (!text.startsWith("{")) {
            return Credential(accessToken = text, source = Credential.Source.MANUAL)
        }
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return Credential(accessToken = text, source = Credential.Source.MANUAL)

        return when (provider) {
            ProviderID.CLAUDE -> fromClaude(root) ?: Credential(text, source = Credential.Source.MANUAL)
            ProviderID.CODEX -> fromCodex(root) ?: Credential(text, source = Credential.Source.MANUAL)
            else -> {
                val token = root.str("accessToken") ?: root.str("access_token") ?: root.str("token")
                Credential(
                    accessToken = token ?: text,
                    accountLabel = root.str("email") ?: root.str("account"),
                    accountID = root.str("userId") ?: root.str("account_id"),
                    source = Credential.Source.MANUAL,
                )
            }
        }
    }

    private fun fromClaude(root: JsonObject): Credential? {
        val oauth = root.obj("claudeAiOauth") ?: root
        val token = oauth.str("accessToken") ?: return null
        val scopes = oauth.arr("scopes")
            ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?.joinToString(" ")
        return Credential(
            accessToken = token,
            refreshToken = oauth.str("refreshToken"),
            expiresAt = oauth.num("expiresAt")?.toLong(),
            scope = scopes,
            source = Credential.Source.MANUAL,
        )
    }

    private fun fromCodex(root: JsonObject): Credential? {
        val tokens = root.obj("tokens") ?: root
        val token = tokens.str("access_token") ?: tokens.str("accessToken") ?: return null
        return Credential(
            accessToken = token,
            refreshToken = tokens.str("refresh_token"),
            accountID = tokens.str("account_id"),
            source = Credential.Source.MANUAL,
        )
    }
}
