import BlazixCore
import SwiftUI

/// The customisation hub: a live preview made of the app's real parts, and the
/// choices under it. Each section shows what it changes, on the screen of a phone
/// drawn at the top: the app for the theme, layout, text and motion, a video's page
/// for the player, the seek bar and captions, and the app with its mini player for
/// that. Every change is saved at once and shows in the preview and everywhere else
/// in the same moment.
///
/// The phone is measured for the room there is, by the same rule as on Android: above
/// the choices on an iPhone held upright or an iPad, small enough that the section tabs
/// and the first choices still show under it; beside them on a wide, low screen.
struct LookAndFeelView: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    /// Kept outside the screen, so the section stays open when a choice redraws everything; it starts
    /// at Theme each time the screen is opened, as on Android.
    @AppStorage(Self.partKey) private var partName = HubPart.theme.rawValue
    private static let partKey = "lookAndFeelPart"

    /// The margin at each side of the page.
    private static let edge: CGFloat = 20

    /// What the phone's screen shows for a section: the app, the app with its mini player, or a video's page.
    private static func screen(_ part: HubPart) -> PreviewScreen {
        switch part {
        case .player, .seekBar: .player
        case .miniPlayer: .mini
        case .captions: .captions
        default: .app
        }
    }

    /// Starts the screen at Theme: called as it is opened.
    static func opening() {
        UserDefaults.standard.set(HubPart.theme.rawValue, forKey: partKey)
    }

    var body: some View {
        let part = HubPart(rawValue: partName) ?? .theme
        VStack(spacing: 0) {
            ScreenHeader("Look & feel")
            GeometryReader { room in
                let phone = PhoneMockupKt.phoneMockupFor(width: Float(room.size.width - Self.edge * 2), height: Float(room.size.height))
                if phone.beside {
                    HStack(alignment: .top, spacing: 0) {
                        PhonePreview(phone: phone, screen: Self.screen(part))
                            .riseIn(1)
                            .frame(width: CGFloat(phone.outerWidth))
                            .frame(maxHeight: .infinity)
                            .padding(.leading, Self.edge)
                        ScrollView {
                            VStack(alignment: .leading, spacing: 18) {
                                words
                                tabsAndChoices(part)
                            }
                            .padding(EdgeInsets(top: 0, leading: Self.edge, bottom: 32, trailing: Self.edge))
                        }
                    }
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 18) {
                            words
                            PhonePreview(phone: phone, screen: Self.screen(part))
                                .frame(maxWidth: .infinity)
                                .riseIn(1)
                            tabsAndChoices(part)
                        }
                        .padding(EdgeInsets(top: 0, leading: Self.edge, bottom: 32, trailing: Self.edge))
                    }
                }
            }
        }
        .background(colors.ground)
    }

    private var words: some View {
        Text("Every change shows here and across the app at once.")
            .font(TextStyle.caption).foregroundStyle(colors.muted)
            .riseIn(0)
    }

    /// The section tabs, and the open section's choices under them.
    @ViewBuilder private func tabsAndChoices(_ part: HubPart) -> some View {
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

/// The app icon's look, as the system has it.
@MainActor
final class AppIconLook: ObservableObject {
    static let shared = AppIconLook()

    /// The looks on offer, in the order the page shows them; Classic is the app's own icon.
    static let names = ["Classic", "Midnight", "Ember", "Mono"]

    /// The look in use now: Classic when the system has no other icon set, or one the app no longer has.
    @Published var name: String = AppIconLook.known(UIApplication.shared.alternateIconName) ?? "Classic"

    /// The look an icon name stands for, if it is one of [names].
    private static func known(_ iconName: String?) -> String? {
        guard let look = iconName?.replacingOccurrences(of: "AppIcon-", with: "") else { return nil }
        return names.contains(look) ? look : nil
    }

    /// Puts the app's own icon back when the system still has one set that an update has taken out of the app.
    static func dropGoneIcon() async {
        let app = UIApplication.shared
        guard app.supportsAlternateIcons, let set = app.alternateIconName, known(set) == nil else { return }
        do {
            try await app.setAlternateIconName(nil)
            shared.name = "Classic"
            Diagnostics.shared.info(area: "look", text: "the app's icon \(set) is no longer in the app; it is Classic again")
        } catch {
            Diagnostics.shared.warn(area: "look", text: "the app's icon couldn't go back to Classic: \(error.localizedDescription)")
        }
    }
}

/// The app's icon on the home screen, as four tiles drawn as the icons look; the chosen one ringed. The choice
/// is the system's own, read back from it, so nothing else keeps it.
private struct AppIconChoices: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var look = AppIconLook.shared

    private static let names = AppIconLook.names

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
                Text("The home screen shows the new icon at once.")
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
        case .explore: "Recent searches, music and topics"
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

/// What the phone's screen shows: the app, the app with its mini player, or a video's page with its controls or a caption.
private enum PreviewScreen: Hashable {
    case app, mini, player, captions
}

/// The phone at the top of the page, drawn to `phone`'s measure, with the app on its screen as the section
/// shows it. The phone stays still while its screen fades from one to the next. Tapping the video on the
/// player's page hides and shows its controls, as in the player.
private struct PhonePreview: View {
    @EnvironmentObject private var prefs: PreferencesModel
    let phone: PhoneMockup
    let screen: PreviewScreen
    @State private var controls = true

    var body: some View {
        PhoneFrame(phone: phone) {
            Group {
                switch screen {
                case .app: HomeMock(mini: nil)
                case .mini: HomeMock(mini: prefs.current.miniPlayer)
                case .player: WatchMock(controls: controls, caption: false) { controls.toggle() }
                case .captions: WatchMock(controls: false, caption: true, onTap: nil)
                }
            }
            .id(screen)
            .transition(.opacity)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Preview of the app with these choices")
        .accessibilityAction(named: controls ? "Hide the controls" : "Show the controls") {
            if screen == .player { controls.toggle() }
        }
    }
}

/// A modern iPhone drawn to `phone`'s measure: a slightly lighter rim round a thin black bezel, large
/// corners that follow the screen's, the Dynamic Island, the action button and volume buttons on its
/// left and the side button on its right, and a soft shadow under it. `screen` is laid out on a usual
/// phone's screen, `canvasWidth` points wide, and scaled to fit, so the app inside keeps every
/// proportion and nothing in it is cut off.
private struct PhoneFrame<Screen: View>: View {
    let phone: PhoneMockup
    @ViewBuilder let screen: () -> Screen

    var body: some View {
        let rim = CGFloat(phone.rim)
        let bodyWidth = CGFloat(phone.bodyWidth)
        let bodyHeight = CGFloat(phone.bodyHeight)
        let depth = CGFloat(phone.buttonDepth)
        ZStack(alignment: .topLeading) {
            sideButton(left: true, top: 0.17, length: 0.045)
            sideButton(left: true, top: 0.245, length: 0.08)
            sideButton(left: true, top: 0.345, length: 0.08)
            sideButton(left: false, top: 0.27, length: 0.13)
            ZStack {
                RoundedRectangle(cornerRadius: CGFloat(phone.bodyCorner), style: .continuous)
                    .fill(Self.rim)
                    .shadow(color: .black.opacity(0.32), radius: bodyWidth * 0.07, y: bodyWidth * 0.035)
                RoundedRectangle(cornerRadius: CGFloat(phone.bodyCorner) - rim, style: .continuous)
                    .fill(Self.bezel)
                    .padding(rim)
                screen()
                    .frame(width: CGFloat(phone.canvasWidth), height: CGFloat(phone.canvasHeight))
                    .scaleEffect(CGFloat(phone.scale), anchor: .topLeading)
                    .frame(width: CGFloat(phone.screenWidth), height: CGFloat(phone.screenHeight), alignment: .topLeading)
                    .clipShape(RoundedRectangle(cornerRadius: CGFloat(phone.screenCorner), style: .continuous))
            }
            .frame(width: bodyWidth, height: bodyHeight)
            .offset(x: depth)
        }
        .frame(width: CGFloat(phone.outerWidth), height: bodyHeight, alignment: .topLeading)
    }

    /// One of the side buttons, from `top` down `length`, each a share of the phone's height; tucked behind the body.
    private func sideButton(left: Bool, top: CGFloat, length: CGFloat) -> some View {
        let depth = CGFloat(phone.buttonDepth)
        let width = depth + CGFloat(phone.rim) * 2
        return RoundedRectangle(cornerRadius: depth, style: .continuous)
            .fill(Self.button)
            .frame(width: width, height: CGFloat(phone.bodyHeight) * length)
            .offset(x: left ? 0 : CGFloat(phone.outerWidth) - width, y: CGFloat(phone.bodyHeight) * top)
    }

    /// The phone's metal rim, lighter where the light catches it; the bezel inside it; and the side buttons.
    private static var rim: LinearGradient {
        LinearGradient(colors: [Self.shade(0x7A7A82), Self.shade(0x34343A), Self.shade(0x26262B), Self.shade(0x5C5C64)],
                       startPoint: .topLeading, endPoint: .bottomTrailing)
    }
    private static var bezel: Color { Self.shade(0x09090B) }

    /// An opaque colour from its red, green and blue.
    private static func shade(_ rgb: UInt32) -> Color { Color(argb: Int32(bitPattern: 0xFF00_0000 | rgb)) }
    private static var button: LinearGradient {
        LinearGradient(colors: [Self.shade(0x6A6A72), Self.shade(0x3A3A40), Self.shade(0x5A5A62)], startPoint: .top, endPoint: .bottom)
    }
}

/// The status bar's height and the home indicator's strip at the foot, on the phone's screen.
private let statusBarHeight: CGFloat = 50
private let indicatorHeight: CGFloat = 22

/// The time, the Dynamic Island and the signal, Wi-Fi and battery, in the theme's colours.
private struct StatusBar: View {
    @Environment(\.colors) private var colors

    var body: some View {
        HStack(spacing: 0) {
            Text("9:41")
                .font(Typeface.sans(15, weight: 600))
                .foregroundStyle(colors.text)
                .frame(maxWidth: .infinity)
            Capsule().fill(Color.black).frame(width: 112, height: 33)
            HStack(spacing: 5) {
                HStack(alignment: .bottom, spacing: 1.5) {
                    ForEach([4, 6, 8, 10] as [CGFloat], id: \.self) { height in
                        RoundedRectangle(cornerRadius: 1).fill(colors.text).frame(width: 3, height: height)
                    }
                }
                WifiFan().fill(colors.text).frame(width: 15, height: 11)
                HStack(spacing: 1) {
                    RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                        .strokeBorder(colors.text.opacity(0.4), lineWidth: 1)
                        .overlay(RoundedRectangle(cornerRadius: 2, style: .continuous).fill(colors.text).padding(2))
                        .frame(width: 24, height: 12)
                    RoundedRectangle(cornerRadius: 1).fill(colors.text.opacity(0.4)).frame(width: 1.5, height: 4)
                }
            }
            .frame(maxWidth: .infinity)
        }
        .padding(.top, 11)
        .frame(height: statusBarHeight, alignment: .top)
    }
}

/// The Wi-Fi mark: a dot and two bands fanning out above it, as the iPhone's status bar draws it.
private struct WifiFan: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let centre = CGPoint(x: rect.midX, y: rect.maxY)
        let reach = rect.height
        func point(_ radius: CGFloat) -> CGPoint {
            CGPoint(x: centre.x - radius * 0.7071, y: centre.y - radius * 0.7071)
        }
        // The dot nearest the centre, then two bands, each a third of the reach with a gap between.
        path.move(to: centre)
        path.addRelativeArc(center: centre, radius: reach * 0.3, startAngle: .degrees(-135), delta: .degrees(90))
        path.closeSubpath()
        for (inner, outer) in [(0.42, 0.64), (0.76, 1.0)] as [(CGFloat, CGFloat)] {
            path.move(to: point(reach * outer))
            path.addRelativeArc(center: centre, radius: reach * outer, startAngle: .degrees(-135), delta: .degrees(90))
            path.addRelativeArc(center: centre, radius: reach * inner, startAngle: .degrees(-45), delta: .degrees(-90))
            path.closeSubpath()
        }
        return path
    }
}

