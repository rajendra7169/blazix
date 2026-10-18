import BlazixCore
import SwiftUI

/// The five places the bottom bar leads to.
enum AppTab: CaseIterable, Hashable {
    case home, shorts, explore, offline, library

    var title: String {
        switch self {
        case .home: "Home"
        case .shorts: "Shorts"
        case .explore: "Explore"
        case .offline: "Offline"
        case .library: "Library"
        }
    }

    /// Apple's own symbols, which iPhone users already know.
    var symbol: String {
        switch self {
        case .home: "house"
        case .shorts: "play.square.stack"
        case .explore: "safari"
        case .offline: "arrow.down.to.line"
        case .library: "books.vertical"
        }
    }
}

/// The whole app inside its frame: each tab keeps its own stack of screens,
/// and switching tabs fades the old one out while the new one rises in.
struct AppFrame: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @State private var tab: AppTab = .home

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                ForEach(AppTab.allCases, id: \.self) { each in
                    let showing = each == tab
                    NavigationStack { TabRoot(tab: each) }
                        .opacity(showing ? 1 : 0)
                        .offset(y: showing || appearance.motion != MotionLevel.full ? 0 : 12)
                        .allowsHitTesting(showing)
                        .accessibilityHidden(!showing)
                }
            }
            .animates(Motion.enter, value: tab)
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            BottomBar(selected: $tab)
        }
        .background(colors.ground)
    }
}

/// Each tab's first screen. They fill in step by step as the screens are built.
private struct TabRoot: View {
    @Environment(\.colors) private var colors
    let tab: AppTab

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(tab.title).font(TextStyle.display).foregroundStyle(colors.text)
            Text("This screen is built in a later step.").font(TextStyle.caption).foregroundStyle(colors.muted)
            if tab == .library {
                NavigationLink { LookAndFeelView() } label: { PillLabel("Look & feel") }
                    .buttonStyle(PressStyle())
                    .padding(.top, 8)
                NavigationLink { BuildingBlocksView() } label: { PillLabel("See the building blocks") }
                    .buttonStyle(PressStyle())
                NavigationLink { TestScreen() } label: { PillLabel("Open the engine test screen") }
                    .buttonStyle(PressStyle())
            }
            Spacer()
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.ground)
        .toolbar(.hidden, for: .navigationBar)
    }
}

/// The five tabs. A soft ember pill slides to the chosen one.
struct BottomBar: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Binding var selected: AppTab
    @Namespace private var pill

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(colors.raised).frame(height: 1)
            HStack(spacing: 0) {
                ForEach(AppTab.allCases, id: \.self) { tab in
                    let chosen = tab == selected
                    Button {
                        withAnimation(appearance.moving(Motion.enter)) { selected = tab }
                    } label: {
                        VStack(spacing: 4) {
                            ZStack {
                                if chosen {
                                    Capsule()
                                        .fill(colors.accent.opacity(0.14))
                                        .frame(width: 56, height: 30)
                                        .matchedGeometryEffect(id: "pill", in: pill)
                                }
                                Image(systemName: tab.symbol)
                                    .font(.system(size: 19, weight: .medium))
                            }
                            .frame(height: 30)
                            Text(tab.title).font(Typeface.sans(11, weight: chosen ? 600 : 400))
                        }
                        .foregroundStyle(chosen ? colors.accent : colors.muted)
                        .frame(maxWidth: .infinity, minHeight: 68)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(PressStyle())
                    .accessibilityAddTraits(chosen ? [.isSelected] : [])
                }
            }
        }
        .background(colors.bar.ignoresSafeArea(edges: .bottom))
    }
}
