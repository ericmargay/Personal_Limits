package com.ericmargay.limits.core

import com.ericmargay.limits.platform.createHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Utilidades HTTP/JSON compartidas por los proveedores. */
class Http(val client: HttpClient = createHttpClient()) {

    private class Raw(val status: Int, val body: String, val retryAfter: String?)

    private suspend fun send(url: String, post: Boolean, block: HttpRequestBuilder.() -> Unit): Raw {
        val response: HttpResponse = try {
            if (post) client.post(url, block) else client.get(url, block)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw ProviderError.Network(error.message ?: "error de red")
        }
        val body = try {
            response.bodyAsText()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw ProviderError.Network(error.message ?: "respuesta interrumpida")
        }
        return Raw(response.status.value, body, response.headers["Retry-After"])
    }

    private fun Raw.json(): JsonObject? = runCatching {
        Json.parseToJsonElement(body).takeUnless { it is JsonNull } as? JsonObject
    }.getOrNull()

    private fun Raw.rateLimited() =
        ProviderError.RateLimited(retryAfter?.toDoubleOrNull()?.toLong())

    /** GET que espera JSON; mapea 401/403/429 a los errores del dominio. */
    suspend fun getJson(url: String, block: HttpRequestBuilder.() -> Unit = {}): JsonObject {
        val raw = send(url, post = false, block = block)
        return when (raw.status) {
            in 200..299 -> raw.json() ?: throw ProviderError.BadResponse("JSON no reconocido")
            401, 403 -> throw ProviderError.Unauthorized()
            429 -> throw raw.rateLimited()
            else -> throw ProviderError.BadResponse("HTTP ${raw.status} ${raw.body.take(120)}")
        }
    }

    /**
     * POST del endpoint de tokens. Aquí el cuerpo del error importa: un
     * `invalid_grant` con HTTP 400 significa que la cadena de refresh está
     * muerta, no que la red falle.
     */
    suspend fun postToken(url: String, block: HttpRequestBuilder.() -> Unit): JsonObject {
        val raw = send(url, post = true, block = block)
        val json = raw.json()
        if (raw.status in 200..299 && json != null) return json
        val code = json?.str("error")
        if (raw.status == 401 || raw.status == 403 || code in InvalidTokenCodes) {
            throw ProviderError.Unauthorized()
        }
        if (raw.status == 429) throw raw.rateLimited()
        val detail = json?.str("error_description") ?: code ?: raw.body.take(160)
        throw ProviderError.BadResponse("token (HTTP ${raw.status}): $detail")
    }

    /** POST tolerante (códigos de dispositivo): null si el servidor responde con error. */
    suspend fun postJson(url: String, block: HttpRequestBuilder.() -> Unit): JsonObject? {
        val raw = send(url, post = true, block = block)
        return if (raw.status in 200..299) raw.json() else null
    }

    private companion object {
        val InvalidTokenCodes = setOf("invalid_grant", "invalid_request", "invalid_scope")
    }
}

/** Codificación `application/x-www-form-urlencoded` estable y sin dependencias. */
fun formBody(fields: Map<String, String>): String =
    fields.entries.sortedBy { it.key }.joinToString("&") { (key, value) ->
        "${urlEncode(key)}=${urlEncode(value)}"
    }

private fun urlEncode(value: String): String = buildString {
    for (raw in value.encodeToByteArray()) {
        val byte = raw.toInt() and 0xFF
        val char = byte.toChar()
        val safe = char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char in "-._~"
        if (safe) {
            append(char)
        } else {
            append('%')
            append(HEX[byte shr 4])
            append(HEX[byte and 0xF])
        }
    }
}

private const val HEX = "0123456789ABCDEF"
