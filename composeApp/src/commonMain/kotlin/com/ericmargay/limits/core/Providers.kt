package com.ericmargay.limits.core

import com.ericmargay.limits.platform.nowMillis
import com.ericmargay.limits.platform.parseIsoMillis
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject

data class AccountInfo(val label: String?, val plan: String?)

/** Un origen de límites de uso. */
interface UsageProvider {
    val id: ProviderID

    /** Lee el uso con un token ya válido y lo convierte al modelo común. */
    suspend fun fetch(http: Http, credential: Credential): ProviderUsage

    /** Datos de cuenta opcionales (etiqueta, plan). */
    suspend fun accountInfo(http: Http, credential: Credential): AccountInfo? = null
}

// ------------------------------------------------------------------ Claude

object ClaudeProvider : UsageProvider {
    override val id = ProviderID.CLAUDE

    private const val USAGE_URL = "https://api.anthropic.com/api/oauth/usage"
    private const val PROFILE_URL = "https://api.anthropic.com/api/oauth/profile"
    private const val OAUTH_BETA = "oauth-2025-04-20"

    override suspend fun fetch(http: Http, credential: Credential): ProviderUsage {
        val root = http.getJson(USAGE_URL) {
            header("Authorization", "Bearer ${credential.accessToken}")
            header("anthropic-beta", OAUTH_BETA)
        }
        val windows = windows(root, credential.plan)
        if (windows.isEmpty()) throw ProviderError.BadResponse("sin ventanas de uso")
        return ProviderUsage(
            provider = id,
            account = credential.accountLabel,
            plan = credential.plan,
            windows = windows,
            fetchedAt = nowMillis(),
            credits = credits(root),
        )
    }

    override suspend fun accountInfo(http: Http, credential: Credential): AccountInfo? {
        val profile = runCatching {
            http.getJson(PROFILE_URL) {
                header("Authorization", "Bearer ${credential.accessToken}")
                header("anthropic-beta", OAUTH_BETA)
            }
        }.getOrNull() ?: return null
        val account = profile.obj("account") ?: return null
        val plan = when {
            account.bool("has_claude_max") == true -> "Max"
            account.bool("has_claude_pro") == true -> "Pro"
            else -> null
        }
        return AccountInfo(account.str("email_address"), plan)
    }

    /**
     * Sesión, semana y (solo en Max/Team) las ventanas por modelo, más las claves
     * antiguas `seven_day_opus` / `seven_day_sonnet`. Las claves desconocidas se ignoran.
     */
    fun windows(root: JsonObject, plan: String?): List<UsageWindow> {
        val result = mutableListOf<UsageWindow>()
        window(root.obj("five_hour"), "five_hour", "Sesión", "ventana de 5 h")?.let(result::add)
        window(root.obj("seven_day"), "seven_day", "Semana", "7 días, todos los modelos")?.let(result::add)
        if (!includesModelWindows(plan)) return result

        root.arr("model_scoped")?.forEachIndexed { index, element ->
            val entry = element as? JsonObject ?: return@forEachIndexed
            val name = entry.str("display_name") ?: "Modelo ${index + 1}"
            modelWindow(entry, name)?.let { candidate ->
                if (result.none { it.id == candidate.id }) result.add(candidate)
            }
        }
        for ((_, value) in root) {
            val list = value as? kotlinx.serialization.json.JsonArray ?: continue
            for (element in list) {
                val entry = element as? JsonObject ?: continue
                if (entry.str("kind") != "weekly_scoped") continue
                val name = entry.obj("scope")?.obj("model")?.str("display_name") ?: continue
                modelWindow(entry, name)?.let { candidate ->
                    if (result.none { it.id == candidate.id }) result.add(candidate)
                }
            }
        }
        window(root.obj("seven_day_opus"), "seven_day_opus", "Semana · Opus", "7 días")?.let(result::add)
        window(root.obj("seven_day_sonnet"), "seven_day_sonnet", "Semana · Sonnet", "7 días")?.let(result::add)
        return result
    }

