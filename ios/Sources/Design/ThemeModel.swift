import BlazixCore
import SwiftUI

/// The saved look-and-feel choices, from the shared engine's store. The store
/// keeps them in the system's own settings and calls back on every change, so
/// views redraw when anything changes, here or in the Look & Feel hub.
@MainActor
final class ThemeModel: ObservableObject {
    private let store = AppearanceStore()
    private var watching: KotlinAutoCloseable?

    @Published private(set) var appearance: Appearance

    init() {
        appearance = store.current
        watching = store.watch { [weak self] next in
            DispatchQueue.main.async {
                guard let self, self.appearance != next else { return }
                self.appearance = next
            }
        }
    }

    deinit { watching?.close() }

    /// Saves a change. The new choices apply at once, inside whatever animation
    /// the caller is running, so a switch glides instead of jumping.
    func update(_ change: (Appearance) -> Appearance) {
        let next = change(appearance)
        appearance = next
        store.update { _ in next }
    }

    /// The colours for these choices, with the system's own light or dark when the mode follows it.
    func colors(systemIsDark: Bool) -> ThemeColors {
        ThemeColors(appearance.palette(systemIsDark: systemIsDark, artworkSeed: nil, wallpaperSeed: nil))
    }
}

extension Appearance {
    /// A copy with some choices changed, the Swift way to call Kotlin's copy.
    func with(
        mode: ThemeMode? = nil,
        pureBlack: Bool? = nil,
        colorSource: ColorSource? = nil,
        accent: Accent? = nil,
        cards: CardLayout? = nil,
        motion: MotionLevel? = nil
    ) -> Appearance {
        doCopy(
            mode: mode ?? self.mode,
            pureBlack: pureBlack ?? self.pureBlack,
            colorSource: colorSource ?? self.colorSource,
            accent: accent ?? self.accent,
            miniPlayer: miniPlayer,
            seekBar: seekBar,
            popup: popup,
            player: player,
            cards: cards ?? self.cards,
            motion: motion ?? self.motion
        )
    }
}
