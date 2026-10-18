import BlazixCore
import SwiftUI

/// The library kept on this phone, from the shared engine's store: history,
/// likes, watch later, follows, saved playlists and searches. Views redraw
/// whenever it changes, here or on any other screen.
@MainActor
final class LibraryModel: ObservableObject {
    let store = LibraryStore()
    private var watching: KotlinAutoCloseable?

    @Published private(set) var state: LibraryState

    init() {
        state = store.current
        watching = store.watch { [weak self] next in
            Task { @MainActor in
                guard let self, self.state != next else { return }
                self.state = next
            }
        }
    }

    deinit { watching?.close() }
}
