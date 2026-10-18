import BlazixCore
import SwiftUI

/// Library: everything the person keeps on this phone. Where they left off,
/// the channels they follow, their lists, and the ways to make the app theirs.
struct LibraryView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var naming = false
    @State private var newName = ""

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
                SectionHeader(title: "Your playlists", action: "New playlist") {
                    newName = ""
                    naming = true
                }
                .padding(.top, 4)
                if state.myPlaylists.isEmpty {
                    Text("Make playlists of your own: tap Save under any video and pick New playlist.")
                        .font(TextStyle.caption).foregroundStyle(colors.muted)
                } else {
                    ForEach(state.myPlaylists, id: \.id) { playlist in
                        Button { open(.myPlaylist(playlist.id)) } label: {
                            PlaylistRow(title: playlist.name, detail: videosText(playlist.videos.count), picture: playlist.picture.flatMap { URL(string: $0) }, size: "\(playlist.videos.count)")
                        }
                        .buttonStyle(PressStyle(pressed: 0.98))
                    }
                }
                SectionHeader(title: "Make it yours").padding(.top, 4)
                CardGroup {
                    PlaceRow(symbol: "person.crop.circle", title: "Account", detail: account.account.map { $0.name ?? "Signed in" } ?? "Not signed in") { open(.account) }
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
        .alert("New playlist", isPresented: $naming) {
            TextField("Name", text: $newName)
            Button("Create") { open(.myPlaylist(library.store.createPlaylist(name: newName, first: nil))) }
            Button("Cancel", role: .cancel) {}
        }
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

/// A playlist the person made: play it, rename it, take videos out, or delete it.
struct MyPlaylistView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var editing = false
    @State private var renaming = false
    @State private var deleting = false
    @State private var newName = ""

    var body: some View {
        let playlist = library.state.myPlaylist(id: id)
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                if let playlist {
                    Thumbnail(url: playlist.picture.flatMap { URL(string: $0) }, corner: videosText(playlist.videos.count), radius: Corners.card)
                        .aspectRatio(16 / 9, contentMode: .fit)
                    Text(playlist.name).font(TextStyle.heading).foregroundStyle(colors.text)
                    HStack(spacing: 8) {
                        if let first = playlist.videos.first?.toItem() {
                            ActionPill(symbol: "play.fill", label: "Play") { open(.watch(VideoData(first))) }
                        }
                        ActionPill(symbol: "pencil", label: "Rename") {
                            newName = playlist.name
                            renaming = true
                        }
                        ActionPill(symbol: "trash", label: "Delete") { deleting = true }
                    }
                    if playlist.videos.isEmpty {
                        EmptyStateView(symbol: "bookmark", title: "Nothing here yet", help: "Tap Save under any video and pick this playlist.")
                    } else if editing {
                        ForEach(playlist.videos, id: \.id) { saved in
                            HStack {
                                if let item = saved.toItem() { VideoRow(video: VideoData(item)) }
                                Button { library.store.removeFromPlaylist(id: id, videoId: saved.id) } label: {
                                    SwiftUI.Image(systemName: "xmark").foregroundStyle(colors.muted).frame(width: 44, height: 44)
                                }
                                .accessibilityLabel("Take out of this playlist")
                            }
                        }
                    } else {
                        FeedView(items: playlist.videos.compactMap { $0.toItem() })
                    }
                } else {
                    EmptyStateView(symbol: "bookmark", title: "This playlist is gone", help: "It was deleted.")
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .navigationTitle(playlist?.name ?? "Playlist")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let playlist, !playlist.videos.isEmpty {
                Button(editing ? "Done" : "Edit") { editing.toggle() }
            }
        }
        .alert("Rename playlist", isPresented: $renaming) {
            TextField("Name", text: $newName)
            Button("Save") { library.store.renamePlaylist(id: id, name: newName) }
            Button("Cancel", role: .cancel) {}
        }
        .alert("Delete this playlist?", isPresented: $deleting) {
            Button("Delete", role: .destructive) {
                library.store.deletePlaylist(id: id)
                dismiss()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The videos stay on the service; only this list goes.")
        }
    }
}
