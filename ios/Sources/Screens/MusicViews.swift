import BlazixCore
import SwiftUI

// The music side: the hub with its moods and shelves, the music search, and the
// album, playlist, artist, mood and More pages, laid out as on Android.

extension VideoData {
    /// True for one of the music side's songs, which plays in the music player.
    var isSong: Bool { item?.badges.contains("Song") == true }
}

extension OpenAction {
    /// Opens a music tile: an album, artist or playlist as a page. A song or a video plays in the music player, as
    /// everything on the music side does, with the other songs and videos of its `shelf` queued around it, as a
    /// shelf's Play all has them, and the song's radio playing on once they run out. `title` names the shelf.
    @MainActor
    func music(_ card: MusicCard, sheet: PlayerSheetModel, shelf: [MusicCard] = [], title: String? = nil) {
        switch card.kind {
        case MusicKind.album: self(.musicAlbum(id: card.id, title: card.title))
        case MusicKind.artist: self(.musicArtist(id: card.id, name: card.title))
        case MusicKind.playlist: self(.musicPlaylist(id: card.id, title: card.title))
        case MusicKind.song, MusicKind.video:
            var seen = Set<String>()
            let songs = shelf.compactMap { $0.asSong() }.map { VideoData($0.toVideo()) }.filter { seen.insert($0.id).inserted }
            if let from = songs.firstIndex(where: { $0.id == card.id }) {
                sheet.playQueue(songs, from: from, title: title)
            } else if let song = card.asSong() {
                sheet.playSongs([song])
            }
        default: break
        }
    }
}

/// Music shelves loaded a page at a time, kept with the screen. Loading until the first
/// page has come, so the view that starts it always has something to show.
@MainActor
final class MusicPager: ObservableObject {
    @Published private(set) var shelves: [MusicShelf] = []
    @Published private(set) var loading = true
    @Published private(set) var failed = false
    private var next: String?
    private var started = false
    private let first: () async -> MusicPage?
    private let more: (String) async -> MusicPage?

    var hasMore: Bool { next != nil }

    init(first: @escaping () async -> MusicPage?, more: @escaping (String) async -> MusicPage?) {
        self.first = first
        self.more = more
    }

    func start() async {
        guard !started else { return }
        started = true
        await load(first)
    }

    func loadMore() async {
        guard let key = next, !loading else { return }
        await load { await self.more(key) }
    }

    func retry() async {
        if shelves.isEmpty {
            started = false
            await start()
        } else {
            await loadMore()
        }
    }

    private func load(_ fetch: () async -> MusicPage?) async {
        loading = true
        failed = false
        let page = await fetch()
        loading = false
        guard let page else {
            failed = true
            return
        }
        shelves += page.shelves.filter { !$0.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !$0.songs.isEmpty || !$0.cards.isEmpty }
        next = page.next
    }
}

/// What the music search was asked and what it found, kept while the hub is open, so the
/// search closed and opened again is as it was, and a search made before shows at once.
@MainActor
final class MusicSearchModel: ObservableObject {
    @Published var typed = ""
    @Published var query = ""
    @Published var filter = MusicFilter.all
    @Published private(set) var results: Loadable<MusicPage> = .loading
    /// The search whose results are showing.
    private var shown: String?
    private var kept: [String: MusicPage] = [:]

    var key: String { "\(query)|\(filterName(filter))" }

    /// Finds the results for the words and the kind asked for, unless they are showing already; `again` asks anew.
    func load(again: Bool = false) async {
        let asked = key
        guard !query.isEmpty, again || shown != asked else { return }
        shown = asked
        if !again, let page = kept[asked] {
            results = .ready(page)
            return
        }
        results = .loading
        let started = Date()
        let found = (try? await Services.engine.music.search(query: query, filter: filter)) ?? nil
        guard shown == asked else { return }
        if found == nil { noteEmpty("music-results", since: started) }
        if let found { kept[asked] = found }
        results = found.map { .ready($0) } ?? .failed
    }
}