    /** Los modelos con ventana propia solo están incluidos en Max/Team. */
    fun includesModelWindows(plan: String?): Boolean {
        if (plan.isNullOrEmpty()) return true
        val lower = plan.lowercase()
        return lower.contains("max") || lower.contains("team") || lower.contains("enterprise")
    }

    fun credits(root: JsonObject): CreditInfo? {
        root.obj("spend")?.let { spend ->
            if (spend.bool("enabled") != false) {
                val used = spend.obj("used")
                val limit = spend.obj("limit")
                val currency = limit?.str("currency") ?: used?.str("currency") ?: "USD"
                val usedMinor = used?.num("amount_minor")
                val limitMinor = limit?.num("amount_minor")
                if (usedMinor != null && limitMinor != null && limitMinor > 0) {
                    val exponent = (limit.num("exponent") ?: used.num("exponent") ?: 2.0).toInt()
                    val divisor = 10.0.powInt(exponent)
                    return CreditInfo(
                        used = usedMinor / divisor,
                        limit = limitMinor / divisor,
                        percent = spend.num("utilization") ?: spend.num("percent"),
                        currency = currency,
                    )
                }
                (spend.num("utilization") ?: spend.num("percent"))?.let {
                    return CreditInfo(percent = it, currency = currency)
                }
            }
        }
        root.obj("extra_usage")?.let { extra ->
            if (extra.bool("is_enabled") == true) {
                val limitMinor = extra.num("monthly_limit") ?: 0.0
                if (limitMinor > 0) {
                    val exponent = (extra.num("decimal_places") ?: 2.0).toInt()
                    val divisor = 10.0.powInt(exponent)
                    return CreditInfo(
                        used = (extra.num("used_credits") ?: 0.0) / divisor,
                        limit = limitMinor / divisor,
                        currency = extra.str("currency") ?: "USD",
                    )
                }
            }
        }
        return null
    }

    private fun modelWindow(entry: JsonObject, name: String): UsageWindow? =
        window(entry, "model_scoped.${slug(name)}", "Semana · $name", "7 días · incluido en tu plan")

    private fun window(raw: JsonObject?, id: String, label: String, detail: String?): UsageWindow? {
        val dict = raw ?: return null
        val percent = dict.num("utilization") ?: dict.num("percent") ?: return null
        return UsageWindow(
            id = id,
            label = label,
            detail = detail,
            percent = percent,
            resetsAt = parseIsoMillis(dict.str("resets_at") ?: ""),
        )
    }

    private fun slug(name: String): String =
        name.lowercase().map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
}

// ------------------------------------------------------------------- Codex

object CodexProvider : UsageProvider {
    override val id = ProviderID.CODEX

    private const val USAGE_URL = "https://chatgpt.com/backend-api/wham/usage"

    override suspend fun fetch(http: Http, credential: Credential): ProviderUsage {
        val root = http.getJson(USAGE_URL) {
            header("Authorization", "Bearer ${credential.accessToken}")
            credential.accountID?.let { header("ChatGPT-Account-Id", it) }
        }
        val rate = root.obj("rate_limit")
        val windows = listOfNotNull(
            window(rate?.obj("primary_window"), "primary"),
            window(rate?.obj("secondary_window"), "secondary"),
        )
        if (windows.isEmpty()) throw ProviderError.BadResponse("sin ventanas de uso")
        return ProviderUsage(
            provider = id,
            account = credential.accountLabel,
            plan = planTitle(root.str("plan_type")) ?: credential.plan,
            windows = windows,
            fetchedAt = nowMillis(),
        )
    }

    /** La respuesta nombra la duración de la ventana, no su nombre. */
    private fun window(raw: JsonObject?, id: String): UsageWindow? {
        if (raw == null) return null
        val percent = raw.num("used_percent") ?: return null
        val seconds = raw.num("limit_window_seconds") ?: 0.0
        var resetsAt = epochMillis(raw.num("reset_at"))
        if (resetsAt == null) {
            val after = raw.num("reset_after_seconds") ?: 0.0
            if (after > 0) resetsAt = nowMillis() + (after * 1000).toLong()
        }
        val (label, detail) = describe(seconds)
        return UsageWindow(id, label, detail, percent, resetsAt)
    }

