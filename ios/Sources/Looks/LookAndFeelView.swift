import BlazixCore
import SwiftUI

/// The customisation hub: a live preview made of the app's real parts, and the
/// choices under it. Each section shows what it changes: the app for the theme,
/// layout, text and motion, a playing video for the player and the seek bar, and
/// the app with its mini player for that. Every change is saved at once and shows
/// in the preview and everywhere else in the same moment.
struct LookAndFeelView: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @EnvironmentObject private var prefs: PreferencesModel
    /// Kept outside the screen, so the section stays open when a choice redraws everything; it starts
    /// at Theme each time the screen is opened, as on Android.
    @AppStorage(Self.partKey) private var partName = HubPart.theme.rawValue
    private static let partKey = "lookAndFeelPart"

    /// Starts the screen at Theme: called as it is opened.
    /// Which preview a section shows: the app, the player, the mini player or captions.
    private static func previewKind(_ part: HubPart) -> String {
        switch part {
        case .player, .seekBar: "player"
        case .miniPlayer: "mini"
        case .captions: "captions"
        default: "app"
        }
    }

    static func opening() {
        UserDefaults.standard.set(HubPart.theme.rawValue, forKey: partKey)
    }

    var body: some View {
        let part = HubPart(rawValue: partName) ?? .theme
        VStack(spacing: 0) {
            ScreenHeader("Look & feel")
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Every change shows here and across the app at once.")
                        .font(TextStyle.caption).foregroundStyle(colors.muted)
                        .riseIn(0)
                    Group {
                        switch part {
                        case .player, .seekBar: PlayerPreview(style: appearance.player, seek: appearance.seekBar)
                        case .miniPlayer: PhonePreview(mini: prefs.current.miniPlayer)
                        case .captions: CaptionPreview()
                        default: PhonePreview(mini: nil)
                        }
                    }
                    // A different kind of preview cross-fades in, as on Android.
                    .id(Self.previewKind(part))
                    .transition(.opacity)
                    .frame(maxWidth: .infinity)
                    .riseIn(1)
                    ScrollView(.horizontal, showsIndicators: false) {
                        Segments(options: HubPart.allCases, selected: part, label: \.title) { chosen in
                            withAnimation(appearance.moving(.easeOut(duration: 0.28))) { partName = chosen.rawValue }
                        }
                    }
                    .riseIn(2)
                    Group {
                        switch part {
                        case .theme: ThemeChoices()
                        case .player: PlayerChoices()
                        case .seekBar: SeekBarChoices()
                        case .miniPlayer: MiniPlayerChoices()
                        case .layout: LayoutChoices()
                        case .text: TextChoices()
                        case .captions: CaptionChoices()
                        case .motion: MotionChoices()
                        }
                    }
                    .id(part)
                    .transition(.opacity)
                }
                .padding(EdgeInsets(top: 0, leading: 20, bottom: 32, trailing: 20))
            }
        }
        .background(colors.ground)
    }
}

private enum HubPart: String, CaseIterable {
    case theme, player, seekBar, miniPlayer, layout, text, captions, motion

    var title: String {
        switch self {
        case .theme: "Theme"
        case .player: "Player"
        case .seekBar: "Seek bar"
        case .miniPlayer: "Mini player"
        case .layout: "Layout"
        case .text: "Text"
        case .captions: "Captions"
        case .motion: "Motion"
        }
    }
}

/// Light or dark, pure black, and where the colour comes from. iPhone has no
/// wallpaper colour to offer, so that choice is only on Android.
private struct ThemeChoices: View {
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors

    private let modes = [ThemeMode.system, ThemeMode.light, ThemeMode.dark]
    private let accents = [
        Accent.ember, Accent.amber, Accent.sky, Accent.mint, Accent.rose, Accent.violet,
        Accent.blaze, Accent.red, Accent.teal, Accent.lime, Accent.blue, Accent.pink,
    ]
    private let sources = [
        Choice(value: ColorSource.artwork, title: "What's playing", help: "Each video tints the app with its own colour"),
        Choice(value: ColorSource.accent, title: "One accent", help: "Always the colour you pick below"),
    ]