/// What a music search can look for, with the chips' names.
private let musicFilters: [(MusicFilter, String)] = [
    (MusicFilter.all, "All"),
    (MusicFilter.songs, "Songs"),
    (MusicFilter.videos, "Videos"),
    (MusicFilter.albums, "Albums"),
    (MusicFilter.artists, "Artists"),
    (MusicFilter.playlists, "Playlists"),
]

private func filterName(_ filter: MusicFilter) -> String {
    musicFilters.first { $0.0 == filter }?.1 ?? "All"
}

/// The music hub: moods and genres to pick from, the charts and new releases, and the
/// music home's shelves of songs, albums, playlists and artists, page after page; the
/// search icon looks for songs, videos, albums, artists or playlists.
struct MusicHubView: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    @StateObject private var pager = MusicPager(
        first: { (try? await Services.engine.music.home()) ?? nil },
        more: { next in (try? await Services.engine.music.more(next: next)) ?? nil }
    )
    @StateObject private var search = MusicSearchModel()
    @State private var moods: MoodGroups?
    @State private var searching = false

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader("Music", back: {
                if searching { searching = false } else { dismiss() }
            }) {
                if !searching { IconButton(.search, label: "Search music") { searching = true } }
            }
            // The shelves stay where they were scrolled to while the search is open.
            ZStack(alignment: .top) {
                shelves
                    .opacity(searching ? 0 : 1)
                    .allowsHitTesting(!searching)
                    .accessibilityHidden(searching)
                if searching { MusicSearchView(model: search) }
            }
        }
        .background(colors.ground)
        .task { await pager.start() }
        .task {
            guard moods == nil else { return }
            let started = Date()
            moods = (try? await Services.engine.music.moods()) ?? nil
            if moods == nil { noteEmpty("music-moods", since: started) }
        }
    }

    private var shelves: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                if let moods {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            Chip(label: "Charts", selected: false) { open(.musicMore(browseId: "FEmusic_charts", title: "Charts")) }
                            Chip(label: "New releases", selected: false) { open(.musicMore(browseId: "FEmusic_new_releases_albums", title: "New releases")) }
                            // A mood can be a genre as well ("Party" is both): each chip once.
                            ForEach(Array((moods.moods + moods.genres).reduce(into: [Mood]()) { kept, mood in
                                if !kept.contains(where: { $0.title == mood.title }) { kept.append(mood) }
                            }.enumerated()), id: \.offset) { _, mood in
                                Chip(label: mood.title, selected: false) { open(.musicMood(mood)) }
                            }
                        }
                    }
                    .riseIn(0)
                }
                MusicShelvesList(shelves: pager.shelves)
                footer
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
    }

    @ViewBuilder private var footer: some View {
        if pager.failed {
            ProblemView(message: "Couldn't load music. Check the connection and try again.") { Task { await pager.retry() } }
        } else if pager.loading && pager.shelves.isEmpty {
            RowsSkeleton(rows: 6)
        } else if pager.hasMore {
            // In view, it fetches the next page.
            Color.clear
                .frame(height: 24)
                .task(id: pager.shelves.count) { await pager.loadMore() }
        }
    }
}

/// Searching the music side: a field, what to look for, and the results as shelves.
private struct MusicSearchView: View {
    @Environment(\.colors) private var colors
    @ObservedObject var model: MusicSearchModel
    @FocusState private var typing: Bool

