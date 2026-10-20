import BlazixCore
import SwiftUI

/// A playlist in Library's shelf or on the Playlists page: one the person made, or one they saved.
struct ShelfPlaylist: Identifiable {
    let id: String
    let title: String
    let about: String
    let picture: URL?
    let count: String?
    let at: Int64
    let mine: Bool
    let music: Bool
    let route: Route
}

/// The person's own playlists and the ones they saved, newest first, as on Android. `own` says which of the
/// saved ones are the person's own on their account, which count among theirs.
func shelfPlaylists(_ library: LibraryState, own: (String) -> Bool = { _ in false }) -> [ShelfPlaylist] {
    let mine = library.myPlaylists.map { playlist in
        ShelfPlaylist(
            id: "mine:\(playlist.id)", title: playlist.name, about: "Playlist · \(videosText(playlist.videos.count))",
            picture: playlist.picture.flatMap { URL(string: $0) }, count: "\(playlist.videos.count)", at: playlist.at,
            mine: true, music: false, route: .myPlaylist(playlist.id)
        )
    }
    let saved = library.playlists.map { saved in
        // Albums and music mixes from the service's music side keep these marks in their ids.
        let music = saved.id.hasPrefix("OLAK5uy") || saved.id.hasPrefix("RDCLAK") || saved.id.hasPrefix("MPRE")
        let digits = saved.sizeText?.filter(\.isNumber)
        return ShelfPlaylist(
            id: "saved:\(saved.id)", title: saved.title, about: [saved.channelName ?? "Playlist", saved.sizeText].compactMap { $0 }.joined(separator: " · "),
            picture: saved.picture.flatMap { URL(string: $0) }, count: digits?.isEmpty == false ? digits : nil, at: saved.at,
            mine: own(saved.id), music: music, route: .playlist(id: saved.id, title: saved.title)
        )
    }
    return (mine + saved).sorted { $0.at > $1.at }
}

/// Library's playlists, as the service's app shows them: stacked cards in a row, with the way to all of them.
struct PlaylistsShelf: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let playlists: [ShelfPlaylist]
    let onNew: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 0) {
                Text("Playlists").font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
                IconButton(.plus, label: "New playlist", action: onNew)
                if !playlists.isEmpty {
                    Button { open(.playlists) } label: {
                        Text("See all").font(TextStyle.label).foregroundStyle(colors.accent).padding(8)
                    }
                    .buttonStyle(.plain)
                }
            }
            if playlists.isEmpty {
                Text("Make playlists of your own: tap Save under any video and pick New playlist, or save one you like.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) {
                        ForEach(playlists) { playlist in StackCard(playlist: playlist, width: Self.cardWidth) }
                    }
                    .padding(.horizontal, Gutter)
                }
                .padding(.horizontal, -Gutter)
            }
        }
    }

    private static let cardWidth: CGFloat = 156
}

