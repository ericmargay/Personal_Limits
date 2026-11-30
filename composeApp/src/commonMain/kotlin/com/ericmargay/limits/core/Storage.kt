package com.ericmargay.limits.core

import com.ericmargay.limits.platform.KeyValueStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val StoreJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** Tokens por cuenta. En Android/iOS se guardan en el almacén seguro del sistema. */
class CredentialStore(private val store: KeyValueStore) {
    fun accounts(): List<AccountKey> =
        index().mapNotNull { AccountKey.parse(it) }.sorted()

    fun load(key: AccountKey): Credential? =
        store.getString("cred.${key.rawValue}")?.let {
            runCatching { StoreJson.decodeFromString<Credential>(it) }.getOrNull()
        }

    fun save(key: AccountKey, credential: Credential) {
        store.putString("cred.${key.rawValue}", StoreJson.encodeToString(credential))
        val next = (index() + key.rawValue).toSet().sorted()
        store.putString(INDEX_KEY, next.joinToString("\n"))
    }

    fun clear(key: AccountKey) {
        store.remove("cred.${key.rawValue}")
        val next = (index() - key.rawValue).sorted()
        store.putString(INDEX_KEY, next.joinToString("\n"))
    }

    fun all(): List<Pair<AccountKey, Credential>> =
        accounts().mapNotNull { key -> load(key)?.let { key to it } }

    private fun index(): Set<String> =
        store.getString(INDEX_KEY)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    private companion object {
        const val INDEX_KEY = "cred.index"
    }
}

/** Última lectura correcta por cuenta, con los errores de la última consulta. */
class UsageCacheStore(private val store: KeyValueStore) {
    fun loadAll(): Map<AccountKey, ProviderUsage> {
        val raw = store.getString(USAGES_KEY) ?: return emptyMap()
        val decoded = runCatching {
            StoreJson.decodeFromString<Map<String, ProviderUsage>>(raw)
        }.getOrNull() ?: return emptyMap()
        return decoded.mapNotNull { (rawKey, usage) ->
            val key = AccountKey.parse(rawKey) ?: return@mapNotNull null
            if (key.provider != usage.provider) return@mapNotNull null
            val normalized = usage.copy(slot = if (key.isPrimary) null else key.slot)
            key to normalized
        }.toMap()
    }

    fun save(usage: ProviderUsage) {
        val all = loadAll().toMutableMap()
        all[usage.key] = usage
        persist(all)
    }

    fun update(key: AccountKey, change: (ProviderUsage) -> ProviderUsage) {
        val all = loadAll().toMutableMap()
        val current = all[key] ?: return
        all[key] = change(current)
        persist(all)
    }

    fun remove(key: AccountKey) {
        val all = loadAll().toMutableMap()
        all.remove(key)
        persist(all)
        setError(key, null, null)
    }

    private fun persist(all: Map<AccountKey, ProviderUsage>) {
        store.putString(
            USAGES_KEY,
            StoreJson.encodeToString(all.mapKeys { it.key.rawValue }),
        )
    }

    fun errors(): Map<AccountKey, String> =
        store.getString(ERRORS_KEY)?.let {
            runCatching { StoreJson.decodeFromString<Map<String, String>>(it) }.getOrNull()
        }?.mapNotNull { (raw, message) -> AccountKey.parse(raw)?.let { it to message } }
            ?.toMap() ?: emptyMap()

    fun errorKinds(): Map<AccountKey, String> =
        store.getString(KINDS_KEY)?.let {
            runCatching { StoreJson.decodeFromString<Map<String, String>>(it) }.getOrNull()
        }?.mapNotNull { (raw, kind) -> AccountKey.parse(raw)?.let { it to kind } }
            ?.toMap() ?: emptyMap()

    fun setError(key: AccountKey, message: String?, kind: String?) {
        val messages = errors().toMutableMap()
        val kinds = errorKinds().toMutableMap()
        if (message == null) messages.remove(key) else messages[key] = message
        if (message == null) kinds.remove(key) else kinds[key] = kind ?: "error"
        store.putString(
            ERRORS_KEY,
            StoreJson.encodeToString(messages.mapKeys { it.key.rawValue }),
        )
        store.putString(
            KINDS_KEY,
            StoreJson.encodeToString(kinds.mapKeys { it.key.rawValue }),
        )
    }

    var lastRefresh: Long?
        get() = store.getString(LAST_REFRESH_KEY)?.toLongOrNull()
        set(value) = store.putString(LAST_REFRESH_KEY, value?.toString())


    private companion object {
        const val USAGES_KEY = "usages.v1"
        const val ERRORS_KEY = "errors.v1"
        const val KINDS_KEY = "errorKinds.v1"
        const val LAST_REFRESH_KEY = "lastRefresh.v1"
    }
}

/** Apodos de las cuentas ("Trabajo", "Personal"). */
class NicknameStore(private val store: KeyValueStore) {
    fun nickname(key: AccountKey): String? = all()[key.rawValue]

    fun set(key: AccountKey, name: String?) {
        val names = all().toMutableMap()
        val trimmed = name?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmed == null) names.remove(key.rawValue) else names[key.rawValue] = trimmed
        store.putString(KEY, StoreJson.encodeToString(names))
    }

    private fun all(): Map<String, String> =
        store.getString(KEY)?.let {
            runCatching { StoreJson.decodeFromString<Map<String, String>>(it) }.getOrNull()
        } ?: emptyMap()

    private companion object {
        const val KEY = "accounts.nicknames.v1"
    }
}

/** Ajustes de la app. */
class SettingsStore(private val store: KeyValueStore) {
    var demoMode: Boolean
        get() = store.getString(DEMO_KEY) == "1"
        set(value) = store.putString(DEMO_KEY, if (value) "1" else "0")

    var historyEnabled: Boolean
        get() = store.getString(HISTORY_KEY) != "0"
        set(value) = store.putString(HISTORY_KEY, if (value) "1" else "0")

    var retentionDays: Int
        get() = store.getString(RETENTION_KEY)?.toIntOrNull()?.takeIf { it > 0 } ?: 90
        set(value) = store.putString(RETENTION_KEY, value.toString())

    var filter: String?
        get() = store.getString(FILTER_KEY)?.takeIf { it.isNotBlank() }
        set(value) = store.putString(FILTER_KEY, value)


    companion object {
        private const val DEMO_KEY = "settings.demo"
        private const val HISTORY_KEY = "history.enabled"
        private const val RETENTION_KEY = "history.retentionDays"
        private const val FILTER_KEY = "ui.filter"
    }
}
