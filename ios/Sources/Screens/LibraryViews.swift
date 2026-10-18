import BlazixCore
import SwiftUI

/// Library: everything the person keeps on this phone. Where they left off,
/// the channels they follow, their lists, and the ways to make the app theirs.
struct LibraryView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open

    var body: some View {
        let state = library.state
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                Text("Library").font(TextStyle.display).foregroundStyle(colors.text).padding(.top, 12).riseIn(0)
                if !state.unfinished.isEmpty {
                    ContinueRail(videos: Array(state.unfinished.prefix(12))).riseIn(1)
                }
                if !state.subscriptions.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        ShelfHeader(reason: nil, title: "Following") { open(.saved(.subscriptions)) }
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(alignment: .top, spacing: 14) {
                                ForEach(state.subscriptions, id: \.id) { channel in
                                    Button { open(.channel(id: channel.id, name: channel.name)) } label: {
                                        VStack(spacing: 6) {
                                            ZStack {
                                                Initial(name: channel.name)
                                                AsyncImage(url: channel.picture.flatMap { URL(string: $0) }) { image in image.resizable().scaledToFill() } placeholder: { Color.clear }
                                                    .clipShape(Circle())
                                            }
                                            .frame(width: 64, height: 64)
                                            Text(channel.name).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                                        }
                                        .frame(width: 72)
                                    }
                                    .buttonStyle(PressStyle())
                                }
                            }
                        }
                    }
                    .riseIn(2)
                }
                CardGroup {
                    ForEach(SavedKind.allCases, id: \.self) { kind in
                        PlaceRow(symbol: savedSymbol(kind), title: kind.rawValue, detail: countText(state, kind)) { open(.saved(kind)) }
                    }
                }
                .riseIn(3)
                SectionHeader(title: "Make it yours").padding(.top, 4)
                CardGroup {
                    PlaceRow(symbol: "paintpalette", title: "Look & feel", detail: "Theme, colours, layout and motion") { open(.lookAndFeel) }
                }
                SectionHeader(title: "While Blazix is being built").padding(.top, 4)
                CardGroup {
                    PlaceRow(symbol: "square.grid.2x2", title: "Building blocks", detail: "Every part of the design on one screen") { open(.buildingBlocks) }
                    PlaceRow(symbol: "wrench.and.screwdriver", title: "Engine test screen", detail: "Paste a link and see how it plays") { open(.engineTest) }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
    }
}

func savedSymbol(_ kind: SavedKind) -> String {
    switch kind {
    case .history: "clock.arrow.circlepath"
    case .liked: "heart"
    case .watchLater: "clock"
    case .subscriptions: "checkmark"
    case .playlists: "bookmark"
    }
}

/// The items on one of the library's lists, newest first.
func savedItems(_ state: LibraryState, _ kind: SavedKind) -> [any Item] {
    switch kind {
    case .history: state.history.compactMap { $0.toItem() }
    case .liked: state.liked.compactMap { $0.toItem() }
    case .watchLater: state.watchLater.compactMap { $0.toItem() }
    case .subscriptions: state.subscriptions.map { $0.toItem() }
    case .playlists: state.playlists.map { $0.toItem() }
    }
}

private func countText(_ state: LibraryState, _ kind: SavedKind) -> String {
    let count = savedItems(state, kind).count
    if count == 0 { return "Nothing yet" }
    let noun: String
    switch kind {
    case .subscriptions: noun = count == 1 ? "channel" : "channels"
    case .playlists: noun = count == 1 ? "playlist" : "playlists"
    default: noun = count == 1 ? "video" : "videos"
    }
    return "\(count) \(noun)"
}

/// One of the library's lists. History can be cleared from here.
struct SavedListView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let kind: SavedKind

    var body: some View {
        let list = savedItems(library.state, kind)
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if list.isEmpty {
                    EmptyStateView(symbol: savedSymbol(kind), title: emptyTitle, help: emptyHelp)
                } else {
                    FeedView(items: list)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .navigationTitle(kind.rawValue)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if kind == .history && !list.isEmpty {
                Button("Clear") { library.store.clearHistory() }
            }
        }
    }

    private var emptyTitle: String {
        switch kind {
        case .history: "Nothing watched yet"
        case .liked: "No liked videos yet"
        case .watchLater: "Nothing saved for later"
        case .subscriptions: "Not following anyone yet"
        case .playlists: "No saved playlists"
        }
    }

    private var emptyHelp: String {
        switch kind {
        case .history: "Videos you watch show up here, with where you stopped. It stays on this phone."
        case .liked: "Tap Like under any video to keep it here."
        case .watchLater: "Tap Watch later under any video to come back to it."
        case .subscriptions: "Follow a channel from its page or a video's, and its new uploads come to Home. No account needed."
        case .playlists: "Save any playlist from its page to find it here."
        }
    }
}

/// Offline: videos downloaded to watch without a connection. They stay inside
/// Blazix and play at the quality chosen when downloading.
struct OfflineView: View {
    @Environment(\.colors) private var colors

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                Text("Offline").font(TextStyle.display).foregroundStyle(colors.text).padding(.top, 12).riseIn(0)
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("On this phone").font(TextStyle.title).foregroundStyle(colors.text)
                        Text("0 videos · 0 MB").font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                    Spacer()
                    Text("Max quality").font(TextStyle.label).foregroundStyle(colors.accent)
                }
                .padding(16)
                .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                .riseIn(1)
                SectionHeader(title: "Downloading")
                Text("Nothing downloading.").font(TextStyle.caption).foregroundStyle(colors.muted)
                SectionHeader(title: "Ready to watch offline")
                EmptyStateView(
                    symbol: "arrow.down.to.line",
                    title: "Nothing saved for offline yet",
                    help: "Download any video from its page, up to the best quality it has. It plays here with no internet, and it stays inside Blazix."
                )
                .riseIn(2)
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
    }
}
