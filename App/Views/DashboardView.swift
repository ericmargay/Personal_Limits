import SwiftUI

struct DashboardView: View {
    @Environment(UsageStore.self) private var store
    @State private var showDisclosure = !DisclosureState.hasSeen
    @State private var connectError: String?

    var body: some View {
        NavigationStack {
            Group {
                if store.cards.isEmpty {
                    VStack(spacing: 0) {
                        globalBanners
                        ContentUnavailableView {
                            Label("Sin proveedores", systemImage: "gauge.with.dots.needle.33percent")
                        } description: {
                            Text("Conecta Claude, Codex, Cursor, Copilot o Grok en Ajustes para ver tus límites aquí y en el widget.")
                        } actions: {
                            NavigationLink("Abrir ajustes") { SettingsView() }
                                .buttonStyle(.borderedProminent)
                        }
                    }
                } else {
                    ScrollView {
                        LazyVStack(spacing: 16) {
                            globalBanners
                            ForEach(store.cards) { card in
                                ProviderCardView(card: card, alert: store.alert(for: card.account),
                                                 trends: store.trends[card.account] ?? [:]) {
                                    reconnect(card.account)
                                }
                            }
                            footer
                        }
                        .padding()
                        // En iPad las tarjetas no se estiran a todo el ancho.
                        .frame(maxWidth: 720)
                        .frame(maxWidth: .infinity)
                    }
                    .background(Color(.systemGroupedBackground))
                    .refreshable { await store.refresh() }
                }
            }
            .navigationTitle("Límites")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    LogoWordmark()
                }
                ToolbarItem(placement: .topBarLeading) {
                    if store.isRefreshing {
                        ProgressView()
                    } else {
                        Button {
                            Task { await store.refresh() }
                        } label: {
                            Image(systemName: "arrow.clockwise")
                        }
                        .accessibilityLabel("Actualizar")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink {
                        HistoryView()
                    } label: {
                        Image(systemName: "chart.xyaxis.line")
                    }
                    .accessibilityLabel("Historial")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink {
                        SettingsView()
                    } label: {
                        Image(systemName: "gearshape")
                    }
                    .accessibilityLabel("Ajustes")
                }
            }
        }
        .task { await store.refreshIfStale() }
        .sheet(isPresented: $showDisclosure) {
            DisclosureView(mode: .firstLaunch) {
                DisclosureState.markSeen()
                showDisclosure = false
            }
            .interactiveDismissDisabled()
        }
        .sheet(item: Binding(
            get: { store.deviceCodePrompt },
            set: { if $0 == nil { store.cancelDeviceLogin() } }
        )) { prompt in
            DeviceCodeView(code: prompt.code, hasOtherAccounts: prompt.hasOtherAccounts) {
                store.cancelDeviceLogin()
            }
        }
        // Aquí y no en Ajustes: así se ve desde cualquier pantalla de la pila.
        .alert(store.connectNotice?.title ?? "", isPresented: Binding(
            get: { store.connectNotice != nil },
            set: { if !$0 { store.connectNotice = nil } }
        ), presenting: store.connectNotice) { _ in
            Button("OK", role: .cancel) {}
        } message: { notice in
            Text(notice.message)
        }
        .alert("No se pudo conectar", isPresented: Binding(
            get: { connectError != nil },
            set: { if !$0 { connectError = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(connectError ?? "")
        }
    }

    @ViewBuilder
    private var globalBanners: some View {
        ForEach(store.globalAlerts) { alert in
            AlertBannerView(alert: alert)
                .padding(.horizontal, store.cards.isEmpty ? 16 : 0)
                .padding(.top, store.cards.isEmpty ? 12 : 0)
        }
    }

    @ViewBuilder
    private var footer: some View {
        if let last = store.lastRefresh {
            Text("Actualizado hace \(last, style: .relative)")
                .font(.caption)
                .foregroundStyle(.secondary)
                .padding(.top, 4)
        }
    }

    private func reconnect(_ account: AccountKey) {
        Task {
            do {
                try await store.reconnect(account)
            } catch {
                if !ProviderSignIn.isCancellation(error) {
                    connectError = error.localizedDescription
                }
                store.reloadFromCache()
            }
        }
    }
}

#Preview {
    DashboardView()
        .environment(UsageStore())
}
