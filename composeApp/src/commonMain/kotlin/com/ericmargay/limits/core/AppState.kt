package com.ericmargay.limits.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ericmargay.limits.platform.KeyValueStore
import com.ericmargay.limits.platform.createStore
import com.ericmargay.limits.platform.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pantallas de la app (sin navegación por rutas: tres destinos). */
enum class Screen { DASHBOARD, HISTORY, SETTINGS }

data class Connection(
    val label: String?,
    val source: Credential.Source,
    val expiresAt: Long?,
    val nickname: String?,
)

data class CardUi(
    val account: AccountKey,
    val usage: ProviderUsage?,
    val error: String?,
    val alert: ProviderAlert?,
    val title: String,
    val name: String?,
    val label: String?,
    val trends: Map<String, Double>,
) {
    val provider: ProviderID get() = account.provider
    val highest: UsageWindow? get() = usage?.highest
}

data class Notice(val title: String, val message: String)

/**
 * Estado observable de la app: cuentas, lecturas, errores, historial y ajustes.
 * Todo el trabajo de red ocurre fuera del hilo de UI y solo publica snapshots.
 */
class AppState(private val store: KeyValueStore = createStore()) {

    val settings = SettingsStore(store)
    private val credentials = CredentialStore(store)
    private val cache = UsageCacheStore(store)
    private val nicknames = NicknameStore(store)
    val history = HistoryStore(store, settings)
    private val http = Http()

    /** Cliente HTTP compartido (lo usan los flujos de conexión de la UI). */
    val httpClient: Http get() = http

    private val refresher = TokenRefresher(http, credentials)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    var screen by mutableStateOf(Screen.DASHBOARD)
    var usages by mutableStateOf<Map<AccountKey, ProviderUsage>>(emptyMap())
        private set
    var errors by mutableStateOf<Map<AccountKey, String>>(emptyMap())
        private set
    var errorKinds by mutableStateOf<Map<AccountKey, String>>(emptyMap())
        private set
    var connections by mutableStateOf<Map<AccountKey, Connection>>(emptyMap())
        private set
    var isRefreshing by mutableStateOf(false)
        private set
    var lastRefresh by mutableStateOf<Long?>(null)
        private set
    var demoMode by mutableStateOf(settings.demoMode)
        private set
    var filter by mutableStateOf(ProviderID.from(settings.filter))
        private set
    var notice by mutableStateOf<Notice?>(null)
    var historyTarget by mutableStateOf<AccountKey?>(null)
    var historyVersion by mutableIntStateOf(0)
        private set
    var historySize by mutableStateOf(0)
        private set

    private var demoArchive: HistoryArchive? = null

    init {
        reload()
    }

    // --------------------------------------------------------------- Lectura

    fun reload() {
        if (demoMode) {
            val now = nowMillis()
            val demo = Demo.usages(now)
            val archive = Demo.history(now)
            demoArchive = archive
            usages = demo.associateBy { it.key }
            errors = emptyMap()
            errorKinds = emptyMap()
            connections = demo.associate {
                it.key to Connection(it.account, Credential.Source.OAUTH, null, it.nickname)
            }
            lastRefresh = demo.map { it.fetchedAt }.maxOrNull() ?: now
            historySize = 0
            return
        }
        demoArchive = null
        usages = cache.loadAll()
        errors = cache.errors()
        errorKinds = cache.errorKinds()
        lastRefresh = cache.lastRefresh
        connections = credentials.all().associate { (key, credential) ->
            key to Connection(
                label = credential.accountLabel ?: usages[key]?.account,
                source = credential.source,
                expiresAt = credential.expiresAt,
                nickname = nicknames.nickname(key),
            )
        }
        historySize = history.fileSizeBytes()
    }

    val cards: List<CardUi>
        get() {
            val keys = connections.keys.sorted()
            val descriptors = keys.map { key ->
                AccountDescriptor(key, connections[key]?.nickname, connections[key]?.label)
            }
            val trends = trendsFor(keys)
            return keys.map { key ->
                val usage = usages[key]?.copy(nickname = connections[key]?.nickname)
                CardUi(
                    account = key,
                    usage = usage,
                    error = errors[key],
                    alert = alerts().firstOrNull { it.account == key || (it.account == null && it.provider == key.provider && keys.count { k -> k.provider == key.provider } == 1) },
                    title = AccountNaming.title(key, descriptors),
                    name = AccountNaming.shortName(key, descriptors),
                    label = connections[key]?.label,
                    trends = trends[key].orEmpty(),
                )
            }
        }

    fun alerts(): List<ProviderAlert> = AlertCenter.alerts(
        accounts = connections.keys.sorted(),
        usages = usages,
        messages = errors,
        kinds = errorKinds,
    )

    fun accountsOf(provider: ProviderID): List<AccountKey> =
        connections.keys.filter { it.provider == provider }.sorted()

    fun titleFor(key: AccountKey): String {
        val descriptors = connections.keys.map {
            AccountDescriptor(it, connections[it]?.nickname, connections[it]?.label)
        }
        return AccountNaming.title(key, descriptors)
    }

    fun archive(): HistoryArchive = demoArchive ?: history.load()

    fun series(account: AccountKey, since: Long? = null): List<HistorySeries> =
        archive().history(account)?.series(since) ?: emptyList()

    fun historyAccounts(): List<AccountKey> = connections.keys.sorted()

    private fun trendsFor(keys: List<AccountKey>): Map<AccountKey, Map<String, Double>> =
        archive().trends(keys)

    /** Porcentaje más alto de todas las ventanas conectadas: el titular del panel. */
    val heroWindow: UsageWindow?
        get() {
            val visible = cards.filter { filter == null || it.provider == filter }
            return visible.mapNotNull { it.usage?.highest }.maxByOrNull { it.clampedPercent }
        }