    var body: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                LineIcon(.search, size: 20).foregroundStyle(colors.muted)
                TextField("", text: $model.typed, prompt: Text("Songs, albums, artists").foregroundStyle(colors.faint))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .focused($typing)
                    .submitLabel(.search)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit {
                        model.query = model.typed.trimmingCharacters(in: .whitespacesAndNewlines)
                        typing = false
                    }
                if !model.typed.isEmpty {
                    IconButton(.close, label: "Clear", tint: colors.muted) { model.typed = "" }
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 4)
            .frame(height: 52)
            .background(colors.surface, in: Capsule())
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(musicFilters, id: \.1) { each, label in
                        Chip(label: label, selected: model.filter == each) { model.filter = each }
                    }
                }
            }
            results
        }
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .task(id: model.key) { await model.load() }
    }

    @ViewBuilder private var results: some View {
        if model.query.isEmpty {
            EmptyStateView(glyph: .music, title: "Find any song", help: "Search by a song's name, its words, an album or an artist.")
        } else {
            switch model.results {
            case .loading:
                RowsSkeleton(rows: 6)
            case .failed:
                ProblemView { Task { await model.load(again: true) } }
            case .ready(let page):
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        if page.shelves.isEmpty {
                            EmptyStateView(glyph: .search, title: "Nothing found", help: "Try other words, or look for everything.")
                        }
                        MusicShelvesList(shelves: page.shelves, wholeLists: true)
                    }
                    .padding(.bottom, 32)
                }
            }
        }
    }
}

/// How many songs a shelf shows before its More.
private let songsOnShelf = 6

