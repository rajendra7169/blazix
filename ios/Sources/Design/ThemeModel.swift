import BlazixCore
import SwiftUI

/// The saved look-and-feel choices, from the shared engine's store. The store
/// keeps them in the system's own settings and calls back on every change, so
/// views redraw when anything changes, here or in the Look & Feel hub.
@MainActor
final class ThemeModel: ObservableObject {
    let store = AppearanceStore()
    private var watching: KotlinAutoCloseable?

    @Published private(set) var appearance: Appearance {
        didSet {
            Typeface.scale = CGFloat(appearance.text.factor)
            GridColumns.follow(appearance)
        }
    }

    /// The colour the playing video's picture gives, while the colours come from what's playing; nil for the accent.
    @Published private(set) var artworkSeed: Int32?

    func setArtwork(_ seed: Int32?) {
        if artworkSeed != seed { artworkSeed = seed }
    }

    init() {
        appearance = store.current
        Typeface.scale = CGFloat(store.current.text.factor)
        GridColumns.follow(store.current)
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
        var colors = ThemeColors(appearance.palette(systemIsDark: systemIsDark, artworkSeed: artworkSeed.map { KotlinInt(value: $0) }, wallpaperSeed: nil))
        colors.textScale = CGFloat(appearance.text.factor)
        return colors
    }
}

/// How many videos a row of the grid holds: the number chosen in Look & feel, or two for Auto. Kept in step by
/// the look itself, for the rows made away from it.
enum GridColumns {
    static var count = 2
    /// Whether feeds show large cards, for what is fetched ahead to be what they will draw.
    static var largeCards = true

    static func follow(_ appearance: Appearance) {
        count = appearance.gridColumns > 0 ? Int(appearance.gridColumns) : 2
        largeCards = appearance.cards == CardLayout.large
    }
}

extension Appearance {
    /// A copy with some choices changed, the Swift way to call Kotlin's copy.
    func with(
        mode: ThemeMode? = nil,
        pureBlack: Bool? = nil,
        colorSource: ColorSource? = nil,
        accent: Accent? = nil,
        seekBar: SeekBarStyle? = nil,
        player: PlayerStyle? = nil,
        cards: CardLayout? = nil,
        motion: MotionLevel? = nil,
        text: TextScale? = nil,
        tabLabels: TabLabels? = nil,
        captionSize: CaptionSize? = nil,
        captionLook: CaptionLook? = nil,
        hiddenTabs: [String]? = nil,
        ambient: Bool? = nil,
        gridColumns: Int32? = nil,
        tabOrder: [String]? = nil,
        captionFont: CaptionFont? = nil,
        captionColor: CaptionColor? = nil,
        captionOpacity: CaptionOpacity? = nil,
        captionBackground: CaptionColor? = nil,
        captionBackgroundOpacity: CaptionOpacity? = nil,
        captionEdge: CaptionEdge? = nil
    ) -> Appearance {
        doCopy(
            mode: mode ?? self.mode,
            pureBlack: pureBlack ?? self.pureBlack,
            colorSource: colorSource ?? self.colorSource,
            accent: accent ?? self.accent,
            seekBar: seekBar ?? self.seekBar,
            popup: popup,
            player: player ?? self.player,
            cards: cards ?? self.cards,
            motion: motion ?? self.motion,
            text: text ?? self.text,
            tabLabels: tabLabels ?? self.tabLabels,
            captionSize: captionSize ?? self.captionSize,
            captionLook: captionLook ?? self.captionLook,
            hiddenTabs: hiddenTabs ?? self.hiddenTabs,
            ambient: ambient ?? self.ambient,
            gridColumns: gridColumns ?? self.gridColumns,
            tabOrder: tabOrder ?? self.tabOrder,
            captionFont: captionFont ?? self.captionFont,
            captionColor: captionColor ?? self.captionColor,
            captionOpacity: captionOpacity ?? self.captionOpacity,
            captionBackground: captionBackground ?? self.captionBackground,
            captionBackgroundOpacity: captionBackgroundOpacity ?? self.captionBackgroundOpacity,
            captionEdge: captionEdge ?? self.captionEdge
        )
    }
}

extension CaptionStyle {
    /// A copy with some caption choices changed, the Swift way to call Kotlin's copy.
    func with(
        font: CaptionFont? = nil,
        color: CaptionColor? = nil,
        opacity: CaptionOpacity? = nil,
        background: CaptionColor? = nil,
        backgroundOpacity: CaptionOpacity? = nil,
        edge: CaptionEdge? = nil
    ) -> CaptionStyle {
        doCopy(
            font: font ?? self.font,
            color: color ?? self.color,
            opacity: opacity ?? self.opacity,
            background: background ?? self.background,
            backgroundOpacity: backgroundOpacity ?? self.backgroundOpacity,
            edge: edge ?? self.edge
        )
    }
}

/// Follows what plays, for the colours that come from it, as on Android: the video playing gives them, from
/// a small copy of its picture; short videos swiped through keep the last ones, so they don't flash at every
/// one; a silent preview in a feed, or nothing playing, gives the accent again.
struct ArtworkWatch: View {
    @EnvironmentObject private var theme: ThemeModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PagePlayer
    @State private var artworkId: String?

    var body: some View {
        Color.clear
            .frame(width: 0, height: 0)
            .onChange(of: "\(playback.id ?? "")|\(sheet.video == nil)|\(playback.muted)", initial: true) { _, _ in follow() }
            .task(id: "\(artworkId ?? "")|\(theme.appearance.colorSource.name)") { await take() }
    }

    private func follow() {
        guard let playing = playback.id else {
            artworkId = nil
            return
        }
        // A short swiped to keeps the colours there were.
        if playing == ShortsNow.id { return }
        // Playing silently with nothing open in the player: a preview in a feed, which colours nothing.
        if sheet.video == nil && playback.muted {
            artworkId = nil
            return
        }
        artworkId = playing
    }

    private func take() async {
        guard theme.appearance.colorSource == ColorSource.artwork, let id = artworkId,
              let picture = URL(string: "https://i.ytimg.com/vi/\(id)/mqdefault.jpg") else {
            return theme.setArtwork(nil)
        }
        // A picture that can't be read now leaves the colours as they are; one with no colour, the accent.
        guard let found = await CardSeeds.seed(for: picture), !Task.isCancelled else { return }
        theme.setArtwork(found)
        if let seed = found {
            Diagnostics.shared.info(area: "look", text: "colours from the playing video: #\(String(format: "%06x", Int(seed) & 0xFFFFFF))")
        }
    }
}
