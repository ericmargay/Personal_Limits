import CoreTransferable
import SwiftUI
import UniformTypeIdentifiers

/// Periodo que se analiza en el historial.
enum HistoryRange: String, CaseIterable, Identifiable {
    case day, week, month, quarter, all

    var id: String { rawValue }

    var title: String {
        switch self {
        case .day: return String(localized: "24 h")
        case .week: return String(localized: "7 d")
        case .month: return String(localized: "30 d")
        case .quarter: return String(localized: "90 d")
        case .all: return String(localized: "Todo")
        }
    }

    func start(now: Date, earliest: Date?) -> Date {
        let start: Date
        switch self {
        case .day: start = now.addingTimeInterval(-86_400)
        case .week: start = now.addingTimeInterval(-7 * 86_400)
        case .month: start = now.addingTimeInterval(-30 * 86_400)
        case .quarter: start = now.addingTimeInterval(-90 * 86_400)
        case .all: start = earliest ?? now
        }
        // Al menos una hora para que el gráfico tenga ancho.
        return min(start, now.addingTimeInterval(-3600))
    }

    /// Tamaño de cada barra del gráfico de consumo.
    func bucketUnit(span: TimeInterval) -> Calendar.Component {
        switch self {
        case .day: return .hour
        case .all where span > 120 * 86_400: return .weekOfYear
        case .all where span <= 2 * 86_400: return .hour
        default: return .day
        }
    }

    /// El ritmo medio se expresa por día salvo en el periodo de 24 h.
    var ratePerDay: Bool { self != .day }
}

/// Lecturas del historial ya decodificadas, con las series de cada cuenta
/// calculadas una sola vez por recarga.
@MainActor
@Observable
final class HistoryModel {
    private(set) var archive = HistoryArchive()
    private(set) var now = Date()
    /// Cuentas con historial, incluidas las ya desconectadas.
    private(set) var accounts: [AccountKey] = []
    @ObservationIgnored private var cache: [AccountKey: [HistorySeries]] = [:]
    @ObservationIgnored private var names: [AccountDescriptor] = []

    func reload() {
        archive = UsageHistory.load()
        now = Date()
        accounts = archive.accounts
        names = accounts.map { key in
            AccountDescriptor(key: key, nickname: AccountNames.nickname(for: key),
                              label: archive.history(for: key)?.account)
        }
        cache = [:]
    }

    /// "Claude" o "Claude · ana".
    func title(for account: AccountKey) -> String {
        AccountNaming.title(for: account, in: names)
    }

    func series(for account: AccountKey) -> [HistorySeries] {
        if let cached = cache[account] { return cached }
        let series = archive.history(for: account)?.series() ?? []
        cache[account] = series
        return series
    }
}

struct HistoryView: View {
    @Environment(UsageStore.self) private var store
    @State private var model = HistoryModel()
    @State private var selectedAccount: AccountKey?
    @State private var selectedSeriesID: String?
    @State private var range: HistoryRange = .day
    @State private var confirmClear = false

    init(account: AccountKey? = nil) {
        _selectedAccount = State(initialValue: account)
    }

    /// La cuenta elegida si tiene historial; si no, la primera que tenga.
    private var account: AccountKey? {
        let available = model.accounts
        if let selectedAccount, available.contains(selectedAccount) { return selectedAccount }
        return available.first
    }

