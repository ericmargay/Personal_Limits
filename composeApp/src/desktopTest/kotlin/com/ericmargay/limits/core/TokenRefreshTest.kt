package com.ericmargay.limits.core

import com.ericmargay.limits.platform.KeyValueStore
import com.ericmargay.limits.platform.nowMillis
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TokenRefreshTest {

    @Test
    fun renewsExpiredClaudeTokenAndRotatesRefreshToken() = runBlocking {
        val credentials = CredentialStore(MemoryStore())
        val key = AccountKey(ProviderID.CLAUDE)
        credentials.save(
            key,
            Credential(
                accessToken = "viejo",
                refreshToken = "r1",
                expiresAt = nowMillis() - 60_000,
                scope = "user:profile user:inference",
            ),
        )
        val bodies = mutableListOf<String>()
        val refresher = TokenRefresher(http { request ->
            bodies += (request.body as TextContent).text
            json(
                """{"access_token":"nuevo","refresh_token":"r2","expires_in":28800,"scope":"user:profile user:inference"}""",
            )
        }, credentials)

        val fresh = refresher.fresh(key)

        assertEquals("nuevo", fresh.accessToken)
        assertEquals("r2", fresh.refreshToken)
        assertTrue(!fresh.isExpired)
        // El par nuevo queda persistido para el siguiente arranque.
        assertEquals("nuevo", credentials.load(key)?.accessToken)
        assertEquals("r2", credentials.load(key)?.refreshToken)

        val body = bodies.single()
        assertTrue(body.contains("\"grant_type\":\"refresh_token\""), body)
        assertTrue(body.contains("\"client_id\":\"9d1c250a-e61b-44d9-88ed-5944d1962f5e\""), body)
        assertTrue(body.contains("user:profile user:inference"), body)
    }

    @Test
    fun grokUsesFormEncodingAndKeepsScope() = runBlocking {
        val credentials = CredentialStore(MemoryStore())
        val key = AccountKey(ProviderID.GROK)
        credentials.save(key, Credential("viejo", "r1", nowMillis() - 1))
        val bodies = mutableListOf<String>()
        val refresher = TokenRefresher(http { request ->
            bodies += (request.body as TextContent).text
            json("""{"access_token":"nuevo","expires_in":3600}""")
        }, credentials)

        val fresh = refresher.fresh(key)

        assertEquals("nuevo", fresh.accessToken)
        // Sin refresh_token en la respuesta se conserva el usado.
        assertEquals("r1", fresh.refreshToken)
        val body = bodies.single()
        assertTrue(body.startsWith("client_id=b1a00492-073a-47ea-816f-4c329264a828"), body)
        assertTrue(body.contains("grant_type=refresh_token"), body)
    }

    @Test
    fun invalidGrantEndsSession() = runBlocking {
        val credentials = CredentialStore(MemoryStore())
        val key = AccountKey(ProviderID.CLAUDE)
        credentials.save(key, Credential("viejo", "muerto", nowMillis() - 1))

        val error = runCatching {
            TokenRefresher(http {
                respond(
                    """{"error":"invalid_grant"}""",
                    HttpStatusCode.BadRequest,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }, credentials).fresh(key)
        }.exceptionOrNull()

        assertTrue(error is ProviderError.SessionExpired, "esperaba SessionExpired, llegó $error")
    }

    @Test
    fun staleRefreshReusesTokenAlreadyRenewedByAnotherCall() = runBlocking {
        val credentials = CredentialStore(MemoryStore())
        val key = AccountKey(ProviderID.CODEX)
        val stale = Credential("viejo", "r1", nowMillis() - 1)
        credentials.save(key, stale)
        var requests = 0
        val refresher = TokenRefresher(http {
            requests += 1
            json("""{"access_token":"nuevo","expires_in":3600}""")
        }, credentials)

        refresher.fresh(key)
        // Segundo intento con la credencial vieja (otra pantalla, otro refresco):
        // no debe gastar otra vez el refresh token.
        val again = refresher.refresh(key, stale)

        assertEquals("nuevo", again.accessToken)
        assertEquals(1, requests)
    }

    @Test
    fun manualTokenWithoutRefreshTokenAsksForANewOne() = runBlocking {
        val credentials = CredentialStore(MemoryStore())
        val key = AccountKey(ProviderID.CLAUDE)
        credentials.save(
            key,
            Credential("pegado", refreshToken = null, expiresAt = nowMillis() - 1, source = Credential.Source.MANUAL),
        )
        var requests = 0
        val refresher = TokenRefresher(http { requests += 1; json("{}") }, credentials)

        val error = runCatching { refresher.fresh(key) }.exceptionOrNull()

        assertTrue(error is ProviderError.ManualTokenExpired, "esperaba ManualTokenExpired, llegó $error")
        assertEquals(0, requests)
    }
}

private fun http(handler: io.ktor.client.engine.mock.MockRequestHandler): Http {
    val engine = MockEngine(handler)
    return Http(HttpClient(engine))
}

private fun io.ktor.client.engine.mock.MockRequestHandleScope.json(body: String) =
    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

private class MemoryStore : KeyValueStore {
    private val values = mutableMapOf<String, String>()

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }
}
