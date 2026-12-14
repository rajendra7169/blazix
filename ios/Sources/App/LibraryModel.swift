import BlazixCore
import SwiftUI

/// The library kept on this phone, from the shared engine's store: history,
/// likes, watch later, follows, saved playlists and searches. Views redraw
/// whenever it changes, here or on any other screen.
@MainActor
final class LibraryModel: ObservableObject {
    let store = LibraryStore()
    private var watching: KotlinAutoCloseable?

    @Published private(set) var state: LibraryState {
        didSet {
            watched = Self.progress(of: state)
            hiddenKey = Self.hiddenKey(of: state, watched: watched)
        }
    }

    /// Changes only when what feeds leave out may have changed: the videos and channels hidden, and
    /// how many videos are watched to the end; feeds make their rows again only then.
    private(set) var hiddenKey = 0

    /// How far each video in the history has been watched, from 0 to 1, for the bar under its picture.
    @Published private(set) var watched: [String: Double] = [:]

    init() {
        state = store.current
        watched = Self.progress(of: store.current)
        hiddenKey = Self.hiddenKey(of: store.current, watched: watched)
        watching = store.watch { [weak self] _ in
            // Told from whichever thread made the change, so the newest is read here rather than the one
            // told: two changes from two threads can't then arrive in the wrong order.
            let playing = LibraryWrites.isCurrent
            Task { @MainActor in self?.take(playing: playing) }
        }
    }

    /// Shows the library's newest state. The notes made again and again while a video plays, where it is every few
    /// seconds and the time watched, are shown together at most every `heldSeconds`: each one shown drew every card
    /// with a watched line, Home and the player again, mid-scroll. Anything else the person does shows at once, and
    /// takes any note held back with it. What must be exact, as where to resume, reads the store itself.
    private func take(playing: Bool) {
        let next = store.current
        guard state != next else {
            holding?.cancel()
            holding = nil
            return
        }
        if playing && Self.onlyPlaces(from: state, to: next) {
            guard holding == nil else { return }
            holding = Task { @MainActor [weak self] in
                try? await Task.sleep(for: .seconds(Self.heldSeconds))
                guard let self, !Task.isCancelled else { return }
                self.holding = nil
                let latest = self.store.current
                if self.state != latest { self.state = latest }
            }
            return
        }
        holding?.cancel()
        holding = nil
        state = next
    }

    /// The notes held back to be shown together.
    private var holding: Task<Void, Never>?
    private static let heldSeconds: Double = 20

    /// Whether `after` differs from `before` only where a playing video's notes go: the places kept in the history,
    /// in the same order, and the time watched. Lists compared here are mostly the very same ones, which compare at once.
    private static func onlyPlaces(from before: LibraryState, to after: LibraryState) -> Bool {
        let saved: Bool = before.liked == after.liked && before.watchLater == after.watchLater && before.playlists == after.playlists
        guard saved else { return false }
        let followed: Bool = before.subscriptions == after.subscriptions && before.groups == after.groups
        guard followed else { return false }
        let own: Bool = before.myPlaylists == after.myPlaylists && before.moments == after.moments && before.sounds == after.sounds
        guard own else { return false }
        let hidden: Bool = before.hiddenVideos == after.hiddenVideos && before.hiddenChannels == after.hiddenChannels
        guard hidden else { return false }
        let rest: Bool = before.searches == after.searches && before.accountHistoryHead == after.accountHistoryHead
        guard rest else { return false }
        let was = before.history
        let now = after.history
        guard was.count == now.count else { return false }
        for index in was.indices where was[index].id != now[index].id { return false }
        return true
    }

    /// Whether a feed leaves `item` out: hidden, blocked by the settings, or watched to the end when that is asked.
    func hides(_ item: any Item, rules: FeedRules, hideWatched: Bool) -> Bool {
        if state.hides(item, rules: rules) { return true }
        guard hideWatched, let video = item as? ItemVideo else { return false }
        return (watched["\(video.id)"] ?? 0) >= 0.9
    }

    /// How far `id` has been watched, or nil when it hasn't been started.
    func part(_ id: String) -> Double? { watched[id].flatMap { $0 >= 0.02 ? $0 : nil } }

    private static func hiddenKey(of state: LibraryState, watched: [String: Double]) -> Int {
        var hasher = Hasher()
        hasher.combine(state.hiddenVideos)
        hasher.combine(state.hiddenChannels)
        hasher.combine(watched.values.reduce(0) { $1 >= 0.9 ? $0 + 1 : $0 })
        return hasher.finalize()
    }

    private static func progress(of state: LibraryState) -> [String: Double] {
        var found: [String: Double] = [:]
        for saved in state.history {
            if let part = saved.progress?.doubleValue { found[saved.id] = part }
        }
        return found
    }

    deinit { watching?.close() }
}

/// Changes to the library that come again and again while a video plays, such as where it is or the time
/// watched: each saves the whole library, written out in full, which took long enough on the main thread to
/// make a list scrolled meanwhile stutter every few seconds. They are made here, one after another, instead.
enum LibraryWrites {
    private static let queue: DispatchQueue = {
        let made = DispatchQueue(label: "library-writes", qos: .utility)
        made.setSpecific(key: mark, value: true)
        return made
    }()
    private static let mark = DispatchSpecificKey<Bool>()

    static func run(_ change: @escaping () -> Void) { queue.async(execute: change) }

    /// True on this queue: the change being told is one of these, made while a video plays.
    static var isCurrent: Bool { DispatchQueue.getSpecific(key: mark) == true }
}

/// Brings the signed-in account's library to the phone's, as Android does: the whole of it as the app
/// opens and at most every ten minutes after; in between, only its history, one light request, whenever
/// the app comes back to the front, a tab changes or History opens, at most every 20 seconds, so a
/// video watched on another device shows in History and Continue watching within moments.
@MainActor
final class AccountSync {
    static let shared = AccountSync()

    private var wholeAt: Date?
    private var historyAt: Date?

    func look(_ library: LibraryStore) {
        guard Services.engine.signedIn else { return }
        let now = Date()
        if now.timeIntervalSince(wholeAt ?? .distantPast) >= Self.wholeSeconds {
            wholeAt = now
            historyAt = now
            Task { _ = try? await Services.engine.syncAccount(library: library) }
            return
        }
        guard now.timeIntervalSince(historyAt ?? .distantPast) >= Self.historySeconds else { return }
        historyAt = now
        Task { _ = try? await Services.engine.syncHistory(library: library) }
    }

    private static let wholeSeconds: Double = 10 * 60
    private static let historySeconds: Double = 20
}