/// A playlist as a stacked picture with its name and what it is, for the shelf and the Playlists page's stacks.
private struct StackCard: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let playlist: ShelfPlaylist
    let width: CGFloat

    var body: some View {
        Button { open(playlist.route) } label: {
            VStack(alignment: .leading, spacing: 4) {
                StackedThumbnail(url: playlist.picture, width: width, count: playlist.count)
                Text(playlist.title)
                    .font(Typeface.sans(13, weight: 600))
                    .foregroundStyle(colors.text)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .padding(.top, 4)
                Text(playlist.about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .frame(width: width, alignment: .leading)
        }
        .buttonStyle(PressStyle(pressed: 0.97))
    }
}

/// A playlist as a row, a small stacked picture beside its words, for the Playlists page's list.
private struct PlaylistListRow: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let playlist: ShelfPlaylist

    var body: some View {
        Button { open(playlist.route) } label: {
            HStack(alignment: .center, spacing: 12) {
                StackedThumbnail(url: playlist.picture, width: 120, count: playlist.count)
                VStack(alignment: .leading, spacing: 3) {
                    Text(playlist.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2).multilineTextAlignment(.leading)
                    Text(playlist.about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }
}

/// Every playlist, as the service's app shows them: in the order picked, recent, A to Z or Z to A, of the kind
/// picked, and as stacked cards or a list, switched at the top right. What was picked is kept while the app runs.
struct PlaylistsView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var problem: String?
    /// Signed in, which saved playlists are the person's own was asked of the account, so Yours holds them.
    @State private var ownRead = false
    @State private var order = PlaylistsView.kept.order
    @State private var kind = PlaylistsView.kept.kind
    @State private var stacks = PlaylistsView.kept.stacks
    @State private var naming = false

    enum Order: String, CaseIterable { case recent = "Recent", aToZ = "A–Z", zToA = "Z–A" }
    enum Kind: String, CaseIterable { case all = "All", yours = "Yours", saved = "Saved", music = "Music" }

    /// What was picked, for as long as the app runs.
    @MainActor private static var kept: (order: Order, kind: Kind, stacks: Bool) = (.recent, .all, true)

    var body: some View {
        let lists = Services.engine.accountPlaylists
        let shown = sorted(shelfPlaylists(library.state, own: { account.account != nil && ownRead && lists.isOwn(id: $0) }).filter(include))
        VStack(spacing: 0) {
            ScreenHeader("Playlists") {
                IconButton(.plus, label: "New playlist") { naming = true }
                IconButton(stacks ? .rows : .grid, label: stacks ? "Show as a list" : "Show as stacks") { stacks.toggle() }
            }
            ScrollView {
                VStack(alignment: .leading, spacing: stacks ? 18 : 14) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Order.allCases, id: \.self) { way in Chip(label: way.rawValue, selected: order == way) { order = way } }
                            Spacer().frame(width: 6)
                            ForEach(Kind.allCases, id: \.self) { each in Chip(label: each.rawValue, selected: kind == each) { kind = each } }
                        }
                        .padding(.horizontal, 20)
                    }
                    .padding(.horizontal, -20)
                    .padding(.bottom, 4)
                    if let problem {
                        Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
                    }
                    if shown.isEmpty {
                        Text("No playlists of this kind yet.").font(TextStyle.caption).foregroundStyle(colors.muted)
                    } else if stacks {
                        let width = (UIScreen.main.bounds.width - 40 - Self.gap) / 2
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: Self.gap, alignment: .top), GridItem(.flexible(), spacing: Self.gap, alignment: .top)], alignment: .leading, spacing: 18) {
                            ForEach(shown) { playlist in StackCard(playlist: playlist, width: width) }
                        }
                    } else {
                        LazyVStack(alignment: .leading, spacing: 14) {
                            ForEach(shown) { playlist in PlaylistListRow(playlist: playlist) }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .onChange(of: "\(order.rawValue)|\(kind.rawValue)|\(stacks)") { _, _ in Self.kept = (order, kind, stacks) }
        .newPlaylistAsk(isPresented: $naming) { problem = $0 }
        .task(id: account.account != nil) {
            guard account.account != nil, let probe = library.state.history.first?.id ?? library.state.liked.first?.id else { return }
            _ = try? await Services.engine.accountPlaylists.forVideo(videoId: probe)
            ownRead = true
        }
        .task(id: problem) {
            guard problem != nil else { return }
            try? await Task.sleep(for: .seconds(3.5))
            if !Task.isCancelled { problem = nil }
        }
    }

    private func include(_ playlist: ShelfPlaylist) -> Bool {
        switch kind {
        case .all: return true
        case .yours: return playlist.mine
        case .saved: return !playlist.mine
        case .music: return playlist.music
        }
    }

    private func sorted(_ all: [ShelfPlaylist]) -> [ShelfPlaylist] {
        switch order {
        case .recent: return all
        case .aToZ: return all.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .zToA: return all.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedDescending }
        }
    }

    private static let gap: CGFloat = 14
}