/// The strip at the foot of the screen with the home indicator, over `ground`.
private struct HomeIndicator: View {
    @Environment(\.colors) private var colors
    let ground: Color

    var body: some View {
        ZStack {
            ground
            Capsule().fill(colors.text.opacity(0.55)).frame(width: 120, height: 5)
        }
        .frame(height: indicatorHeight)
    }
}

/// Home as the app draws it: the header with the name or the service's logo, search and the account, the
/// topic chips, the feed in the chosen layout, and the bottom bar with the tabs kept, in their order. With
/// `mini`, the mini player sits over the feed and above the tabs in that style.
private struct HomeMock: View {
    @Environment(\.colors) private var colors
    @EnvironmentObject private var account: AccountModel
    let mini: MiniPlayer?
    @State private var tab = AppTab.home

    var body: some View {
        VStack(spacing: 0) {
            StatusBar()
            ZStack(alignment: .bottomTrailing) {
                VStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Wordmark()
                        Spacer()
                        IconButton(.search, label: "Search") {}
                        Avatar(account: account.account, size: 32).frame(width: 44, height: 44)
                    }
                    .padding(.top, 12)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            Chip(label: "All", selected: true) {}
                            ForEach(Array(allTopics.prefix(4)), id: \.self) { topic in
                                Chip(label: topic.title, selected: false) {}
                            }
                        }
                    }
                    .padding(.top, 12)
                    .padding(.bottom, 10)
                    VideoFeed(videos: Samples.videos + Samples.moreVideos)
                }
                .padding(.horizontal, 20)
                // At its own height, running on past the tabs as a feed does, so no picture is squeezed to fit. The frame
                // under it needs its minimum of 0: with only a maximum, a frame takes its content's height when that is
                // taller, and the whole screen grew to the feed's length with only its middle showing on the phone.
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, minHeight: 0, maxHeight: .infinity, alignment: .topLeading)
                .clipped()
                if let mini { miniPlayer(mini) }
            }
            BottomBar(selected: $tab)
            HomeIndicator(ground: colors.bar)
        }
        .background(colors.ground)
        .allowsHitTesting(false)
    }

    /// The mini player, placed and sized as the player puts a video away.
    @ViewBuilder private func miniPlayer(_ style: MiniPlayer) -> some View {
        let video = Samples.videos[1]
        TimelineView(.animation(minimumInterval: 0.5)) { context in
            let played = sampleSeconds(context.date) / sampleLength
            if style == MiniPlayer.floating {
                let width = min(max(360 * 0.46, 150), 280)
                ZStack {
                    Thumbnail(url: video.picture, radius: 0)
                    VStack {
                        HStack {
                            Spacer()
                            floatingButton(.close, size: 15)
                        }
                        Spacer()
                        HStack {
                            floatingButton(.pause, size: 14)
                            Spacer()
                        }
                    }
                    .padding(6)
                    VStack {
                        Spacer()
                        playedLine(played, track: Color.white.opacity(0.3))
                    }
                }
                .frame(width: width, height: width * 9 / 16)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .shadow(color: .black.opacity(0.35), radius: 10, y: 4)
                .padding(.trailing, floatMargin)
                .padding(.bottom, floatGap)
            } else {
                ZStack(alignment: .bottom) {
                    HStack(spacing: 0) {
                        Thumbnail(url: video.picture, radius: 8).frame(width: miniHeight * 16 / 9, height: miniHeight)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                            Text(video.channel ?? "").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                        }
                        .padding(.horizontal, 12)
                        Spacer(minLength: 0)
                        IconButton(.pause, label: "Pause") {}
                        IconButton(.close, label: "Close", tint: colors.muted) {}
                    }
                    playedLine(played, track: colors.line)
                }
                .frame(height: miniHeight)
                .background(colors.raised)
                .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                .padding(.horizontal, 8)
                .padding(.bottom, 6)
            }
        }
    }

    /// Play or close on the floating window: white on a dark round.
    private func floatingButton(_ glyph: Glyph, size: CGFloat) -> some View {
        LineIcon(glyph, size: size)
            .foregroundStyle(.white)
            .frame(width: 28, height: 28)
            .background(Color.black.opacity(0.55), in: Circle())
    }

    /// How far the video has got, along the mini player's foot.
    private func playedLine(_ played: Double, track: Color) -> some View {
        GeometryReader { bar in
            ZStack(alignment: .leading) {
                Rectangle().fill(track)
                Rectangle().fill(colors.accent).frame(width: bar.size.width * min(max(played, 0), 1))
            }
        }
        .frame(height: 2)
    }
}

