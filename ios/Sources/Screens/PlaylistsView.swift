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
    let onLinks: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 0) {
                Text("Playlists").font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
                IconButton(.plus, label: "New playlist", action: onNew)
                IconButton(.link, label: "Make from links", action: onLinks)
                if !playlists.isEmpty {
                    Button { open(.playlists) } label: {
                        Text("See all").font(TextStyle.label).foregroundStyle(colors.accent).padding(8)
                    }
                    .buttonStyle(.plain)
                }
            }
            if playlists.isEmpty {
                Text("Make playlists of your own: tap Save under any video and pick New playlist, make one from links, or save one you like.")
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
    @State private var linking = false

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
                IconButton(.link, label: "Make from links") { linking = true }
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
        .sheet(isPresented: $linking) {
            MakeFromLinksSheet { id in open(.myPlaylist(id)) }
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

/// Makes a playlist from links, as on Android: pasted, or in a text file opened here. Every video in them
/// goes in, in order and each once; one playlist's link brings that playlist's videos. Its name is the one
/// typed, else the one the links give, as a playlist shared as links has on its first line. The new playlist
/// opens, with a word saying how many videos it holds, and its titles fill in as the videos are found.
struct MakeFromLinksSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    /// Opens the playlist made, by its id.
    let onMade: (String) -> Void
    @State private var name = ""
    @State private var text = ""
    @State private var making = false
    @State private var problem: String?
    @State private var opening = false

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 14) {
                Text("Make from links").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("Paste links to videos, or one playlist's link, or open a text file. Every video in them goes in, in order, each once.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                TextField("", text: $name, prompt: Text("Name, or the one the links give").foregroundStyle(colors.faint))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .padding(.horizontal, 14)
                    .frame(height: 48)
                    .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                TextField("", text: $text, prompt: Text("Paste links here, one or many").foregroundStyle(colors.faint), axis: .vertical)
                    .lineLimit(6...8)
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(14)
                    .frame(minHeight: 168, alignment: .topLeading)
                    .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    .onChange(of: text) { _, _ in problem = nil }
                if let problem {
                    Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
                }
                HStack(spacing: 0) {
                    Button { opening = true } label: {
                        Text("Open a text file").font(TextStyle.label).foregroundStyle(colors.accent).padding(.vertical, 10)
                    }
                    .buttonStyle(.plain)
                    Spacer(minLength: 0)
                    PrimaryButton(label: making ? "Making\u{2026}" : "Make", action: make)
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        .tint(colors.accent)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .fileImporter(isPresented: $opening, allowedContentTypes: [.plainText, .data]) { result in
            guard case .success(let url) = result else { return }
            let reachable = url.startAccessingSecurityScopedResource()
            defer { if reachable { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else { return problem = "That file couldn't be read." }
            text = String(decoding: data, as: UTF8.self)
        }
    }

    private func make() {
        guard !making, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        making = true
        problem = nil
        let words = text
        Task { @MainActor in
            let found = (try? await Services.engine.videosFrom(text: words)) ?? nil
            making = false
            guard let found else { return problem = "No video links found there." }
            guard !found.videos.isEmpty else { return problem = "That playlist couldn't be opened." }
            let typed = name.trimmingCharacters(in: .whitespaces)
            let title = typed.isEmpty ? (found.name ?? "From links") : typed
            let id = library.store.makePlaylist(name: title, videos: found.videos)
            AppToast.shared.say("Made \(title) with \(videosText(found.videos.count))")
            dismiss()
            onMade(id)
        }
    }
}
