package com.ericmargay.limits.core

/** Aviso visible en el panel: sesión caducada o lectura fallida. */
data class ProviderAlert(
    val provider: ProviderID?,
    val kind: Kind,
    val title: String,
    val message: String,
    val account: AccountKey? = null,
    val subject: String? = null,
) {
    enum class Kind { REAUTH, BLOCKED, DEGRADED, INFO, ERROR }

    val id: String get() = "${account?.rawValue ?: provider?.id ?: "global"}.${kind.name}"
    val needsSignIn: Boolean get() = kind == Kind.REAUTH

    val shortText: String
        get() = when (kind) {
            Kind.REAUTH -> "Inicia sesión de nuevo"
            Kind.BLOCKED -> "No disponible"
            Kind.DEGRADED -> "Datos poco fiables"
            Kind.INFO -> "Aviso"
            Kind.ERROR -> "Sin datos"
        }
}

object AlertCenter {
    /** Avisos locales a partir de los errores guardados por la última lectura. */
    fun alerts(
        accounts: List<AccountKey>,
        usages: Map<AccountKey, ProviderUsage>,
        messages: Map<AccountKey, String>,
        kinds: Map<AccountKey, String>,
    ): List<ProviderAlert> {
        val descriptors = accounts.map { key ->
            AccountDescriptor(key, usages[key]?.nickname, usages[key]?.account)
        }
        return accounts.mapNotNull { account ->
            when (kinds[account]) {
                "reauth" -> ProviderAlert(
                    provider = account.provider,
                    kind = ProviderAlert.Kind.REAUTH,
                    title = "${AccountNaming.title(account, descriptors)}: vuelve a iniciar sesión",
                    message = messages[account]
                        ?: "El proveedor ha invalidado la sesión. Conecta la cuenta de nuevo.",
                    account = account,
                    subject = AccountNaming.title(account, descriptors),
                )
                "error" -> ProviderAlert(
                    provider = account.provider,
                    kind = ProviderAlert.Kind.ERROR,
                    title = "${AccountNaming.title(account, descriptors)}: sin datos",
                    message = messages[account] ?: "No se pudo interpretar la respuesta del proveedor.",
                    account = account,
                    subject = AccountNaming.title(account, descriptors),
                )
                else -> null
            }
        }
    }
}
