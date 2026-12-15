import SwiftUI
import UIKit

/// Asking for a star on GitHub, twice per version at most: 10 days after a version is first opened, and once more a
/// month after it. A new version starts the count again. As in Blazify.
///
/// - The clock starts when a version is first opened, so it never asks on the day of an update, and an app opened
///   once and left never asks at all.
/// - "Star it" and "Already starred" end it for good, in this version and every later one. Tapping outside only
///   waits for the next ask.
/// - It is never shown while a video plays, and never on a launch that offered a new version.
/// - Debug builds ask on every launch when started with `-debugForceStarPrompt YES`, to see the card.
@MainActor
final class StarPrompt: ObservableObject {
    static let shared = StarPrompt()
    /// Where the star is given.
    static let repo = "https://github.com/rajendra7169/blazix"

    /// Days after a version is first opened for each of its asks.
    static let askDays: [Double] = [10, 30]

    private enum Key {
        static let version = "starPrompt.version"
        static let since = "starPrompt.versionSince"
        static let shown = "starPrompt.shownThisVersion"
        static let done = "starPrompt.done"
        static let forced = "debugForceStarPrompt"
    }

    /// True while the card should be on screen.
    @Published private(set) var showing = false

    private let defaults = UserDefaults.standard

    private init() {}

    /// A debug build started with `-debugForceStarPrompt YES` asks on every launch and remembers nothing.
    private var forced: Bool {
        #if DEBUG
        return defaults.bool(forKey: Key.forced)
        #else
        return false
        #endif
    }

    /// Whether an ask is due: [shown] asks of this version so far, the version opened at [since].
    nonisolated static func isDue(now: TimeInterval, since: TimeInterval, shown: Int) -> Bool {
        guard shown < askDays.count else { return false }
        return now >= since + askDays[shown] * 86_400
    }

    /// Records the launch and shows the card if an ask is due, unless a video plays or a new version is on offer.
    func onOpened(somethingIsPlaying: Bool, offeringUpdate: Bool) {
        if forced {
            if !offeringUpdate { showing = true }
            return
        }
        if defaults.bool(forKey: Key.done) { return }
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"
        let now = Date().timeIntervalSince1970
        if defaults.string(forKey: Key.version) != version {
            // A new version, or the first launch: start its clock, ask nothing yet.
            defaults.set(version, forKey: Key.version)
            defaults.set(now, forKey: Key.since)
            defaults.set(0, forKey: Key.shown)
            return
        }
        if somethingIsPlaying || offeringUpdate { return }
        let shown = defaults.integer(forKey: Key.shown)
        guard Self.isDue(now: now, since: defaults.double(forKey: Key.since), shown: shown) else { return }
        defaults.set(shown + 1, forKey: Key.shown)
        showing = true
    }

    /// Tapped outside: it waits for this version's next ask, if there is one.
    func dismiss() {
        showing = false
    }

    /// Starred, or already starred. Either way there is nothing left to ask.
    func stop() {
        showing = false
        if !forced { defaults.set(true, forKey: Key.done) }
    }

    /// Star it: the repository's page opens, and it never asks again.
    func open() {
        stop()
        if let url = URL(string: Self.repo) {
            UIApplication.shared.open(url)
        }
    }
}