    var body: some View {
        content
            .navigationTitle("Historial")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        ShareLink(item: HistoryExport(archive: model.archive),
                                  preview: SharePreview("Historial de uso")) {
                            Label("Exportar CSV", systemImage: "square.and.arrow.up")
                        }
                        Button(role: .destructive) {
                            confirmClear = true
                        } label: {
                            Label("Borrar historial…", systemImage: "trash")
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("Más opciones")
                    .disabled(model.accounts.isEmpty)
                }
            }
            .onAppear { model.reload() }
            .onChange(of: store.lastRefresh) { model.reload() }
            .confirmationDialog("¿Borrar historial?", isPresented: $confirmClear, titleVisibility: .visible) {
                if let account, model.accounts.count > 1 {
                    Button("Borrar solo \(model.title(for: account))", role: .destructive) {
                        UsageHistory.clear(account)
                        didClear()
                    }
                }
                Button("Borrar todo el historial", role: .destructive) {
                    UsageHistory.clear()
                    didClear()
                }
            } message: {
                Text("Las lecturas borradas no se pueden recuperar.")
            }
    }

    @ViewBuilder
    private var content: some View {
        if let account {
            ScrollView {
                VStack(spacing: 16) {
                    if !UsageHistory.isEnabled {
                        Label("El historial está desactivado y no se guardan lecturas nuevas. Actívalo en Ajustes.",
                              systemImage: "pause.circle")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .historyCard()
                    }
                    if model.accounts.count > 1 {
                        accountPicker(selected: account)
                    }
                    Picker("Periodo", selection: $range) {
                        ForEach(HistoryRange.allCases) { range in
                            Text(range.title).tag(range)
                        }
                    }
                    .pickerStyle(.segmented)

                    accountContent(account)
                }
                .padding()
                // En iPad no se estira a todo el ancho.
                .frame(maxWidth: 720)
                .frame(maxWidth: .infinity)
            }
            .background(Color(.systemGroupedBackground))
            .refreshable { await store.refresh() }
        } else {
            ContentUnavailableView {
                Label("Aún no hay historial", systemImage: "chart.xyaxis.line")
            } description: {
                if UsageHistory.isEnabled {
                    Text("Cada lectura se guarda en este dispositivo. Vuelve tras unas cuantas actualizaciones para ver cómo cambia tu uso.")
                } else {
                    Text("El historial está desactivado. Actívalo en Ajustes para empezar a guardar lecturas.")
                }
            }
        }
    }

    private func accountPicker(selected: AccountKey) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(model.accounts) { account in
                    HistoryChip(title: model.title(for: account), symbol: account.provider.symbolName,
                                tint: UsageStyle.tint(account.provider), isSelected: account == selected) {
                        selectedAccount = account
                        selectedSeriesID = nil
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func accountContent(_ account: AccountKey) -> some View {
        let allSeries = model.series(for: account)
        let tint = UsageStyle.tint(account.provider)
        if let series = allSeries.first(where: { $0.id == selectedSeriesID }) ?? allSeries.first {
            let now = model.now
            let start = range.start(now: now, earliest: allSeries.compactMap { $0.points.first?.date }.min())
            let summary = series.summary(from: start, to: now)
            let unit = range.bucketUnit(span: now.timeIntervalSince(start))

            if allSeries.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(allSeries) { item in
                            HistoryChip(title: item.label, tint: tint, isSelected: item.id == series.id) {
                                selectedSeriesID = item.id
                            }
                        }
                    }
                }
            }

            HistoryChartCard(series: series, start: start, end: now, summary: summary, tint: tint)
            HistoryStatsGrid(series: series, summary: summary, range: range)
            HistoryBucketsCard(buckets: series.buckets(from: start, to: now, unit: unit), unit: unit, tint: tint)
            HistoryChangesCard(changes: allSeries.flatMap { $0.changes(from: start, to: now) },
                               showsLabels: allSeries.count > 1, tint: tint)
        }
    }

    private func didClear() {
        model.reload()
        store.reloadFromCache()
    }
}

// MARK: Exportar

/// CSV de todo el historial, generado solo cuando se comparte.
struct HistoryExport: Transferable {
    let archive: HistoryArchive

    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: .commaSeparatedText) { export in
            Data(HistoryCSV.make(export.archive).utf8)
        }
        .suggestedFileName("personal-limits-history.csv")
    }
}

// MARK: Piezas comunes

struct HistoryChip: View {
    let title: String
    var symbol: String? = nil
    let tint: Color
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let symbol {
                    Image(systemName: symbol)
                }
                Text(title)
                    .lineLimit(1)
            }
            .font(.subheadline.weight(.semibold))
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(Capsule().fill(isSelected ? tint.opacity(0.18) : Color(.secondarySystemGroupedBackground)))
            .overlay(Capsule().strokeBorder(isSelected ? tint.opacity(0.6) : .clear, lineWidth: 1))
            .foregroundStyle(isSelected ? tint : .primary)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

extension View {
    /// Fondo de tarjeta, igual que las del panel principal.
    func historyCard() -> some View {
        padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(Color(.secondarySystemGroupedBackground))
            )
    }
}

#Preview {
    NavigationStack {
        HistoryView()
    }
    .environment(UsageStore())
}