    private fun describe(seconds: Double): Pair<String, String?> = when {
        seconds <= 0.0 -> "Uso" to null
        seconds < 86_400 -> "Sesión" to "ventana de ${(seconds / 3600).toInt()} h"
        seconds < 2_592_000 -> "Semana" to "${(seconds / 86_400).toInt()} días"
        else -> "Mes" to "${(seconds / 86_400).toInt()} días"
    }
}

// ------------------------------------------------------------------ Cursor

object CursorProvider : UsageProvider {
    override val id = ProviderID.CURSOR

    private const val USAGE_URL = "https://cursor.com/api/usage-summary"
    private const val ME_URL = "https://cursor.com/api/auth/me"

    override suspend fun fetch(http: Http, credential: Credential): ProviderUsage {
        val root = http.getJson(USAGE_URL) {
            val cookie = credential.accountID?.let { "$it%3A%3A${credential.accessToken}" }
                ?: credential.accessToken
            header("Cookie", "WorkosCursorSessionToken=$cookie")
            header("Authorization", "Bearer ${credential.accessToken}")
            header("Origin", "https://cursor.com")
        }
        val resetsAt = cycleEnd(root)
        val individual = root.obj("individualUsage")
        val plan = individual?.obj("plan")

        val windows = mutableListOf<UsageWindow>()
        val planPercent = plan?.num("totalPercentUsed")
            ?: ratio(plan?.num("used"), plan?.num("limit"))
            ?: root.num("planUsagePercent")
            ?: root.num("usagePercent")
        planPercent?.let {
            windows.add(
                UsageWindow("plan", "Plan", "ciclo de facturación", it, resetsAt),
            )
        }
        plan?.num("autoPercentUsed")?.let {
            windows.add(UsageWindow("auto", "Auto", "modelo automático", it, resetsAt))
        }
        plan?.num("apiPercentUsed")?.let {
            windows.add(UsageWindow("api", "Modelos de pago", "modelos con coste de API", it, resetsAt))
        }
        if (windows.isEmpty()) throw ProviderError.BadResponse("sin ventanas de uso")

        val credits = individual?.obj("onDemand")?.let { onDemand ->
            if (onDemand.bool("enabled") == false) return@let null
            val limit = onDemand.num("limit") ?: return@let null
            if (limit <= 0) return@let null
            CreditInfo(
                used = (onDemand.num("used") ?: 0.0) / 100,
                limit = limit / 100,
                currency = "USD",
            )
        }

        return ProviderUsage(
            provider = id,
            account = credential.accountLabel,
            plan = planTitle(root.str("membershipType")) ?: credential.plan,
            windows = windows,
            fetchedAt = nowMillis(),
            credits = credits,
        )
    }

    override suspend fun accountInfo(http: Http, credential: Credential): AccountInfo? {
        val root = runCatching {
            http.getJson(ME_URL) {
                header("Authorization", "Bearer ${credential.accessToken}")
            }
        }.getOrNull() ?: return null
        return AccountInfo(root.str("email"), null)
    }

    private fun ratio(used: Double?, limit: Double?): Double? {
        if (used == null || limit == null || limit <= 0) return null
        return used / limit * 100
    }

    private fun cycleEnd(root: JsonObject): Long? {
        for (key in listOf("billingCycleEnd", "nextResetTimestampUtc", "periodEnd")) {
            root.str(key)?.let { text ->
                parseIsoMillis(text)?.let { return it }
            }
            epochMillis(root.num(key))?.let { return it }
        }
        return null
    }
}

// ----------------------------------------------------------------- Copilot

object CopilotProvider : UsageProvider {
    override val id = ProviderID.COPILOT

    private const val USAGE_URL = "https://api.github.com/copilot_internal/user"
    private const val USER_URL = "https://api.github.com/user"

    override suspend fun fetch(http: Http, credential: Credential): ProviderUsage {
        val root = http.getJson(USAGE_URL) {
            header("Authorization", "token ${credential.accessToken}")
            header("Accept", "application/json")
            header("Editor-Version", "vscode/1.99.0")
            header("Editor-Plugin-Version", "copilot-chat/0.26.0")
            header("X-GitHub-Api-Version", "2025-04-01")
        }
        val windows = windows(root)
        if (windows.isEmpty()) {
            throw ProviderError.BadResponse("Esta cuenta no tiene cuotas de Copilot")
        }
        return ProviderUsage(
            provider = id,
            account = credential.accountLabel,
            plan = planName(root.str("copilot_plan")),
            windows = windows,
            fetchedAt = nowMillis(),
        )
    }

