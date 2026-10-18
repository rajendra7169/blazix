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
    @State private var stacks: [AppTab: [Route]] = [:]

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                ForEach(AppTab.allCases, id: \.self) { each in
                    let showing = each == tab
                    NavigationStack(path: path(each)) {
                        TabRoot(tab: each) { tab = $0 }
                            .toolbar(.hidden, for: .navigationBar)
                            .navigationDestination(for: Route.self) { RouteView(route: $0) }
                    }
                    .environment(\.open, OpenAction { route in stacks[each, default: []].append(route) })
                    .environment(\.tabShowing, showing)
                    .opacity(showing ? 1 : 0)
                    .offset(y: showing || appearance.motion != MotionLevel.full ? 0 : 12)
                    .allowsHitTesting(showing)
                    .accessibilityHidden(!showing)
                }
            }
            .animates(Motion.enter, value: tab)
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            BottomBar(selected: $tab) { stacks[$0] = [] }
        }
        .background(colors.ground)
    }

    private func path(_ tab: AppTab) -> Binding<[Route]> {
        Binding(get: { stacks[tab] ?? [] }, set: { stacks[tab] = $0 })
    }
}

/// Each tab's first screen.
private struct TabRoot: View {
    let tab: AppTab
    let select: (AppTab) -> Void

    var body: some View {
        switch tab {
        case .home: HomeView { select(.explore) }
        case .shorts: ShortsView(startId: nil)
        case .explore: ExploreView()
        case .offline: OfflineView()
        case .library: LibraryView()
        }
    }
}

/// The screen for a route opened on top of a tab.
private struct RouteView: View {
    let route: Route

    var body: some View {
        switch route {
        case .watch(let video): WatchView(video: video)
        case .shorts(let id): ShortsView(startId: id)
        case .channel(let id, let name): ChannelView(id: id, name: name)
        case .playlist(let id, let title): PlaylistView(id: id, title: title)
        case .topic(let topic): TopicView(topic: topic)
        case .shelf(let shelf): ShelfView(shelf: shelf)
        case .saved(let kind): SavedListView(kind: kind)
        case .myPlaylist(let id): MyPlaylistView(id: id)
        case .lookAndFeel: LookAndFeelView()
        case .buildingBlocks: BuildingBlocksView()
        case .engineTest: TestScreen()
        }
    }
}

/// The five tabs. A soft ember pill slides to the chosen one.
struct BottomBar: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Binding var selected: AppTab
    /// Tapping the tab already showing, which takes it back to its first screen.
    var onReselect: (AppTab) -> Void = { _ in }
    @Namespace private var pill

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(colors.raised).frame(height: 1)
            HStack(spacing: 0) {
                ForEach(AppTab.allCases, id: \.self) { tab in
                    let chosen = tab == selected
                    Button {
                        if chosen { onReselect(tab) }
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
                                SwiftUI.Image(systemName: tab.symbol)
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
