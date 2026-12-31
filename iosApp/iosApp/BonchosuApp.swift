import Shared
import SwiftUI

/// Placeholder screen that proves the shared Kotlin code runs on iOS. The real UI arrives in phase 4.
@main
struct BonchosuApp: App {
    var body: some Scene {
        WindowGroup {
            Text(Money.shared.format(amount: 1_250_000, currency: Currency.idr, withSymbol: true))
                .font(.largeTitle)
        }
    }
}