    var body: some View {
        let appearance = theme.appearance
        VStack(alignment: .leading, spacing: 16) {
            SectionHeader(title: "Mode")
            Segments(options: modes, selected: appearance.mode, label: \.name) { mode in
                theme.update { $0.with(mode: mode) }
            }

            ToggleRow(
                title: "Pure black",
                help: "Black backgrounds in dark mode, easy on screens that light each pixel",
                isOn: Binding(get: { appearance.pureBlack }, set: { on in theme.update { $0.with(pureBlack: on) } }),
                glyph: .moon
            )
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))

            SectionHeader(title: "Colour comes from")
            ChoiceCards(options: sources, selected: appearance.colorSource) { source in
                theme.update { $0.with(colorSource: source) }
            }

            SectionHeader(title: "Accent")
            if appearance.colorSource != ColorSource.accent {
                Text("Used whenever nothing else gives a colour.").font(TextStyle.caption).foregroundStyle(colors.muted)
            }
            let flow = FlowRows(spacing: 12)
            flow {
                ForEach(accents, id: \.self) { accent in
                    Swatch(color: Color(argb: accent.argb), selected: appearance.accent == accent, label: accent.name) {
                        theme.update { $0.with(accent: accent) }
                    }
                }
            }

            AppIconChoices()
        }
    }
}

/// The app icon's look, as the system has it, kept where the header can follow it: with YouTube, the header
/// shows the service's own logo and name.
@MainActor
final class AppIconLook: ObservableObject {
    static let shared = AppIconLook()

    /// The look in use now: Classic when the system has no other icon set.
    @Published var name: String = UIApplication.shared.alternateIconName.map { $0.replacingOccurrences(of: "AppIcon-", with: "") } ?? "Classic"

    /// The look carrying the service's own logo.
    static let youtube = "YouTube"
}