/// Shelves as the music side lays them out: songs as a list with Play all, everything
/// else as a row of tiles. Each part goes straight into the page's list, so its rows are
/// spaced as the page's are.
struct MusicShelvesList: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let shelves: [MusicShelf]
    var wholeLists = false

    var body: some View {
        ForEach(Array(shelves.enumerated()), id: \.offset) { _, shelf in
            header(shelf)
            let shown = wholeLists ? shelf.songs : Array(shelf.songs.prefix(songsOnShelf))
            ForEach(Array(shown.enumerated()), id: \.offset) { at, song in
                SongRow(song: song) { sheet.playSongs(shelf.songs, from: at, title: shelfTitle(shelf)) }
            }
            if !shelf.cards.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) {
                        ForEach(Array(shelf.cards.enumerated()), id: \.offset) { _, card in
                            MusicTile(card: card) { open.music(card, sheet: sheet, shelf: shelf.cards, title: shelfTitle(shelf)) }
                        }
                    }
                }
            }
        }
    }

    private func header(_ shelf: MusicShelf) -> some View {
        HStack(spacing: 0) {
            Text(shelf.title)
                .font(TextStyle.heading)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            if shelf.songs.count > 1 {
                Button { sheet.playSongs(shelf.songs, title: shelfTitle(shelf)) } label: {
                    Text("Play all")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.accent)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
            }
            if let more = shelf.moreId {
                Button { open(.musicMore(browseId: more, title: shelf.title)) } label: {
                    Text("More")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
    }
}

/// A shelf's title for the queue's heading, or nil for a shelf with none.
private func shelfTitle(_ shelf: MusicShelf) -> String? {
    shelf.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : shelf.title
}

/// A song in a list: its square picture, or its number on an album, its name, its artists
/// and album, and its length. A long press opens its menu.
struct SongRow: View {
    @Environment(\.colors) private var colors
    let song: Song
    var number: Int? = nil
    let action: () -> Void
    @State private var menuOpen = false

    var body: some View {
        Button { if !menuOpen { action() } } label: {
            HStack(spacing: 12) {
                if let number {
                    Text("\(number)")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.muted)
                        .frame(width: 24)
                } else {
                    RemotePicture(url: song.picture.flatMap { URL(string: $0) }, points: 52, placeholder: colors.surface)
                        .frame(width: 52, height: 52)
                        .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(song.title)
                        .font(Typeface.sans(14, weight: 600))
                        .foregroundStyle(colors.text)
                        .lineLimit(1)
                    Text(details)
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if let length = song.lengthSeconds {
                    Text(durationText(length.int64Value)).font(TextStyle.caption).foregroundStyle(colors.muted)
                }
            }
            .padding(.vertical, 4)
            .multilineTextAlignment(.leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .holdsMenu(for: VideoData(song.toVideo()), open: $menuOpen)
    }

    /// Its artists, its album and how often it is played, where they are known.
    private var details: String {
        var parts: [String] = []
        if !song.artistNames.isEmpty { parts.append(song.artistNames) }
        if let album = song.album?.title { parts.append(album) }
        if let plays = song.plays { parts.append(plays) }
        return parts.joined(separator: " • ")
    }
}

/// How wide a music tile is, and how tall its picture.
private let tileSide: CGFloat = 148

/// An album, playlist, artist or song as a tile: square picture (round for an artist), name, and what it is.
struct MusicTile: View {
    @Environment(\.colors) private var colors
    let card: MusicCard
    let action: () -> Void

    var body: some View {
        let round = card.kind == MusicKind.artist
        Button(action: action) {
            VStack(alignment: round ? .center : .leading, spacing: 6) {
                // Albums and playlists stand stacked, as lists of songs do in the service's apps.
                if card.kind == MusicKind.album || card.kind == MusicKind.playlist {
                    StackedThumbnail(url: card.picture.flatMap { URL(string: $0) }, width: tileSide, aspect: 1)
                } else {
                    RemotePicture(url: card.picture.flatMap { URL(string: $0) }, points: tileSide, placeholder: colors.surface)
                        .frame(width: tileSide, height: tileSide)
                        .clipShape(round ? AnyShape(Circle()) : AnyShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous)))
                }
                Text(card.title)
                    .font(TextStyle.label)
                    .foregroundStyle(colors.text)
                    .lineLimit(2)
                    .multilineTextAlignment(round ? .center : .leading)
                if let subtitle = card.subtitle {
                    Text(subtitle)
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                        .lineLimit(1)
                }
            }
            .frame(width: tileSide, alignment: round ? .top : .topLeading)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.97))
    }
}

/// An album's page: its picture, name and artists, Play, Shuffle and Download all, and its songs in order.
struct MusicAlbumView: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let id: String
    let title: String?
    @State private var page: Loadable<AlbumPage> = .loading
    @State private var downloading = false

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(page.value?.title ?? title ?? "")
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    switch page {
                    case .loading: RowsSkeleton(rows: 8).padding(.vertical, 20)
                    case .failed: ProblemView { Task { await load() } }
                    case .ready(let album): content(album)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if page.value == nil { await load() } }
        .sheet(isPresented: $downloading) {
            if let album = page.value {
                DownloadManySheet(name: album.title, load: { album.songs.map { $0.toVideo() } }, songs: true)
            }
        }
    }

    @ViewBuilder private func content(_ album: AlbumPage) -> some View {
        CollectionHead(
            picture: album.picture,
            title: album.title,
            byline: album.artists.map { $0.name }.joined(separator: ", "),
            detail: album.subtitle,
            round: false
        ) {
            if let artist = album.artists.first(where: { $0.id != nil })?.id {
                open(.musicArtist(id: artist, name: album.artists.first?.name))
            }
        }
        PlayButtons(count: album.songs.count, onPlay: { shuffle in sheet.playSongs(album.songs, shuffle: shuffle, title: album.title) }, onDownload: { downloading = true })
        if let words = album.description_ {
            Text(words).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(4)
        }
        ForEach(Array(album.songs.enumerated()), id: \.offset) { at, song in
            SongRow(song: song, number: at + 1) { sheet.playSongs(album.songs, from: at, title: album.title) }
        }
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.music.album(id: id)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("album", since: started) }
    }
}

/// A music playlist's songs, its first part and then the parts after it, read as the list nears its end, or all at once.
@MainActor
final class PlaylistSongs: ObservableObject {
    @Published private(set) var songs: [Song] = []
    @Published private(set) var reading = false
    @Published private(set) var failed = false
    private var next: String?
    private var started = false

    var hasMore: Bool { next != nil && songs.count < Self.atMost }

    func start(_ page: MusicPlaylistPage) {
        guard !started else { return }
        started = true
        songs = page.songs
        next = page.next
    }

    /// Reads the next part, unless one is being read or the last one failed; `again` tries again after a failure.
    func readMore(again: Bool = false) async {
        guard let key = next, !reading, !failed || again else { return }
        reading = true
        failed = false
        let part = (try? await Services.engine.music.playlistMore(next: key)) ?? nil
        reading = false
        guard let part else {
            failed = true
            return
        }
        songs += part.songs
        next = part.next
    }

