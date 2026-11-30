import SwiftUI

private struct AccountNamesKey: EnvironmentKey {
    static let defaultValue: [AccountDescriptor] = []
}

extension EnvironmentValues {
    /// Todas las cuentas conocidas, para nombrar cada una aunque la vista solo
    /// muestre algunas (un widget de una sola cuenta sigue diciendo "Claude · ana").
    var accountNames: [AccountDescriptor] {
        get { self[AccountNamesKey.self] }
        set { self[AccountNamesKey.self] = newValue }
    }
}

extension Array where Element == AccountDescriptor {
    /// "Claude" o "Claude · ana".
    func title(for usage: ProviderUsage) -> String {
        AccountNaming.title(for: usage.key, in: contains { $0.key == usage.key } ? self : self + [usage.descriptor])
    }
}