/// The app's icon on the home screen, as five tiles drawn as the icons look; the chosen one ringed. The choice
/// is the system's own, read back from it, so nothing else keeps it.
private struct AppIconChoices: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var look = AppIconLook.shared

    private static let names = ["Classic", "Midnight", "Ember", "Mono", AppIconLook.youtube]

    private var chosen: String { look.name }

    var body: some View {
        if UIApplication.shared.supportsAlternateIcons {
            VStack(alignment: .leading, spacing: 12) {
                SectionHeader(title: "App icon")
                HStack(alignment: .top, spacing: 10) {
                    ForEach(Self.names, id: \.self) { name in
                        let selected = name == chosen
                        Button { pick(name) } label: {
                            VStack(spacing: 6) {
                                Image("IconPreview-\(name)")
                                    .resizable()
                                    .scaledToFit()
                                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                    .padding(selected ? 4 : 0)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: selected ? 18 : 14, style: .continuous)
                                            .strokeBorder(selected ? colors.accent : colors.line, lineWidth: selected ? 2.5 : 1)
                                    )
                                Text(name).font(TextStyle.caption).foregroundStyle(selected ? colors.text : colors.muted)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(PressStyle())
                        .accessibilityLabel("\(name) icon")
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
                Text(chosen == AppIconLook.youtube
                     ? "The icon and the app's header now say YouTube. The name under the icon stays as it is: an iPhone app can't rename itself."
                     : "The home screen shows the new icon at once.")
                    .font(TextStyle.caption).foregroundStyle(colors.muted)
            }
        }
    }

    private func pick(_ name: String) {
        guard name != chosen else { return }
        Task { @MainActor in
            do {
                try await UIApplication.shared.setAlternateIconName(name == "Classic" ? nil : "AppIcon-\(name)")
                look.name = name
                Diagnostics.shared.info(area: "look", text: "the app's icon is now \(name)")
            } catch {
                Diagnostics.shared.warn(area: "look", text: "the app's icon couldn't change to \(name): \(error.localizedDescription)")
            }
        }
    }
}

/// How the controls over a video are laid out.
private struct PlayerChoices: View {
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors

    private let options = [
        Choice(value: PlayerStyle.classic, title: "Classic", help: "Big round play, previous and next in the middle"),
        Choice(value: PlayerStyle.cinema, title: "Cinema", help: "Nothing over the picture: one row of controls along the bottom"),
        Choice(value: PlayerStyle.minimal, title: "Minimal", help: "Only play and the bar, so the picture stays clear"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Controls over the video")
            Text("Tap the preview's picture to see the controls the way they appear.")
                .font(TextStyle.caption).foregroundStyle(colors.muted)
            ChoiceCards(options: options, selected: theme.appearance.player) { style in
                theme.update { $0.with(player: style) }
            }
            CardGroup {
                ToggleRow(title: "Ambient mode", help: "The video's colours glow softly around it, as light from a screen would", isOn: Binding(
                    get: { theme.appearance.ambient },
                    set: { on in theme.update { $0.with(ambient: on) } }
                ))
            }
        }
    }
}

/// The seek bar's styles, each a card with that very bar playing inside it.
private struct SeekBarChoices: View {
    @EnvironmentObject private var theme: ThemeModel

    private let options: [(SeekBarStyle, String, String)] = [
        (SeekBarStyle.chapters, "Chapters", "The standard bar, with a gap between chapters"),
        (SeekBarStyle.slim, "Slim", "A thin line that grows a dot under your finger"),
        (SeekBarStyle.bold, "Bold", "A thick rounded bar, easy to grab"),
        (SeekBarStyle.wave, "Wave", "The played part rolls like a wave while it plays"),
        (SeekBarStyle.dot, "Dot", "Its dot always showing, so you always see where you are"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Seek bar")
            ForEach(options, id: \.1) { style, title, help in
                SeekChoice(style: style, title: title, help: help, selected: theme.appearance.seekBar == style) {
                    theme.update { $0.with(seekBar: style) }
                }
            }
        }
    }
}

private struct SeekChoice: View {
    @Environment(\.colors) private var colors
    let style: SeekBarStyle
    let title: String
    let help: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Corners.card, style: .continuous)
        Button(action: action) {
            VStack(alignment: .leading, spacing: 8) {
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
                TimelineView(.animation(minimumInterval: 0.1)) { context in
                    SeekBar(position: sampleSeconds(context.date), duration: sampleLength, chapters: sampleChapters,
                            replays: sampleReplays, playing: true, style: style) { _ in }
                }
                .padding(.vertical, 6)
                .background(Color.black, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                .allowsHitTesting(false)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(colors.surface, in: shape)
            .overlay(shape.strokeBorder(selected ? colors.accent : colors.line, lineWidth: selected ? 2 : 1))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

/// Floating or above the tabs: how a video looks once it is put away.
private struct MiniPlayerChoices: View {
    @EnvironmentObject private var prefs: PreferencesModel

    private let options = [
        Choice(value: MiniPlayer.floating, title: "Floating", help: "A small window you can move anywhere; drop it on the tabs to close it"),
        Choice(value: MiniPlayer.docked, title: "Above the tabs", help: "A bar with the title, play and close"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "When a video is put away")
            ChoiceCards(options: options, selected: prefs.current.miniPlayer) { style in
                prefs.update { $0.with(miniPlayer: style) }
            }
        }
    }
}

/// How lists of videos are laid out everywhere, and what the bottom bar says.
private struct LayoutChoices: View {
    @EnvironmentObject private var theme: ThemeModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors

    private let options = [
        Choice(value: CardLayout.large, title: "Large cards", help: "One video across the width, picture first"),
        Choice(value: CardLayout.list, title: "List", help: "Picture on the left, more videos on screen"),
        Choice(value: CardLayout.grid, title: "Grid", help: "Videos side by side, for browsing quickly"),
    ]
    private let labels = [
        Choice(value: TabLabels.always, title: "Always", help: "Every tab shows its name under its icon"),
        Choice(value: TabLabels.selected, title: "Only the open tab", help: "Quieter: the other tabs are icons only"),
        Choice(value: TabLabels.never, title: "Never", help: "Icons only, for the cleanest bar"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Lists of videos")
            ChoiceCards(options: options, selected: theme.appearance.cards) { layout in
                theme.update { $0.with(cards: layout) }
            }
            // How many videos the grid has across; Auto keeps two.
            if theme.appearance.cards == CardLayout.grid {
                SectionHeader(title: "Columns")
                let columns = (2...4).contains(theme.appearance.gridColumns) ? theme.appearance.gridColumns : 0
                Segments(options: [Int32(0), 2, 3, 4], selected: columns, label: { $0 == 0 ? "Auto" : "\($0)" }) { count in
                    theme.update { $0.with(gridColumns: count) }
                }
            }
            SectionHeader(title: "Names in the bottom bar")
            ChoiceCards(options: labels, selected: theme.appearance.tabLabels) { shown in
                theme.update { $0.with(tabLabels: shown) }
            }
            SectionHeader(title: "Tabs in the bottom bar")
            Text("Drag the handles to change their order. Home and the Library always stay.").font(TextStyle.caption).foregroundStyle(colors.muted)
            TabOrderList()
            if !theme.appearance.tabOrder.isEmpty {
                Button("Reset order") { theme.update { $0.with(tabOrder: []) } }
                    .font(TextStyle.label)
                    .foregroundStyle(colors.accent)
                    .buttonStyle(.plain)
            }
            // The tab the app opens on, of those in the bar.
            SectionHeader(title: "Opens on")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(AppTab.shown(hiding: theme.appearance.hiddenTabs, order: theme.appearance.tabOrder), id: \.self) { each in
                        Chip(label: each.title, selected: prefs.current.startTab == each.name) {
                            prefs.update { $0.with(startTab: each.name) }
                        }
                    }
                }
            }
        }
    }

}

/// The tabs of the bottom bar in their order, each with a handle to drag it up or down and, where it can be taken
/// out of the bar, its switch. The order is kept once a tab is let go.
private struct TabOrderList: View {
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors
    @State private var order: [AppTab] = []
    @State private var dragging: AppTab?
    /// How far the dragged row is from its place now, and how far its place has moved since the drag began.
    @State private var offset: CGFloat = 0
    @State private var moved: CGFloat = 0

    var body: some View {
        let shown = order.isEmpty ? AppTab.ordered(theme.appearance.tabOrder) : order
        VStack(spacing: 0) {
            ForEach(shown, id: \.self) { tab in
                row(tab)
                    .frame(height: Self.rowHeight)
                    .background(dragging == tab ? colors.raised : colors.surface)
                    .offset(y: dragging == tab ? offset : 0)
                    .zIndex(dragging == tab ? 1 : 0)
            }
        }
        .background(colors.surface)
        .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .onChange(of: theme.appearance.tabOrder, initial: true) { _, now in
            if dragging == nil { order = AppTab.ordered(now) }
        }
    }

    private func row(_ tab: AppTab) -> some View {
        HStack(spacing: 12) {
            LineIcon(.grip, size: 20)
                .foregroundStyle(colors.muted)
                .frame(width: 44, height: Self.rowHeight)
                .contentShape(Rectangle())
                .gesture(drag(tab))
                .accessibilityLabel("Move \(tab.title)")
                .accessibilityAdjustableAction { direction in
                    step(tab, by: direction == .increment ? 1 : -1)
                }
            VStack(alignment: .leading, spacing: 2) {
                Text(tab.title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                Text(Self.help(tab)).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if AppTab.alwaysShown.contains(tab) {
                Text("Always").font(TextStyle.caption).foregroundStyle(colors.muted).padding(.trailing, 14)
            } else {
                Toggle("", isOn: Binding(
                    get: { !theme.appearance.hiddenTabs.contains(tab.name) },
                    set: { shown in
                        theme.update { look in
                            let hidden = look.hiddenTabs.filter { $0 != tab.name }
                            return look.with(hiddenTabs: shown ? hidden : hidden + [tab.name])
                        }
                    }
                ))
                .labelsHidden()
                .toggleStyle(EmberToggleStyle())
                .padding(.trailing, 14)
            }
        }
    }

    /// The dragged row follows the finger; passing half a row, it takes the next place, the others moving up or down.
    private func drag(_ tab: AppTab) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { drag in
                if dragging == nil {
                    dragging = tab
                    moved = 0
                }
                offset = drag.translation.height - moved
                guard let from = order.firstIndex(of: tab) else { return }
                let steps = Int((offset / Self.rowHeight).rounded())
                let to = min(max(from + steps, 0), order.count - 1)
                guard to != from else { return }
                withAnimation(.easeOut(duration: 0.15)) { order.insert(order.remove(at: from), at: to) }
                moved += CGFloat(to - from) * Self.rowHeight
                offset = drag.translation.height - moved
            }
            .onEnded { _ in
                withAnimation(.easeOut(duration: 0.15)) {
                    dragging = nil
                    offset = 0
                }
                moved = 0
                keep()
            }
    }

    /// One place up or down, for VoiceOver.
    private func step(_ tab: AppTab, by steps: Int) {
        guard let from = order.firstIndex(of: tab) else { return }
        let to = min(max(from + steps, 0), order.count - 1)
        guard to != from else { return }
        order.insert(order.remove(at: from), at: to)
        keep()
    }

    private func keep() {
        let names = order.map(\.name)
        // The usual order is kept as none, so tabs added later still find their place.
        theme.update { $0.with(tabOrder: names == AppTab.allCases.map(\.name) ? [] : names) }
    }

    private static func help(_ tab: AppTab) -> String {
        switch tab {
        case .home: "Videos picked for you"
        case .shorts: "Short videos in a feed of their own; they still show in Home"
        case .explore: "Topics, music and what you may like"
        case .offline: "Your downloads; they also open from the Library"
        case .library: "History, playlists, downloads and settings"
        }
    }

    private static let rowHeight: CGFloat = 68
}

/// How big the words are everywhere.
private struct TextChoices: View {
    @EnvironmentObject private var theme: ThemeModel

    private let options = [
        Choice(value: TextScale.small, title: "Small", help: "More on screen at once"),
        Choice(value: TextScale.standard, title: "Standard", help: "The size the app was drawn for"),
        Choice(value: TextScale.large, title: "Large", help: "Easier to read at arm's length"),
        Choice(value: TextScale.largest, title: "Largest", help: "The biggest words, for comfortable reading"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Size of the words")
            ChoiceCards(options: options, selected: theme.appearance.text) { scale in
                theme.update { $0.with(text: scale) }
            }
        }
    }
}

/// How big captions are, and how they stand out from the picture: a preset with a tap, or the person's own
/// letters, colours and edges.
private struct CaptionChoices: View {
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors

    private let sizes = [
        Choice(value: CaptionSize.small, title: "Small", help: "Covers less of the picture"),
        Choice(value: CaptionSize.standard, title: "Standard", help: "The usual size"),
        Choice(value: CaptionSize.large, title: "Large", help: "Easier to read from the sofa"),
        Choice(value: CaptionSize.largest, title: "Largest", help: "The biggest captions"),
    ]
    private let looks = [
        Choice(value: CaptionLook.box, title: "Dark box", help: "White words on a soft dark box"),
        Choice(value: CaptionLook.shadow, title: "Shadow", help: "White words with a shadow, no box"),
        Choice(value: CaptionLook.yellow, title: "Yellow", help: "Yellow words on a dark box, the easiest to read"),
        Choice(value: CaptionLook.custom, title: "Custom", help: "Your own letters, colours and edges, chosen below"),
    ]
    private let fonts: [(CaptionFont, String)] = [
        (CaptionFont.sans, "Standard"), (CaptionFont.serif, "Serif"), (CaptionFont.mono, "Monospace"),
        (CaptionFont.casual, "Casual"), (CaptionFont.smallcaps, "Small capitals"),
    ]
    private let textColors = [
        CaptionColor.white, CaptionColor.yellow, CaptionColor.green, CaptionColor.cyan,
        CaptionColor.blue, CaptionColor.magenta, CaptionColor.red, CaptionColor.black,
    ]
    private let backgrounds = [
        CaptionColor.black, CaptionColor.white, CaptionColor.yellow, CaptionColor.green,
        CaptionColor.cyan, CaptionColor.blue, CaptionColor.magenta, CaptionColor.red,
    ]
    private let textOpacities = [CaptionOpacity.solid, CaptionOpacity.strong, CaptionOpacity.half, CaptionOpacity.faint]
    private let boxOpacities = [CaptionOpacity.clear, CaptionOpacity.faint, CaptionOpacity.half, CaptionOpacity.strong, CaptionOpacity.solid]
    private let edges: [(CaptionEdge, String)] = [
        (CaptionEdge.plain, "None"), (CaptionEdge.outline, "Outline"), (CaptionEdge.shadow, "Drop shadow"),
        (CaptionEdge.raised, "Raised"), (CaptionEdge.depressed, "Depressed"),
    ]

    var body: some View {
        let style = theme.appearance.captionStyle
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Size of captions")
            ChoiceCards(options: sizes, selected: theme.appearance.captionSize) { size in
                theme.update { $0.with(captionSize: size) }
            }
            SectionHeader(title: "How captions look")
            ChoiceCards(options: looks, selected: theme.appearance.captionLook) { look in
                theme.update { $0.withCaptionLook(look: look) }
            }
            SectionHeader(title: "Your own look")
            Text("Change any of these and the look becomes Custom.").font(TextStyle.caption).foregroundStyle(colors.muted)
            CaptionSample()
            row("Font") {
                ForEach(fonts, id: \.0) { choice in
                    Chip(label: choice.1, selected: style.font == choice.0) { change(style.with(font: choice.0)) }
                }
            }
            row("Text colour") {
                ForEach(textColors, id: \.self) { color in
                    Swatch(color: Color(argb: color.argb), selected: style.color == color, label: color.name, edged: true) {
                        change(style.with(color: color))
                    }
                }
            }
            row("Text opacity") {
                ForEach(textOpacities, id: \.self) { opacity in
                    Chip(label: "\(opacity.percent)%", selected: style.opacity == opacity) { change(style.with(opacity: opacity)) }
                }
            }
            row("Background colour") {
                ForEach(backgrounds, id: \.self) { color in
                    Swatch(color: Color(argb: color.argb), selected: style.background == color, label: color.name, edged: true) {
                        change(style.with(background: color))
                    }
                }
            }
            row("Background opacity") {
                ForEach(boxOpacities, id: \.self) { opacity in
                    Chip(label: "\(opacity.percent)%", selected: style.backgroundOpacity == opacity) { change(style.with(backgroundOpacity: opacity)) }
                }
            }
            row("Character edge") {
                ForEach(edges, id: \.0) { choice in
                    Chip(label: choice.1, selected: style.edge == choice.0) { change(style.with(edge: choice.0)) }
                }
            }
        }
    }

    /// Changing one of the rows: the look it makes, a preset should it be exactly one, otherwise Custom.
    private func change(_ next: CaptionStyle) {
        theme.update { $0.withCaptionStyle(style: next) }
    }

    /// One of the caption look's own choices: its name, and its options in as many lines as they need.
    private func row<Options: View>(_ title: String, @ViewBuilder options: () -> Options) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
            FlowRows(spacing: 8) { options() }
        }
        .padding(.top, 4)
    }
}

