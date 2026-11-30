import Foundation
import WidgetKit

/// Orquesta una actualización completa: estado remoto + todas las cuentas
/// conectadas, guarda en la caché compartida, avisa al widget y envía al ESP32.
enum UsageRefresher {
    struct Outcome: Sendable {
        var usages: [AccountKey: ProviderUsage]
        var errors: [AccountKey: String]
    }

    @discardableResult
    static func refreshAll(allowTokenRefresh: Bool, reloadWidgets: Bool = true) async -> Outcome {
        async let statusRefresh: Void = StatusService.refresh()

        let accounts = CredentialStore.accounts
        var outcome = Outcome(usages: UsageCache.loadAll(), errors: [:])

        // Olvida lecturas de cuentas ya desconectadas.
        for key in outcome.usages.keys where !accounts.contains(key) {
            outcome.usages[key] = nil
            UsageCache.remove(key)
        }

        var fresh: [ProviderUsage] = []
        await withTaskGroup(of: (AccountKey, Result<ProviderUsage, Error>).self) { group in
            for account in accounts {
                let provider = ProviderRegistry.provider(for: account.provider)
                group.addTask {
                    do {
                        return (account, .success(try await provider.fetchUsage(account: account,
                                                                                 allowTokenRefresh: allowTokenRefresh)))
                    } catch {
                        return (account, .failure(error))
                    }
                }
            }
            for await (account, result) in group {
                switch result {
                case .success(let usage):
                    UsageCache.save(usage)
                    UsageCache.setError(nil, for: account)
                    outcome.usages[account] = usage
                    fresh.append(usage)
                case .failure(let error):
                    let message = error.localizedDescription
                    let kind = (error as? ProviderError)?.alertKind ?? "error"
                    UsageCache.setError(message, kind: kind, for: account)
                    outcome.errors[account] = message
                }
            }
        }
        // Solo lecturas recién obtenidas: lo que venía de la caché ya está guardado.
        UsageHistory.record(fresh)

        _ = await statusRefresh
        UsageCache.lastRefresh = Date()
        UsageCache.language = UsageCache.currentLanguage
        await AlertNotifier.notifyNewAlerts(connected: accounts)

        if DeviceSettings.isEnabled, !outcome.usages.isEmpty {
            await pushToDevice(outcome.usages)
        }
        if reloadWidgets {
            WidgetCenter.shared.reloadAllTimelines()
        }
        return outcome
    }

    static func pushToDevice(_ usages: [AccountKey: ProviderUsage]) async {
        do {
            try await ESP32Client.push(usages, host: DeviceSettings.host)
            DeviceSettings.lastPushAt = Date()
            DeviceSettings.lastPushError = nil
        } catch {
            DeviceSettings.lastPushError = error.localizedDescription
        }
    }
}