/// A video's page as the app draws it: the video under the status bar with the real controls over it in the
/// chosen layout and seek bar, or a caption in the chosen size and look; the ambient glow when it is on; and
/// under it the title, the channel with its actions and Up next. `onTap` on the picture hides and shows the
/// controls.
private struct WatchMock: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @EnvironmentObject private var prefs: PreferencesModel
    let controls: Bool
    let caption: Bool
    let onTap: (() -> Void)?

    var body: some View {
        let video = Samples.videos[0]
        let playerHeight: CGFloat = 360 * 9 / 16
        ZStack(alignment: .top) {
            colors.ground
            if appearance.ambient {
                AmbientGlow(id: video.id, storyboard: nil, playerBottom: statusBarHeight + playerHeight)
            }
            VStack(spacing: 0) {
                StatusBar()
                ZStack(alignment: .bottom) {
                    Color.black
                    Thumbnail(url: video.picture, radius: 0)
                    if caption {
                        CaptionText(text: "This is how captions will look on your videos.", fullscreen: false)
                            .padding(.horizontal, 24)
                            .padding(.bottom, 16)
                    } else if controls {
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
                                onToggle: {},
                                onSeek: { _ in }
                            )
                        }
                        .allowsHitTesting(false)
                    }
                }
                .frame(height: playerHeight)
                .clipped()
                .contentShape(Rectangle())
                .onTapGesture { onTap?() }
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(shownTitle(video.id, video.title, prefs.current)).font(Typeface.sans(17, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                        (Text(video.channel ?? "").foregroundColor(colors.text)
                            + Text("   Creative Commons   open film").foregroundColor(colors.muted)
                            + Text("   more").foregroundColor(colors.text))
                            .font(TextStyle.caption)
                            .lineLimit(1)
                    }
                    HStack(spacing: 0) {
                        Initial(name: video.channel).frame(width: 38, height: 38).padding(.trailing, 10)
                        Text("Subscribe")
                            .font(TextStyle.label)
                            .foregroundStyle(colors.ground)
                            .lineLimit(1)
                            .fixedSize()
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(colors.text, in: Capsule())
                        Spacer(minLength: 0)
                        ForEach([Glyph.thumbUp, .thumbDown, .share, .offline, .dots], id: \.self) { glyph in
                            LineIcon(glyph, size: 22)
                                .foregroundStyle(colors.text)
                                .frame(minWidth: 34, idealWidth: 40, maxWidth: 40, minHeight: 40, maxHeight: 40)
                        }
                    }
                    HStack {
                        Text("Up next").font(TextStyle.heading).foregroundStyle(colors.text)
                        Spacer()
                        Text("Autoplay").font(TextStyle.caption).foregroundStyle(colors.muted)
                        Toggle("", isOn: .constant(true)).labelsHidden().tint(colors.accent)
                    }
                    VideoFeed(videos: Array(Samples.videos.dropFirst()) + Samples.moreVideos)
                }
                .padding(EdgeInsets(top: 12, leading: 16, bottom: 0, trailing: 16))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, minHeight: 0, maxHeight: .infinity, alignment: .top)
                .clipped()
                .allowsHitTesting(false)
                HomeIndicator(ground: colors.ground)
            }
        }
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
