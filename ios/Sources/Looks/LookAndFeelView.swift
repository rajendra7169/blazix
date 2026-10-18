import BlazixCore
import SwiftUI

/// The customisation hub: a live preview made of the app's real parts, and the
/// choices under it. Every change is saved at once and shows in the preview and
/// everywhere else in the same moment.
struct LookAndFeelView: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @State private var part = HubPart.theme

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Look & feel").font(TextStyle.display).foregroundStyle(colors.text)
                    Text("Every change shows here and across the app at once.")
                        .font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                .riseIn(0)
                LivePreview().frame(maxWidth: .infinity).riseIn(1)
                ScrollView(.horizontal, showsIndicators: false) {
                    Segments(options: HubPart.allCases, selected: part, label: \.title) { chosen in
                        withAnimation(appearance.moving(.easeOut(duration: 0.28))) { part = chosen }
                    }
                }
                .riseIn(2)
                Group {
                    switch part {
                    case .theme: ThemeChoices()
                    case .layout: LayoutChoices()
                    case .motion: MotionChoices()
                    }
                }
                .id(part)
                .transition(.opacity)
            }
            .padding(20)
        }
        // The way back, as on every screen opened from another; the title is the big one below.
        .safeAreaInset(edge: .top, spacing: 0) { ScreenHeader("").background(colors.ground) }
        .background(colors.ground)
    }
}

private enum HubPart: CaseIterable {
    case theme, layout, motion

    var title: String {
        switch self {
        case .theme: "Theme"
        case .layout: "Layout"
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
    private let accents = [Accent.ember, Accent.amber, Accent.sky, Accent.mint, Accent.rose, Accent.violet]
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
                isOn: Binding(get: { appearance.pureBlack }, set: { on in theme.update { $0.with(pureBlack: on) } })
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
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(accents, id: \.self) { accent in
                        Swatch(color: Color(argb: accent.argb), selected: appearance.accent == accent, label: accent.name) {
                            theme.update { $0.with(accent: accent) }
                        }
                    }
                }
            }
        }
    }
}

/// How lists of videos are laid out everywhere.
private struct LayoutChoices: View {
    @EnvironmentObject private var theme: ThemeModel

    private let options = [
        Choice(value: CardLayout.large, title: "Large cards", help: "One video across the width, picture first"),
        Choice(value: CardLayout.list, title: "List", help: "Picture on the left, more videos on screen"),
        Choice(value: CardLayout.grid, title: "Grid", help: "Two columns, for browsing quickly"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader(title: "Lists of videos")
            ChoiceCards(options: options, selected: theme.appearance.cards) { layout in
                theme.update { $0.with(cards: layout) }
            }
        }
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
private struct LivePreview: View {
    @Environment(\.colors) private var colors
    @State private var tab = AppTab.home
    private let scale: CGFloat = 0.56

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 26, style: .continuous)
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
}
