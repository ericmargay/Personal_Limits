import SwiftUI

struct SettingsView: View {
    @Environment(UsageStore.self) private var store
    @State private var busyProvider: ProviderID?
    @State private var errorMessage: String?
    @State private var showImport = false
    @State private var accountToDisconnect: AccountKey?
    @State private var accountToRename: AccountKey?
    @State private var renameText = ""
    @State private var notifyAlerts = AlertNotifier.isEnabled
    @State private var notificationsDenied = false
    @State private var historyEnabled = UsageHistory.isEnabled
    @State private var historyRetention = UsageHistory.retentionDays
    @State private var historySize = UsageHistory.fileSize
    @State private var confirmClearHistory = false

    var body: some View {
        Form {
            Section {
                ForEach(ProviderID.allCases) { provider in
                    ProviderRow(provider: provider,
                                isBusy: busyProvider == provider,
                                onConnect: { connect(provider) })
                    ForEach(store.accounts(for: provider)) { account in
                        AccountRow(account: account,
                                   onRename: {
                                       renameText = store.connections[account]?.nickname ?? ""
                                       accountToRename = account
                                   },
                                   onReconnect: { reconnect(account) },
                                   onDisconnect: { accountToDisconnect = account })
                    }
                }
                Button {
                    showImport = true
                } label: {
                    Label("Pegar credenciales de otro equipo…", systemImage: "doc.on.clipboard")
                }
            } header: {
                Text("Proveedores")
            } footer: {
                Text("Iniciar sesión abre el navegador y guarda un token de solo lectura en el llavero del dispositivo. No se envía a ningún servidor nuestro. Puedes conectar varias cuentas de un mismo proveedor: para la segunda se abre una ventana privada en la que inicias sesión con la otra cuenta.")
            }

            Section {
                NavigationLink {
                    DeviceSettingsView()
                } label: {
                    HStack {
                        Label("ESP32 / NeoPixels", systemImage: "cpu")
                        Spacer()
                        Text(DeviceSettings.isEnabled ? DeviceSettings.host : "Desactivado")
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Link(destination: StoreLinks.firmware) {
                    Label("Montarlo tú mismo (firmware en GitHub)", systemImage: "wrench.and.screwdriver")
                }
            } header: {
                Text("Dispositivo físico")
            } footer: {
                Text("Refleja tu uso con LEDs en el escritorio. El firmware es abierto y está en el repositorio, con la lista de piezas y cómo montarlo.")
            }

            Section {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                } label: {
                    HStack {
                        Label("Idioma", systemImage: "globe")
                        Spacer()
                        Text(Self.currentLanguageName)
                            .foregroundStyle(.secondary)
                        Image(systemName: "arrow.up.forward.app")
                            .font(.footnote)
                            .foregroundStyle(.tertiary)
                    }
                }
                .foregroundStyle(.primary)
            } header: {
                Text("Idioma")
            } footer: {
                Text("Se cambia en los Ajustes de iOS (Personal Limits › Idioma). La app se reinicia con el idioma nuevo.")
            }

            Section {
                if let last = store.lastRefresh {
                    LabeledContent("Última lectura") {
                        Text(last, style: .relative) + Text(" atrás")
                    }
                }
                Button {
                    Task { await store.refresh() }
                } label: {
                    if store.isRefreshing {
                        HStack { ProgressView(); Text("Actualizando…") }
                    } else {
                        Label("Actualizar ahora", systemImage: "arrow.clockwise")
                    }
                }
                .disabled(store.isRefreshing)
            } header: {
                Text("Actualización")
            } footer: {
                Text("iOS decide cuándo ejecutar la actualización en segundo plano (normalmente cada 15–60 min si usas la app con regularidad). El widget y el Apple Watch se actualizan con cada lectura.")
            }

            Section {
                NavigationLink {
                    HistoryView()
                } label: {
                    Label("Ver historial", systemImage: "chart.xyaxis.line")
                }
                Toggle(isOn: $historyEnabled) {
                    Label("Guardar historial", systemImage: "clock.arrow.circlepath")
                }
                Picker(selection: $historyRetention) {
                    ForEach(UsageHistory.retentionChoices, id: \.self) { days in
                        Text(Self.retentionText(days)).tag(days)
                    }
                } label: {
                    Label("Conservar", systemImage: "calendar")
                }
                if historySize > 0 {
                    LabeledContent {
                        Text(Int64(historySize).formatted(.byteCount(style: .file)))
                    } label: {
                        Label("Espacio usado", systemImage: "internaldrive")
                    }
                    Button(role: .destructive) {
                        confirmClearHistory = true
                    } label: {
                        Label("Borrar historial", systemImage: "trash")
                    }
                    .confirmationDialog("¿Borrar todo el historial?", isPresented: $confirmClearHistory,
                                        titleVisibility: .visible) {
                        Button("Borrar historial", role: .destructive) {
                            UsageHistory.clear()
                            historySize = UsageHistory.fileSize
                            store.reloadFromCache()
                        }
                    } message: {
                        Text("Se borrarán las lecturas guardadas de todos los proveedores. No se puede deshacer.")
                    }
                }
            } header: {
                Text("Historial")
            } footer: {
                Text("Cada lectura se guarda solo en este dispositivo para que veas cómo cambia tu uso con el tiempo. Desconectar un proveedor no borra su historial; al acortar el plazo se borran las lecturas más antiguas.")
            }

            Section {
                Link(destination: StoreLinks.privacyPolicy) {
                    Label("Política de privacidad", systemImage: "lock.shield")
                }
                Link(destination: StoreLinks.terms) {
                    Label("Términos de uso", systemImage: "doc.text")
                }
            } header: {
                Text("Privacidad")
            } footer: {
                Text("Personal Limits es gratis y no muestra anuncios. Tus tokens y lecturas nunca salen del dispositivo salvo hacia la API de cada proveedor.")
            }

            Section {
                Toggle(isOn: $notifyAlerts) {
                    Label("Avisarme si un proveedor falla", systemImage: "bell.badge")
                }
                if notifyAlerts, notificationsDenied {
                    Button("Permitir notificaciones en Ajustes de iOS") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                    .font(.footnote)
                }
                NavigationLink {
                    DisclosureView(mode: .info)
                } label: {
                    Label("Aviso sobre los datos y disponibilidad", systemImage: "exclamationmark.bubble")
                }
                Link(destination: StoreLinks.status) {
                    Label("Estado del servicio", systemImage: "waveform.path.ecg")
                }
                LabeledContent("Avisos activos", value: store.alerts.isEmpty ? String(localized: "Ninguno") : "\(store.alerts.count)")
            } header: {
                Text("Disponibilidad")
            } footer: {
                Text("Los límites se leen de endpoints no oficiales que los proveedores pueden cerrar sin aviso. Si pasa, recibirás una notificación y lo verás aquí, en el widget y en el Apple Watch.")
            }

            Section {
                Link(destination: StoreLinks.website) {
                    Label("Sitio web", systemImage: "globe")
                }
                Link(destination: StoreLinks.support) {
                    Label("Soporte y preguntas frecuentes", systemImage: "questionmark.circle")
                }
                Link(destination: StoreLinks.sourceCode) {
                    Label("Código fuente (MIT)", systemImage: "chevron.left.forwardslash.chevron.right")
                }
                LabeledContent("Versión", value: Bundle.main.versionText)
                Text("No está afiliada a Anthropic, OpenAI, Anysphere, GitHub ni xAI.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } header: {
                Text("Acerca de")
            }
        }
        .navigationTitle("Ajustes")
        .task { notificationsDenied = await AlertNotifier.authorizationStatus() == .denied }
        .onAppear { historySize = UsageHistory.fileSize }
        .onChange(of: historyEnabled) { _, enabled in
            UsageHistory.isEnabled = enabled
        }
        .onChange(of: historyRetention) { _, days in
            UsageHistory.retentionDays = days
            UsageHistory.applyRetention()
            historySize = UsageHistory.fileSize
            store.reloadFromCache()
        }
        .onChange(of: notifyAlerts) { _, enabled in
            AlertNotifier.isEnabled = enabled
            guard enabled else { return }
            Task {
                let allowed = await AlertNotifier.requestAuthorizationIfNeeded()
                notificationsDenied = !allowed
            }
        }
        .sheet(isPresented: $showImport) {
            ManualImportView()
                .environment(store)
        }
        .alert("No se pudo conectar", isPresented: Binding(
            get: { errorMessage != nil },
            set: { if !$0 { errorMessage = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(errorMessage ?? "")
        }
        .confirmationDialog(
            "¿Desconectar \(accountToDisconnect.map(store.title(for:)) ?? "")?",
            isPresented: Binding(
                get: { accountToDisconnect != nil },
                set: { if !$0 { accountToDisconnect = nil } }
            ),
            titleVisibility: .visible
        ) {
            Button("Desconectar", role: .destructive) {
                if let account = accountToDisconnect { store.disconnect(account) }
            }
        } message: {
            Text("Se borrará el token del llavero y los datos en caché de esta cuenta. Su historial se conserva.")
        }
        .alert("Nombre de la cuenta", isPresented: Binding(
            get: { accountToRename != nil },
            set: { if !$0 { accountToRename = nil } }
        )) {
            TextField("Por ejemplo, Trabajo", text: $renameText)
            Button("Guardar") {
                if let account = accountToRename { store.rename(account, to: renameText) }
            }
            Button("Cancelar", role: .cancel) {}
        } message: {
            Text("Se muestra en la app, los widgets, el Apple Watch y el ESP32. Déjalo vacío para usar el correo de la cuenta.")
        }
    }

    private static func retentionText(_ days: Int) -> String {
        days == 365 ? String(localized: "1 año") : String(localized: "\(days) días")
    }

    /// Idioma con el que se está mostrando la app, escrito en ese mismo idioma.
    private static var currentLanguageName: String {
        let code = Bundle.main.preferredLocalizations.first ?? "es"
        let name = Locale(identifier: code).localizedString(forLanguageCode: code) ?? code
        return name.prefix(1).uppercased() + name.dropFirst()
    }

    private func connect(_ provider: ProviderID) {
        signIn(provider) { try await store.addAccount(provider) }
    }

    private func reconnect(_ account: AccountKey) {
        signIn(account.provider) { try await store.reconnect(account) }
    }

    private func signIn(_ provider: ProviderID, _ action: @escaping () async throws -> Void) {
        busyProvider = provider
        Task {
            defer { busyProvider = nil }
            do {
                try await action()
            } catch {
                if !ProviderSignIn.isCancellation(error) {
                    errorMessage = error.localizedDescription
                }
            }
            store.reloadFromCache()
        }
    }
}

/// Proveedor con su botón para conectar la primera cuenta o añadir otra.
struct ProviderRow: View {
    @Environment(UsageStore.self) private var store
    let provider: ProviderID
    let isBusy: Bool
    let onConnect: () -> Void

    private var count: Int { store.accounts(for: provider).count }

    private var status: String {
        switch count {
        case 0: return String(localized: "No conectado")
        default: return String(localized: "\(count) cuentas")
        }
    }

    var body: some View {
        HStack {
            Image(systemName: provider.symbolName)
                .foregroundStyle(UsageStyle.tint(provider))
                .frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(provider.displayName)
                    .font(.body.weight(.semibold))
                Text(status)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .alignmentGuide(.listRowSeparatorLeading) { $0[.leading] }
            Spacer()
            if isBusy {
                ProgressView()
            } else if count == 0 {
                Button("Conectar", action: onConnect)
                    .buttonStyle(.borderedProminent)
            } else {
                Button(action: onConnect) {
                    Label("Añadir cuenta", systemImage: "plus")
                        .labelStyle(.titleAndIcon)
                        .lineLimit(1)
                }
                .buttonStyle(.bordered)
                .fixedSize()
            }
        }
    }
}

/// Una cuenta conectada, con su menú de acciones.
struct AccountRow: View {
    @Environment(UsageStore.self) private var store
    let account: AccountKey
    let onRename: () -> Void
    let onReconnect: () -> Void
    let onDisconnect: () -> Void

    private var connection: UsageStore.Connection? { store.connections[account] }

    /// Apodo, correo o "cuenta 2".
    private var name: String {
        connection?.nickname ?? connection?.label ?? store.shortName(for: account) ?? account.provider.displayName
    }

    private var details: String {
        var parts: [String] = []
        if connection?.nickname != nil, let label = connection?.label { parts.append(label) }
        if connection?.source == .manual { parts.append(String(localized: "token pegado")) }
        if store.alert(for: account)?.needsSignIn == true { parts.append(String(localized: "sesión caducada")) }
        return parts.joined(separator: " · ")
    }

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "person.crop.circle")
                .foregroundStyle(.secondary)
                .frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(name)
                    .lineLimit(1)
                    .alignmentGuide(.listRowSeparatorLeading) { $0[.leading] }
                if !details.isEmpty {
                    Text(details)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer()
            Menu {
                Button(action: onRename) {
                    Label("Cambiar nombre…", systemImage: "pencil")
                }
                Button(action: onReconnect) {
                    Label("Volver a iniciar sesión", systemImage: "arrow.clockwise")
                }
                Button(role: .destructive, action: onDisconnect) {
                    Label("Desconectar", systemImage: "minus.circle")
                }
            } label: {
                Image(systemName: "ellipsis.circle")
                    .font(.title3)
            }
            .accessibilityLabel("Opciones de la cuenta")
        }
        .padding(.leading, 12)
        .swipeActions {
            Button("Desconectar", role: .destructive, action: onDisconnect)
        }
    }
}

extension Bundle {
    var versionText: String {
        let version = infoDictionary?["CFBundleShortVersionString"] as? String ?? "?"
        let build = infoDictionary?["CFBundleVersion"] as? String ?? "?"
        return "\(version) (\(build))"
    }
}