    /// Reads every part still to come, up to a few hundred songs, for Play, Shuffle and Download all to have the whole list.
    func readAll() async -> [Song] {
        while hasMore && !failed { await readMore() }
        return songs
    }

    /// The most songs of one playlist read for playing or downloading it all.
    private static let atMost = 500
}

/// A playlist's page: its picture, name and who made it, Play, Shuffle and Download all, and its songs, part after part.
struct MusicPlaylistView: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.colors) private var colors
    let id: String
    let title: String?
    @State private var page: Loadable<MusicPlaylistPage> = .loading
    @StateObject private var all = PlaylistSongs()
    @State private var downloading = false

    var body: some View {
        let name = page.value?.title ?? title ?? ""
        VStack(spacing: 0) {
            ScreenHeader(name)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    switch page {
                    case .loading: RowsSkeleton(rows: 8).padding(.vertical, 20)
                    case .failed: ProblemView { Task { await load() } }
                    case .ready(let playlist):
                        CollectionHead(picture: playlist.picture, title: playlist.title, byline: playlist.author, detail: playlist.subtitle, round: false)
                        // Play and Shuffle take the whole list, so its later parts are read first.
                        PlayButtons(count: all.songs.count, busy: all.reading, onPlay: { shuffle in
                            Task { sheet.playSongs(await all.readAll(), shuffle: shuffle, title: playlist.title) }
                        }, onDownload: { downloading = true })
                        ForEach(Array(all.songs.enumerated()), id: \.offset) { at, song in
                            SongRow(song: song) { sheet.playSongs(all.songs, from: at, title: playlist.title) }
                        }
                        if all.failed {
                            ProblemView(message: "Couldn't load more songs. Check the connection and try again.") { Task { await all.readMore(again: true) } }
                        } else if all.hasMore {
                            RowsSkeleton(rows: 2)
                                .task(id: all.songs.count) { await all.readMore() }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if page.value == nil { await load() } }
        .sheet(isPresented: $downloading) {
            // The whole playlist: its later parts are read first, up to a few hundred songs.
            DownloadManySheet(name: name.isEmpty ? "this playlist" : name, load: { await all.readAll().map { $0.toVideo() } }, songs: true)
        }
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.music.playlist(id: id)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("music-playlist", since: started) }
        if let found = page.value { all.start(found) }
    }
}

/// An artist's page: their picture and following, Play, Shuffle, Download all and all their songs, their
/// top songs, and shelves of their music.
struct MusicArtistView: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let id: String
    let name: String?
    @State private var page: Loadable<ArtistPage> = .loading
    @State private var downloading = false

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(page.value?.name ?? name ?? "")
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    switch page {
                    case .loading: RowsSkeleton(rows: 8).padding(.vertical, 20)
                    case .failed: ProblemView { Task { await load() } }
                    case .ready(let artist): content(artist)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if page.value == nil { await load() } }
        .sheet(isPresented: $downloading) {
            if let artist = page.value {
                DownloadManySheet(name: "the top songs of \(artist.name)", load: { artist.songs.map { $0.toVideo() } }, songs: true)
            }
        }
    }

    @ViewBuilder private func content(_ artist: ArtistPage) -> some View {
        CollectionHead(picture: artist.picture, title: artist.name, byline: artist.subscribers.map { "\($0) subscribers" }, detail: nil, round: true)
        PlayButtons(count: artist.songs.count, onPlay: { shuffle in sheet.playSongs(artist.songs, shuffle: shuffle, title: artist.name) }, onDownload: { downloading = true }) {
            if let all = artist.songsPlaylistId {
                ActionPill(glyph: .music, label: "All songs") { open(.musicPlaylist(id: all, title: "\(artist.name): songs")) }
            }
        }
        if !artist.songs.isEmpty {
            SectionHeader(title: "Top songs").padding(.top, 8)
        }
        ForEach(Array(artist.songs.enumerated()), id: \.offset) { at, song in
            SongRow(song: song) { sheet.playSongs(artist.songs, from: at, title: artist.name) }
        }
        if let words = artist.description_ {
            Text(words).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(5)
        }
        MusicShelvesList(shelves: artist.shelves)
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.music.artist(id: id)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("artist", since: started) }
    }
}