    // ------------------------------------------------------------- Refresco

    fun refresh() {
        if (demoMode || isRefreshing) return
        val accounts = credentials.accounts()
        if (accounts.isEmpty()) {
            reload()
            return
        }
        isRefreshing = true
        scope.launch {
            val results = accounts.map { key ->
                async { key to runCatching { fetchOne(key) } }
            }.awaitAll()

            val fresh = mutableListOf<ProviderUsage>()
            for ((key, result) in results) {
                result.fold(
                    onSuccess = { usage ->
                        cache.save(usage)
                        cache.setError(key, null, null)
                        fresh.add(usage)
                    },
                    onFailure = { error ->
                        cache.setError(key, error.message ?: "Error de lectura", (error as? ProviderError)?.alertKind ?: "error")
                    },
                )
            }
            if (fresh.isNotEmpty()) {
                cache.lastRefresh = nowMillis()
                if (settings.historyEnabled) history.record(fresh)
            }
            reload()
            isRefreshing = false
        }
    }

    /** Solo refresca si la última lectura tiene más de `maxAgeSeconds`. */
    fun refreshIfStale(maxAgeSeconds: Long = 180) {
        val last = lastRefresh
        if (last == null || nowMillis() - last > maxAgeSeconds * 1000 || cards.any { it.usage == null }) {
            refresh()
        }
    }

    private suspend fun fetchOne(key: AccountKey): ProviderUsage {
        val provider = Providers[key.provider] ?: throw ProviderError.BadResponse("proveedor desconocido")
        // Renueva antes de usar si el token ya caducó; tras un 401 se fuerza
        // una renovación y se reintenta una sola vez.
        var current = refresher.fresh(key)
        if (current.accountLabel == null) {
            provider.accountInfo(http, current)?.let { info ->
                current = current.copy(
                    accountLabel = info.label,
                    plan = info.plan ?: current.plan,
                )
                credentials.save(key, current)
            }
        }
        val usage = try {
            provider.fetch(http, current)
        } catch (error: ProviderError.Unauthorized) {
            current = refresher.refresh(key, current)
            provider.fetch(http, current)
        }
        return usage.copy(
            slot = if (key.isPrimary) null else key.slot,
            nickname = nicknames.nickname(key),
            account = usage.account ?: current.accountLabel,
            plan = usage.plan ?: current.plan,
        )
    }

    // -------------------------------------------------------------- Cuentas

    /** Conecta un token pegado o el JSON de credenciales de otro equipo. */
    suspend fun connectWithText(provider: ProviderID, raw: String): String? =
        connect(provider, CredentialImport.parse(provider, raw))

    suspend fun connect(provider: ProviderID, credential: Credential): String? = withContext(Dispatchers.Default) {
        val implementation = Providers[provider] ?: return@withContext "Proveedor no disponible."
        // Una sola consulta de cuenta: rellena etiqueta y plan a la vez.
        val info = runCatching { implementation.accountInfo(http, credential) }.getOrNull()
        val cred = credential.copy(
            accountLabel = credential.accountLabel ?: info?.label,
            plan = credential.plan ?: info?.plan,
        )
        val key = AccountResolver.resolve(
            provider = provider,
            label = cred.accountLabel,
            existing = credentials.all(),
            epochSeconds = nowMillis() / 1000,
        )
        credentials.save(key, cred)
        runCatching { fetchOne(key) }.fold(
            onSuccess = { usage ->
                cache.save(usage)
                cache.setError(key, null, null)
                cache.lastRefresh = nowMillis()
                if (settings.historyEnabled) history.record(listOf(usage))
                reload()
                notice = Notice(
                    title = "Cuenta conectada",
                    message = "${provider.displayName} ya aparece en tu panel de límites.",
                )
                null
            },
            onFailure = { error ->
                // La cuenta se queda guardada: reintentar o reconectar no la
                // duplica, y el panel explica qué falla.
                reload()
                error.message ?: "No se pudo leer el uso de la cuenta."
            },
        )
    }

    fun dismissNotice() {
        notice = null
    }

    fun rename(account: AccountKey, name: String?) {
        nicknames.set(account, name)
        cache.update(account) { it.copy(nickname = name?.trim()?.takeIf { it.isNotEmpty() }) }
        if (demoMode) {
            demoArchive = Demo.history(nowMillis())
            usages = Demo.usages().associateBy { it.key }
        }
        reload()
    }

    fun disconnect(account: AccountKey) {
        credentials.clear(account)
        cache.remove(account)
        nicknames.set(account, null)
        if (demoMode) {
            notice = Notice("Modo demo", "Desactiva el modo demo para gestionar cuentas reales.")
            return
        }
        reload()
    }

    // -------------------------------------------------------------- Ajustes

    fun toggleDemo(enabled: Boolean) {
        demoMode = enabled
        settings.demoMode = enabled
        reload()
    }

    fun selectFilter(provider: ProviderID?) {
        filter = provider
        settings.filter = provider?.id
    }

    fun selectHistoryAccount(account: AccountKey?) {
        historyTarget = account
    }

    fun openHistory(account: AccountKey? = null) {
        historyTarget = account
        screen = Screen.HISTORY
    }

    fun toggleHistory(enabled: Boolean) {
        settings.historyEnabled = enabled
        historyVersion += 1
    }

    fun setRetention(days: Int) {
        settings.retentionDays = days
        historyVersion += 1
    }

    fun clearHistory(account: AccountKey? = null) {
        history.clear(account)
        demoArchive = null
        historyVersion += 1
        historySize = history.fileSizeBytes()
    }

}