/// A strip of video with a caption on it, beside the rows that change it, so each change shows where it is made.
private struct CaptionSample: View {
    var body: some View {
        ZStack(alignment: .bottom) {
            // The picture fills the strip and is cut to it, whatever its own shape.
            Color.black.overlay { Thumbnail(url: Samples.videos[0].picture, radius: 0) }
            CaptionText(text: "This is how captions will look on your videos.", fullscreen: false)
                .padding(.horizontal, 24)
                .padding(.bottom, 12)
        }
        .aspectRatio(3.2, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// How much things move.
private struct MotionChoices: View {
    @EnvironmentObject private var theme: ThemeModel

    private let options = [
        Choice(value: MotionLevel.full, title: "Full", help: "Everything glides, rises and responds to touch"),
        Choice(value: MotionLevel.reduced, title: "Reduced", help: "Soft fades only, nothing slides or grows"),
        Choice(value: MotionLevel.off, title: "Off", help: "Changes happen at once"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Movement")
            ChoiceCards(options: options, selected: theme.appearance.motion) { level in
                theme.update { $0.with(motion: level) }
            }
        }
    }
}

/// A small phone showing the real app: the same feed and bottom bar, drawn at
/// full size and scaled down, so it can never drift from what the app shows.
/// With `mini`, the mini player sits over it in that style.
private struct PhonePreview: View {
    @Environment(\.colors) private var colors
    let mini: MiniPlayer?
    @State private var tab = AppTab.home
    private let scale: CGFloat = 0.56

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 26, style: .continuous)
        ZStack(alignment: .bottomTrailing) {
            VStack(spacing: 0) {
                HStack(alignment: .lastTextBaseline, spacing: 2) {
                    Text("blazix").font(TextStyle.display).foregroundStyle(colors.text)
                    Circle().fill(colors.accent).frame(width: 8, height: 8)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(EdgeInsets(top: 20, leading: 20, bottom: 12, trailing: 20))
                VideoFeed(videos: Samples.videos)
                    .padding(.horizontal, 20)
                    .frame(maxHeight: .infinity, alignment: .top)
                    .clipped()
                BottomBar(selected: $tab)
            }
            if let mini { miniPlayer(mini) }
        }
        .frame(width: 360, height: 700)
        .background(colors.ground)
        .scaleEffect(scale, anchor: .topLeading)
        .frame(width: 360 * scale, height: 700 * scale, alignment: .topLeading)
        .clipShape(shape)
        .overlay(shape.strokeBorder(colors.line, lineWidth: 2))
        .allowsHitTesting(false)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Preview of the app with these choices")
    }

    @ViewBuilder private func miniPlayer(_ style: MiniPlayer) -> some View {
        let video = Samples.videos[1]
        if style == MiniPlayer.floating {
            Thumbnail(url: video.picture, radius: Corners.small)
                .frame(width: 176, height: 99)
                .shadow(color: .black.opacity(0.4), radius: 10, y: 4)
                .padding(.trailing, 12)
                .padding(.bottom, 92)
        } else {
            HStack(spacing: 0) {
                Thumbnail(url: video.picture, radius: 0).frame(width: 114, height: 64)
                VStack(alignment: .leading, spacing: 2) {
                    Text(video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                    Text(video.channel ?? "").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                .padding(.horizontal, 12)
                Spacer(minLength: 0)
                LineIcon(.pause, size: 22).foregroundStyle(colors.text)
                LineIcon(.close, size: 20).foregroundStyle(colors.muted).padding(.horizontal, 14)
            }
            .frame(height: 64)
            .background(colors.raised)
            .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .padding(.horizontal, 8)
            .padding(.bottom, 80)
        }
    }
}

/// A video playing with the real controls over it, in the chosen layout and seek
/// bar. Tapping the picture hides and shows the controls, as in the player.
private struct PlayerPreview: View {
    let style: PlayerStyle
    let seek: SeekBarStyle
    @State private var controls = true

    var body: some View {
        ZStack {
            Color.black
            Thumbnail(url: Samples.videos[0].picture, radius: 0)
            if controls {
                TimelineView(.animation(minimumInterval: 0.1)) { context in
                    PlayerControls(
                        position: sampleSeconds(context.date),
                        duration: sampleLength,
                        playing: true,
                        loading: false,
                        live: false,
                        actions: PlayerActions(onMinimize: {}, onPrevious: {}, onFullscreen: {}, onSettings: {}, onNext: {}, onCaptions: {}),
                        fullscreen: false,
                        chapters: sampleChapters,
                        replays: sampleReplays,
                        style: style,
                        seekStyle: seek,
                        onToggle: {},
                        onSeek: { _ in }
                    )
                }
                .allowsHitTesting(false)
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .contentShape(Rectangle())
        .onTapGesture { controls.toggle() }
    }
}

/// A video with a caption on it, drawn in the chosen size and look.
private struct CaptionPreview: View {
    var body: some View {
        ZStack(alignment: .bottom) {
            Color.black
            Thumbnail(url: Samples.videos[0].picture, radius: 0)
            CaptionText(text: "This is how captions will look on your videos.", fullscreen: false)
                .padding(.horizontal, 24)
                .padding(.bottom, 16)
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// A sample video a third of the way in and moving, so a bar shows how it plays.
private let sampleLength: Double = 635

private func sampleSeconds(_ date: Date) -> Double {
    let cycle = date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 12) / 12
    return sampleLength * (0.28 + 0.2 * cycle)
}

private let sampleChapters = [
    Chapter(title: "Opening", startMs: 0, picture: nil),
    Chapter(title: "The meadow", startMs: 150_000, picture: nil),
    Chapter(title: "Troublemakers", startMs: 330_000, picture: nil),
    Chapter(title: "The plan", startMs: 480_000, picture: nil),
]

private let sampleReplays: [Float] = [0.2, 0.35, 0.3, 0.5, 0.9, 0.6, 0.4, 0.3, 0.7, 0.45, 0.3, 0.2]