    override suspend fun accountInfo(http: Http, credential: Credential): AccountInfo? {
        val root = runCatching {
            http.getJson(USER_URL) { header("Authorization", "token ${credential.accessToken}") }
        }.getOrNull() ?: return null
        return AccountInfo(root.str("login")?.let { "@$it" }, null)
    }

    fun windows(root: JsonObject): List<UsageWindow> {
        val order = listOf(
            "premium_interactions" to "Premium",
            "chat" to "Chat",
            "completions" to "Autocompletado",
        )
        val result = mutableListOf<UsageWindow>()

        root.obj("quota_snapshots")?.let { snapshots ->
            val reset = parseIsoMillis(
                root.str("quota_reset_date_utc") ?: root.str("quota_reset_date") ?: "",
            )
            for ((key, label) in order) {
                val snap = snapshots.obj(key) ?: continue
                if (snap.bool("unlimited") == true) continue
                if (snap.bool("has_quota") == false) continue
                val percent = snap.num("percent_remaining")?.let { 100 - it }
                    ?: run {
                        val entitlement = snap.num("entitlement")
                        val remaining = snap.num("remaining") ?: snap.num("quota_remaining")
                        if (entitlement != null && entitlement > 0 && remaining != null) {
                            (entitlement - remaining) / entitlement * 100
                        } else {
                            null
                        }
                    }
                if (percent != null) {
                    result.add(UsageWindow(key, label, "este mes", percent, reset))
                }
            }
        }

        if (result.isEmpty()) {
            val monthly = root.obj("monthly_quotas")
            val remaining = root.obj("limited_user_quotas")
            if (monthly != null && remaining != null) {
                val reset = parseIsoMillis(root.str("limited_user_reset_date") ?: "")
                for ((key, label) in order) {
                    val total = monthly.num(key) ?: continue
                    val left = remaining.num(key) ?: continue
                    if (total <= 0) continue
                    result.add(UsageWindow(key, label, "este mes", (total - left) / total * 100, reset))
                }
            }
        }
        return result
    }

    private fun planName(raw: String?): String? = when (raw?.lowercase()) {
        null -> null
        "individual" -> "Pro"
        "individual_pro" -> "Pro+"
        "free" -> "Free"
        "business" -> "Business"
        "enterprise" -> "Enterprise"
        else -> planTitle(raw)
    }
}

/** Flujo de código de dispositivo de GitHub, el mismo cliente público de Copilot. */
object CopilotAuth {
    private const val CLIENT_ID = "Iv1.b507a08c87ecfe98"
    private const val DEVICE_CODE_URL = "https://github.com/login/device/code"
    private const val TOKEN_URL = "https://github.com/login/oauth/access_token"

    data class DeviceCode(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val intervalSeconds: Long,
        val expiresAt: Long,
    )

    suspend fun requestDeviceCode(http: Http): DeviceCode {
        val root = http.postJson(DEVICE_CODE_URL) {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody(formBody(mapOf("client_id" to CLIENT_ID, "scope" to "read:user")))
        } ?: throw ProviderError.BadResponse("GitHub no devolvió un código de dispositivo")

        val deviceCode = root.str("device_code")
        val userCode = root.str("user_code")
        if (deviceCode == null || userCode == null) {
            throw ProviderError.BadResponse("GitHub no devolvió un código de dispositivo")
        }
        return DeviceCode(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = root.str("verification_uri") ?: "https://github.com/login/device",
            intervalSeconds = (root.num("interval") ?: 5.0).toLong(),
            expiresAt = nowMillis() + ((root.num("expires_in") ?: 900.0) * 1000).toLong(),
        )
    }

