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
        didSet { watched = Self.progress(of: state) }
    }

    /// How far each video in the history has been watched, from 0 to 1, for the bar under its picture.
    @Published private(set) var watched: [String: Double] = [:]

    init() {
        state = store.current
        watched = Self.progress(of: store.current)
        watching = store.watch { [weak self] next in
            Task { @MainActor in
                guard let self, self.state != next else { return }
                self.state = next
            }
        }
    }

    /// Whether a feed leaves `item` out: hidden, blocked by the settings, or watched to the end when that is asked.
    func hides(_ item: any Item, rules: FeedRules, hideWatched: Bool) -> Bool {
        if state.hides(item, rules: rules) { return true }
        guard hideWatched, let video = item as? ItemVideo else { return false }
        return (watched["\(video.id)"] ?? 0) >= 0.9
    }

    /// How far `id` has been watched, or nil when it hasn't been started.
    func part(_ id: String) -> Double? { watched[id].flatMap { $0 >= 0.02 ? $0 : nil } }

    private static func progress(of state: LibraryState) -> [String: Double] {
        var found: [String: Double] = [:]
        for saved in state.history {
            if let part = saved.progress?.doubleValue { found[saved.id] = part }
        }
        return found
    }

    deinit { watching?.close() }
}