/// The playlists for one mood or genre, as shelves.
struct MusicMoodView: View {
    let mood: Mood
    @State private var page: Loadable<MusicPage> = .loading

    var body: some View {
        MusicShelvesPage(title: mood.title, page: page) { Task { await load() } }
            .task { if page.value == nil { await load() } }
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.music.mood(mood: mood)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("mood", since: started) }
    }
}

/// Whatever a shelf's More, the charts or new releases lead to.
struct MusicMoreView: View {
    let browseId: String
    let title: String
    @State private var page: Loadable<MusicPage> = .loading

    var body: some View {
        MusicShelvesPage(title: title, page: page) { Task { await load() } }
            .task { if page.value == nil { await load() } }
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.music.shelf(browseId: browseId)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("music-more", since: started) }
    }
}

/// A page of music shelves under its title, every song of each shelf showing.
private struct MusicShelvesPage: View {
    @Environment(\.colors) private var colors
    let title: String
    let page: Loadable<MusicPage>
    let retry: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(title)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    switch page {
                    case .loading: RowsSkeleton(rows: 8).padding(.vertical, 20)
                    case .failed: ProblemView(retry: retry)
                    case .ready(let found): MusicShelvesList(shelves: found.shelves, wholeLists: true)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
    }
}

/// The top of an album, playlist or artist page: a big picture over its name and who made it.
private struct CollectionHead: View {
    @Environment(\.colors) private var colors
    let picture: String?
    let title: String
    let byline: String?
    let detail: String?
    let round: Bool
    var onByline: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 6) {
            RemotePicture(url: picture.flatMap { URL(string: $0) }, points: 208, placeholder: colors.surface)
                .frame(width: 208, height: 208)
                .clipShape(round ? AnyShape(Circle()) : AnyShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous)))
            Text(title)
                .font(TextStyle.heading)
                .foregroundStyle(colors.text)
                .multilineTextAlignment(.center)
                .padding(.top, 8)
            if let byline {
                if let onByline {
                    Button(action: onByline) {
                        Text(byline)
                            .font(TextStyle.label)
                            .foregroundStyle(colors.accent)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressStyle())
                } else {
                    Text(byline)
                        .font(TextStyle.label)
                        .foregroundStyle(colors.muted)
                        .multilineTextAlignment(.center)
                }
            }
            if let detail {
                Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(
            LinearGradient(colors: [colors.accent.opacity(0.10), Color.clear], startPoint: .top, endPoint: .bottom),
            in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous)
        )
        .riseIn(0)
    }
}

/// Play from the first song, all of them shuffled, and Download all, which asks how; `more` adds keys after them.
/// The row scrolls sideways when the keys don't fit. While `busy` reads the rest of the list, they wait.
private struct PlayButtons<More: View>: View {
    let count: Int
    var busy = false
    let onPlay: (_ shuffle: Bool) -> Void
    let onDownload: () -> Void
    @ViewBuilder var more: () -> More

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                PrimaryButton(label: "Play") { if !busy && count > 0 { onPlay(false) } }
                ActionPill(glyph: .shuffle, label: "Shuffle", enabled: count > 1 && !busy) { onPlay(true) }
                ActionPill(glyph: .offline, label: "Download all", enabled: count > 0, action: onDownload)
                more()
            }
        }
        .scrollBounceBehavior(.basedOnSize, axes: .horizontal)
    }
}

extension PlayButtons where More == EmptyView {
    init(count: Int, busy: Bool = false, onPlay: @escaping (_ shuffle: Bool) -> Void, onDownload: @escaping () -> Void) {
        self.init(count: count, busy: busy, onPlay: onPlay, onDownload: onDownload) { EmptyView() }
    }
}
