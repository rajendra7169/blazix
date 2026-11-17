import BlazixCore
import SwiftUI

/// The bell on Home, as on Android: the shared engine's inbox of every new video alert the phone posted, kept to
/// read again, and the count of the signed-in account's notifications on the service that came since the person
/// last looked. Views redraw whenever either changes.
@MainActor
final class InboxModel: ObservableObject {
    static let shared = InboxModel()

    let store = Inbox()
    @Published private(set) var alerts: [InboxAlert] = []
    @Published private(set) var serviceUnseen = 0
    private var watching: KotlinAutoCloseable?
    private var watchingCount: KotlinAutoCloseable?

    private init() {
        alerts = store.current
        serviceUnseen = Int(store.serviceUnseenNow)
        watching = store.watch { [weak self] next in
            Task { @MainActor in self?.alerts = next }
        }
        watchingCount = store.watchServiceUnseen { [weak self] count in
            Task { @MainActor in self?.serviceUnseen = Int(count.int32Value) }
        }
    }

    /// How many alerts are still unread.
    var unread: Int { alerts.filter { !$0.read }.count }

    /// What the bell counts: alerts not yet read, and while signed in the account's notifications new since last looked at.
    func count(signedIn: Bool) -> Int { unread + (signedIn ? serviceUnseen : 0) }

    /// Keeps `alerts` at the top of the list, as each is posted.
    func keep(_ alerts: [InboxAlert]) {
        store.keepAll(alerts: alerts)
    }

    /// Asks the service how many of the account's notifications are new, one light request at most every quarter
    /// of an hour, as the app opens and comes back to the front; signed out, the count is forgotten.
    func checkService() async {
        if Services.engine.signedIn {
            try? await Services.engine.checkNotifications(inbox: store)
        } else {
            store.forgetService()
        }
    }
}