    /** Sondea hasta que el usuario introduce el código. */
    suspend fun pollForToken(http: Http, code: DeviceCode): Credential {
        var interval = code.intervalSeconds
        while (nowMillis() < code.expiresAt) {
            delay(interval * 1000)
            val root = http.postJson(TOKEN_URL) {
                contentType(ContentType.Application.FormUrlEncoded)
                setBody(
                    formBody(
                        mapOf(
                            "client_id" to CLIENT_ID,
                            "device_code" to code.deviceCode,
                            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                        ),
                    ),
                )
            }
            root?.str("access_token")?.let { token ->
                var credential = Credential(accessToken = token)
                CopilotProvider.accountInfo(http, credential)?.let { info ->
                    credential = credential.copy(accountLabel = info.label)
                }
                return credential
            }
            when (root?.str("error")) {
                "slow_down" -> interval += 5
                "expired_token" -> break
                else -> Unit
            }
        }
        throw ProviderError.BadResponse("El código de GitHub caducó. Vuelve a intentarlo.")
    }
}

// -------------------------------------------------------------------- Grok

object GrokProvider : UsageProvider {
    override val id = ProviderID.GROK

    private const val USAGE_URL = "https://cli-chat-proxy.grok.com/v1/billing?format=credits"

    override suspend fun fetch(http: Http, credential: Credential): ProviderUsage {
        val root = http.getJson(USAGE_URL) {
            header("Authorization", "Bearer ${credential.accessToken}")
            header("x-xai-token-auth", "xai-grok-cli")
        }
        val config = root.obj("config")
        val used = amount(root["onDemandUsed"])
        val cap = amount(root["onDemandCap"])

        var percent = amount(config?.get("creditUsagePercent"))
        if (percent == null && used != null && cap != null && cap > 0) percent = used / cap * 100

        val period = config?.obj("currentPeriod")
        val resetsAt = date(period?.get("end")) ?: date(config?.get("billingPeriodEnd"))

        val windows = mutableListOf<UsageWindow>()
        if (percent != null) {
            windows.add(UsageWindow("credits", "Créditos", "periodo de facturación", percent, resetsAt))
        }
        if (windows.isEmpty()) throw ProviderError.BadResponse("sin ventanas de uso")

        val credits = if (used != null && cap != null && cap > 0) {
            CreditInfo(used = used, limit = cap, currency = "USD")
        } else {
            null
        }
        return ProviderUsage(
            provider = id,
            account = credential.accountLabel,
            plan = credential.plan,
            windows = windows,
            fetchedAt = nowMillis(),
            credits = credits,
        )
    }

    /** Los importes llegan como número o envueltos en `{ "val": n }`. */
    private fun amount(raw: kotlinx.serialization.json.JsonElement?): Double? {
        (raw as? JsonObject)?.let { return it.num("val") }
        return raw.asNum()
    }

    private fun date(raw: kotlinx.serialization.json.JsonElement?): Long? {
        (raw as? kotlinx.serialization.json.JsonPrimitive)?.let { primitive ->
            if (primitive.isString) parseIsoMillis(primitive.content)?.let { return it }
        }
        return epochMillis(raw.asNum())
    }
}

// ---------------------------------------------------------------- Registro

val Providers: Map<ProviderID, UsageProvider> = listOf(
    ClaudeProvider,
    CodexProvider,
    CursorProvider,
    CopilotProvider,
    GrokProvider,
).associateBy { it.id }

internal fun Double.powInt(exponent: Int): Double {
    var result = 1.0
    repeat(exponent) { result *= this }
    return result
}

/**
 * Decide a qué cuenta pertenece una credencial: reutiliza la cuenta cuyo correo
 * coincide y, si es nueva, le da el hueco libre que le toca por antigüedad.
 */
object AccountResolver {
    fun resolve(
        provider: ProviderID,
        label: String?,
        existing: List<Pair<AccountKey, Credential>>,
        epochSeconds: Long,
    ): AccountKey {
        if (!label.isNullOrBlank()) {
            existing.firstOrNull { (_, credential) -> credential.accountLabel == label }
                ?.let { return it.first }
        }
        val primary = AccountKey(provider)
        if (existing.none { it.first == primary }) return primary
        return AccountKey.newSlot(provider, existing.map { it.first }.toSet(), epochSeconds)
    }
}
