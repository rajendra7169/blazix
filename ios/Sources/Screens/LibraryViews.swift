import BlazixCore
import SwiftUI

/// Library: everything the person keeps on this phone. Where they left off,
/// the channels they follow, their lists, and the ways to make the app theirs.
struct LibraryView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    @State private var naming = false
    /// Said under the playlists when the service didn't make one on the account.
    @State private var playlistProblem: String?
    @State private var newName = ""
    @State private var filling = false
    @State private var linking = false

    var body: some View {
        let state = library.state
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                // Settings a tap away from the top of Library, as on Android.
                HStack(spacing: 0) {
                    Text("Library").font(TextStyle.display).foregroundStyle(colors.text)
                    Spacer(minLength: 0)
                    IconButton(.settings, label: "Settings") { open(.settings) }
                }
                .padding(.top, 12)
                .riseIn(0)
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
                                                RemotePicture(url: channel.picture.flatMap { URL(string: $0) }, points: 64)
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
                        PlaceRow(glyph: savedGlyph(kind), title: kind.rawValue, detail: countText(state, kind)) { open(.saved(kind)) }
                    }
                    PlaceRow(
                        glyph: .music,
                        title: "Saved sounds",
                        detail: state.sounds.isEmpty ? "Sounds from short videos" : state.sounds.count == 1 ? "1 sound" : "\(state.sounds.count) sounds"
                    ) { open(.savedSounds) }
                    PlaceRow(glyph: .timer, title: "Fill my time", detail: "A queue that fits the minutes you have") { filling = true }
                    PlaceRow(glyph: .star, title: "Moments", detail: state.moments.isEmpty ? "Seconds you mark in videos, with notes" : "\(state.moments.count) marked") { open(.moments) }
                    // Premieres and live broadcasts the person asked to be told about.
                    RemindersRow { open(.reminders) }
                    // With the Offline tab taken out of the bar, downloads open from here.
                    if appearance.hiddenTabs.contains(AppTab.offline.name) {
                        PlaceRow(glyph: .offline, title: "Downloads", detail: "Videos kept to watch with no connection") { open(.offline) }
                    }
                }
                .riseIn(3)
                // The playlists, made or saved, as the service's app shows them: stacked cards in a row.
                PlaylistsShelf(playlists: shelfPlaylists(state), onNew: {
                    newName = ""
                    naming = true
                }, onLinks: { linking = true })
                .padding(.top, 4)
                if let playlistProblem {
                    Text(playlistProblem).font(TextStyle.caption).foregroundStyle(colors.accent)
                }
                SectionHeader(title: "Make it yours").padding(.top, 4)
                CardGroup {
                    PlaceRow(glyph: .music, title: "Music", detail: "Songs, albums, artists and the words to songs") { open(.music) }
                    PlaceRow(glyph: .person, title: "Watch together", detail: "Watch with friends at the same moment, one choosing what plays") { TogetherModel.shared.open() }
                    PlaceRow(glyph: .person, title: "Account", detail: account.account.map { $0.name ?? "Signed in" } ?? "Not signed in") { open(.account) }
                    PlaceRow(glyph: .palette, title: "Look & feel", detail: "Theme, colours, layout and motion") {
                        LookAndFeelView.opening()
                        open(.lookAndFeel)
                    }
                    PlaceRow(glyph: .settings, title: "Settings", detail: "Playing, feeds, downloads and privacy") { open(.settings) }
                    PlaceRow(
                        glyph: .later,
                        title: "Time watched",
                        detail: "Today \(watchedText(library.state.watchedOn(day: localDay()))) · this week \(watchedText(library.state.watchedInWeekTo(day: localDay())))"
                    ) { open(.settingsPage("wellbeing")) }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .newPlaylistAsk(isPresented: $naming) { playlistProblem = $0 }
        .task(id: playlistProblem) {
            guard playlistProblem != nil else { return }
            try? await Task.sleep(for: .seconds(3.5))
            if !Task.isCancelled { playlistProblem = nil }
        }
        .sheet(isPresented: $filling) { FillTimeSheet() }
        .sheet(isPresented: $linking) {
            MakeFromLinksSheet { id in open(.myPlaylist(id)) }
        }
    }
}

func savedGlyph(_ kind: SavedKind) -> Glyph {
    switch kind {
    case .history: .history
    case .liked: .heart
    case .watchLater: .later
    case .subscriptions: .check
    case .playlists: .save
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
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let kind: SavedKind
    /// A long list can be searched, by title or channel.
    @State private var typed = ""
    @State private var grouping = false
    /// In history, the short videos rather than the others.
    @State private var shortsShown = false
    /// Videos in History, Liked and Watch later can be picked together with a hold, to act on at once.
    @StateObject private var selection = Selection()

    var body: some View {
        let list = savedItems(library.state, kind)
        // History keeps videos and short videos apart, with a switch between them at the top.
        let shortCount = kind == .history ? list.filter { ($0 as? ItemVideo)?.isShort == true }.count : 0
        let split = shortCount > 0
        let part = split ? list.filter { (($0 as? ItemVideo)?.isShort == true) == shortsShown } : list
        let words = typed.trimmingCharacters(in: .whitespaces)
        let shown = words.isEmpty ? part : part.filter { item in searchWords(item).contains { $0.localizedCaseInsensitiveContains(words) } }
        let videos = kind == .history || kind == .liked || kind == .watchLater
        let pickable = videos && !(split && shortsShown)
        VStack(spacing: 0) {
            if pickable && selection.active {
                SelectionBar(selection: selection, videos: shown.compactMap { ($0 as? ItemVideo).map(VideoData.init) }, removeLabel: "Take these out of \(kind.rawValue)") { picked in
                    for video in picked { remove(video.id) }
                }
            } else {
            ScreenHeader(kind.rawValue) {
                // The channels followed can be put in groups, which show as chips over the subscriptions.
                if kind == .subscriptions && !list.isEmpty {
                    HeaderTextButton("Groups") { grouping = true }
                }
                if kind == .history && !list.isEmpty {
                    HeaderTextButton("Clear") {
                        library.store.clearHistory()
                        Services.engine.originalTitles.clear()
                    }
                }
            }
            }
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    if split {
                        HStack(spacing: 8) {
                            Chip(label: "Videos · \(list.count - shortCount)", selected: !shortsShown) { shortsShown = false }
                            Chip(label: "Shorts · \(shortCount)", selected: shortsShown) { shortsShown = true }
                        }
                    }
                    if list.count > 8 {
                        HStack(spacing: 10) {
                            LineIcon(.search, size: 18).foregroundStyle(colors.muted)
                            TextField("", text: $typed, prompt: Text("Search this list").foregroundStyle(colors.faint))
                                .font(TextStyle.body)
                                .foregroundStyle(colors.text)
                                .textInputAutocapitalization(.never)
                            if !typed.isEmpty { IconButton(.close, label: "Clear", tint: colors.muted) { typed = "" } }
                        }
                        .padding(.leading, 16)
                        .padding(.trailing, 4)
                        .frame(height: 48)
                        .background(colors.surface, in: Capsule())
                    }
                    if list.isEmpty {
                        EmptyStateView(glyph: savedGlyph(kind), title: emptyTitle, help: emptyHelp)
                    } else if shown.isEmpty {
                        EmptyStateView(glyph: .search, title: "Nothing here matches", help: "Try other words.")
                    } else if split && shortsShown {
                        // Short videos stand upright, three to a row; each opens in the short-video player.
                        let shorts = shown.compactMap { ($0 as? ItemVideo).map(VideoData.init) }
                        ForEach(Array(stride(from: 0, to: shorts.count, by: 3)), id: \.self) { start in
                            let row = Array(shorts[start ..< min(start + 3, shorts.count)])
                            HStack(alignment: .top, spacing: 10) {
                                ForEach(row) { short in ShortTile(video: short, fill: true) }
                                ForEach(0 ..< (3 - row.count), id: \.self) { _ in Color.clear.frame(maxWidth: .infinity) }
                            }
                        }
                    } else if videos {
                        // Each video can be taken out of the list on its own.
                        ForEach(shown.compactMap { ($0 as? ItemVideo).map(VideoData.init) }) { data in
                            // A short video opens in the short-video player, as everywhere.
                            VideoRow(video: data, remove: selection.active ? nil : RowRemoval(label: "Take out of \(kind.rawValue)") { remove(data.id) }) {
                                // Liked videos and Watch later play on through the list from the video tapped, as the
                                // service's own lists do; History is a record, so a video from it plays on its own.
                                if kind == .liked || kind == .watchLater {
                                    playAsList(data, among: shown, title: kind.rawValue, sheet: sheet, open: open)
                                } else if let item = data.item { open(item) } else { open(.watch(data)) }
                            }
                            .environment(\.selection, selection)
                        }
                    } else {
                        // Saved playlists are a list to look down, so they stay rows even when the feed shows large cards.
                        FeedView(items: shown, chosen: kind == .playlists ? CardLayout.list : nil)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
            .scrollDismissesKeyboard(.immediately)
        }
        .background(colors.ground)
        .sheet(isPresented: $grouping) { ChannelGroupsSheet() }
        // Switching between videos and short videos lets go of what was picked.
        .onChange(of: shortsShown) { _, _ in selection.clear() }
        // History opened looks at the account's history again, so another device's videos show here.
        .onAppear { if kind == .history { AccountSync.shared.look(library.store) } }
    }

    private func remove(_ id: String) {
        switch kind {
        case .history: library.store.removeFromHistory(id: id)
        case .liked: library.store.removeLike(id: id)
        default: library.store.removeFromWatchLater(id: id)
        }
    }

    private func searchWords(_ item: any Item) -> [String] {
        if let video = item as? ItemVideo { return [video.title, video.channelName].compactMap { $0 } }
        if let channel = item as? ItemChannel { return [channel.name] }
        if let playlist = item as? ItemPlaylist { return [playlist.title, playlist.channelName].compactMap { $0 } }
        return []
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
        case .history: "Videos you watch show up here, with where you stopped. It stays on this device."
        case .liked: "Tap Like under any video to keep it here."
        case .watchLater: "Tap Watch later under any video to come back to it."
        case .subscriptions: "Follow a channel from its page or a video's, and its new uploads come to Home. No account needed."
        case .playlists: "Save any playlist from its page to find it here."
        }
    }
}

/// Offline: videos downloaded to watch without a connection, the person's own and the ones
/// Offline picks keeps ready, in the same cards as Home's feed, each with its menu to delete it.
/// The heading's settings button sets how many videos are kept ready and at what quality.
/// They stay inside Blazix.
struct OfflineView: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @ObservedObject private var network = NetworkState.shared
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var removing: DownloadItem?
    @State private var settings = false
    /// Downloads can be picked together with a hold, to play, add to a playlist or delete at once.
    @StateObject private var selection = Selection()
    /// The picked downloads to delete, once asked.
    @State private var deletingPicked: [VideoData] = []
    /// Videos or Shorts, one kind at a time, as picked at the top; kept between visits.
    @AppStorage("offline.shortsShown") private var shortsShown = false
    /// Opened from the Library, with the Offline tab out of the bar: it has a way back in place of the tab's title.
    var opened = false

    var body: some View {
        // Everything ready, newest first, of the kind picked; the person's own downloads still coming, with their progress.
        let readyAll = downloads.items.filter { $0.isDone }.sorted { $0.at > $1.at }
        let ready = readyAll.filter { $0.isShort == shortsShown }
        VStack(spacing: 0) {
            if opened {
                ScreenHeader("Offline") {
                    selectButton(ready)
                    IconButton(.settings, label: "Offline settings") { settings = true }
                }
            }
            list(ready, readyAll: readyAll)
        }
        .background(colors.ground)
        // Downloads made before channels were kept get their channel's picture once, while online.
        .task(id: "\(network.online)|\(readyAll.count)") {
            guard network.online else { return }
            for item in readyAll.filter({ $0.channelPicture == nil }).prefix(Self.channelsFilled) {
                guard let channel = ((try? await Services.engine.videoPage(id: item.id)) ?? nil)?.channel else { continue }
                if Task.isCancelled { return }
                downloads.downloads.describeChannel(id: item.id, channelId: channel.id, picture: channel.thumbnails.last?.url)
            }
            // The pictures of downloads made before they were kept are kept now, so their cards show them with no connection.
            if !Task.isCancelled { try? await downloads.downloads.keepAllPictures() }
        }
        .sheet(isPresented: $settings) { OfflineSettingsSheet() }
        // While downloads are picked, their bar lies over the top.
        .overlay(alignment: .top) {
            if selection.active {
                SelectionBar(selection: selection, videos: ready.compactMap { $0.toItem() }.map(VideoData.init), canDownload: false, removeLabel: "Delete these from this device") { picked in
                    deletingPicked = picked
                }
            }
        }
        .confirmDialog(
            "Delete \(videosText(deletingPicked.count))?",
            isPresented: Binding(get: { !deletingPicked.isEmpty }, set: { if !$0 { deletingPicked = [] } }),
            message: "They go from this device. You can download them again any time.",
            confirm: "Delete"
        ) {
            for video in deletingPicked { downloads.downloads.remove(id: video.id) }
            deletingPicked = []
        }
        .confirmDialog(
            "Remove this download?",
            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
            message: removing.map { "\"\($0.title)\" goes from this device. You can download it again any time." } ?? "",
            confirm: "Remove"
        ) {
            if let item = removing { downloads.downloads.remove(id: item.id) }
            removing = nil
        }
    }

    private func list(_ ready: [DownloadItem], readyAll: [DownloadItem]) -> some View {
        // Everything still coming shows with its progress, the picks too, so it's clear what is on its way.
        let waiting = downloads.items.filter { !$0.isDone }
        let current = prefs.current
        let size = sizeText(downloads.items.reduce(Int64(0)) { $0 + (downloads.live[$1.id] ?? $1.bytesDone) })
        return ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 2) {
                    if !opened {
                        HStack {
                            Text("Offline").font(TextStyle.display).foregroundStyle(colors.text)
                            Spacer(minLength: 0)
                            selectButton(ready)
                            IconButton(.settings, label: "Offline settings") { settings = true }
                        }
                    }
                    Text("\(videosText(readyAll.count)) · \(size)").font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                .padding(.top, opened ? 4 : 12)
                .riseIn(0)
                if !readyAll.isEmpty {
                    HStack(spacing: 8) {
                        Chip(label: "Videos", selected: !shortsShown) {
                            shortsShown = false
                            selection.pickNone()
                        }
                        Chip(label: "Shorts", selected: shortsShown) {
                            shortsShown = true
                            selection.pickNone()
                        }
                    }
                }
                if !waiting.isEmpty {
                    // With several on their way, they pause together, or carry on together.
                    let going = waiting.contains { $0.isRunning }
                    if waiting.count > 1 {
                        SectionHeader(title: "Downloading", action: going ? "Pause all" : "Resume all") {
                            if going { downloads.downloads.pauseAll() } else { downloads.downloads.resumeAll() }
                        }
                    } else {
                        SectionHeader(title: "Downloading")
                    }
                    ForEach(waiting, id: \.id) { item in downloadRow(item) }
                }
                if ready.isEmpty && !readyAll.isEmpty {
                    Text(shortsShown ? "No Shorts saved yet. Tap Download on any Short to keep it here." : "No videos saved yet, only Shorts.")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                } else if ready.isEmpty {
                    EmptyStateView(
                        glyph: .offline,
                        title: "Nothing saved for offline yet",
                        help: current.offlinePicks
                            ? "Videos picked for you download the next time the phone is on Wi-Fi. Tap Download under any video to keep one too."
                            : "Tap Download under any video, or turn on Offline picks with the settings button, to always have something ready with no internet."
                    )
                    .riseIn(2)
                } else {
                    // The same cards as Home's feed, so what is saved feels like the rest of the app; each has
                    // its three dots, where it can be deleted. Short videos stand two in a row after them, as
                    // Home shows them, every one of them.
                    let saved = ready.compactMap { $0.toItem() }
                    let shorts = saved.filter { $0.isShort }
                    // Home's cards, or a list as the service's app keeps its downloads, as picked in Offline's settings.
                    Group {
                        DeviceFeed(items: saved.filter { !$0.isShort }, layout: current.offlineList ? CardLayout.list : nil)
                        if !shorts.isEmpty {
                            offlineShorts(ready.filter(\.isShort))
                        }
                    }
                    .environment(\.selection, selection)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
    }

    /// The Shorts kept for offline, small and plain, two to a row. One tapped plays in the Shorts player over these
    /// ones only, from their files, swiped either way.
    private func offlineShorts(_ items: [DownloadItem]) -> some View {
        let ids = items.map(\.id)
        return VStack(spacing: 10) {
            ForEach(Array(stride(from: 0, to: items.count, by: 2)), id: \.self) { start in
                HStack(alignment: .top, spacing: 10) {
                    OfflineShortTile(item: items[start]) { open(.shortsOf(start: items[start].id, ids: ids, ends: true)) }
                    if start + 1 < items.count {
                        OfflineShortTile(item: items[start + 1]) { open(.shortsOf(start: items[start + 1].id, ids: ids, ends: true)) }
                    } else {
                        Color.clear.frame(maxWidth: .infinity)
                    }
                }
            }
        }
    }

    /// Downloads can be picked together from here as well as with a hold, to delete many at once.
    @ViewBuilder
    private func selectButton(_ ready: [DownloadItem]) -> some View {
        if !ready.isEmpty && !selection.active {
            Button { selection.begin() } label: {
                Text("Select").font(TextStyle.label).foregroundStyle(colors.accent)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .contentShape(Capsule())
            }
            .buttonStyle(PressStyle())
        }
    }

    /// How many old downloads get their channel's picture filled in each time Offline opens online.
    private static let channelsFilled = 20

    /// A download under way, with its progress, pause or carry on, and cancel, which is asked about first.
    private func downloadRow(_ item: DownloadItem) -> some View {
        let done = downloads.live[item.id] ?? item.bytesDone
        let fraction = item.bytesTotal > 0 ? min(max(Double(done) / Double(item.bytesTotal), 0), 1) : 0
        let state: String
        switch item.state {
        case DownloadState.downloading: state = "\(Int(fraction * 100))% · \(sizeText(done)) of \(sizeText(item.bytesTotal))"
        case DownloadState.queued: state = item.picked ? "Waits for Wi-Fi or its turn" : "Waiting its turn"
        case DownloadState.paused: state = "Paused at \(Int(fraction * 100))%"
        default: state = item.problem ?? "The download stopped"
        }
        let running = item.state == DownloadState.downloading || item.state == DownloadState.queued
        return HStack(spacing: 12) {
            Thumbnail(url: URL(string: item.picture ?? "https://i.ytimg.com/vi/\(item.id)/hqdefault.jpg"), radius: Corners.small)
                .frame(width: 120, height: 120 * 9 / 16)
            VStack(alignment: .leading, spacing: 6) {
                Text(item.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                GeometryReader { bar in
                    ZStack(alignment: .leading) {
                        Capsule().fill(colors.line)
                        Capsule().fill(colors.accent).frame(width: bar.size.width * fraction)
                    }
                }
                .frame(height: 4)
                Text(item.picked ? "Picked for you · \(state)" : state).font(TextStyle.caption).foregroundStyle(colors.muted)
            }
            IconButton(running ? .pause : .play, label: running ? "Pause" : "Carry on") {
                if running { downloads.downloads.pause(id: item.id) } else { downloads.downloads.resume(id: item.id) }
            }
            IconButton(.close, label: "Cancel", tint: colors.muted) {
                removing = item
            }
        }
    }
}

/// What Offline keeps ready by itself: Offline picks on or off, how many videos, at what quality,
/// and whether only on Wi-Fi, with a way to pick again now.
private struct OfflineSettingsSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let current = prefs.current
        FitScroll {
            VStack(alignment: .leading, spacing: 14) {
                Text("Saved for offline").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("Show videos as").font(TextStyle.label).foregroundStyle(colors.text)
                HStack(spacing: 8) {
                    Chip(label: "Cards", selected: !current.offlineList) { prefs.update { $0.with(offlineList: false) } }
                    Chip(label: "List", selected: current.offlineList) { prefs.update { $0.with(offlineList: true) } }
                }
                ToggleRow(
                    title: "Offline picks",
                    help: "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection",
                    isOn: Binding(get: { current.offlinePicks }, set: { on in
                        prefs.update { $0.with(offlinePicks: on) }
                        OfflinePicksWork.turn(on: on || current.offlineShortPicks)
                    }),
                    glyph: .sparkle
                )
                .padding(.horizontal, -14)
                if current.offlinePicks {
                    Text("How many videos").font(TextStyle.label).foregroundStyle(colors.text)
                    chips([5, 10, 20, 30], chosen: Int(current.offlinePicksCount), label: { "\($0)" }) { n in
                        prefs.update { $0.with(offlinePicksCount: Int32(n)) }
                        Task { await OfflinePicksWork.refresh() }
                    }
                }
                ToggleRow(
                    title: "Offline Shorts",
                    help: "Shorts picked for you that you haven't watched, downloaded ahead to swipe through with no connection",
                    isOn: Binding(get: { current.offlineShortPicks }, set: { on in
                        prefs.update { $0.with(offlineShortPicks: on) }
                        OfflinePicksWork.turn(on: on || current.offlinePicks)
                    }),
                    glyph: .shorts
                )
                .padding(.horizontal, -14)
                if current.offlineShortPicks {
                    Text("How many Shorts").font(TextStyle.label).foregroundStyle(colors.text)
                    chips(Self.shortCounts, chosen: Int(current.offlineShortPicksCount), label: { "\($0)" }) { n in
                        prefs.update { $0.with(offlineShortPicksCount: Int32(n)) }
                        Task { await OfflinePicksWork.refresh() }
                    }
                }
                // Videos and Shorts come at one quality, and on the same networks.
                if current.anyOfflinePicks {
                    Text("Quality").font(TextStyle.label).foregroundStyle(colors.text)
                    chips([360, 480, 720, 1080], chosen: Int(current.offlinePicksHeight), label: { "\($0)p" }) { h in
                        prefs.update { $0.with(offlinePicksHeight: Int32(h)) }
                        // Picks still on their way come at the new quality too, not only the ones picked from now on.
                        Services.downloads.retargetPicks(maxHeight: Int32(h))
                    }
                    Text(Self.sizeWords(current))
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                    ToggleRow(
                        title: "Only on Wi-Fi",
                        help: "Off lets them download on mobile data too",
                        isOn: Binding(get: { current.offlinePicksWifiOnly }, set: { on in
                            prefs.update { $0.with(offlinePicksWifiOnly: on) }
                            PickGate.shared.set(wifiOnly: on)
                            Services.downloads.nudge()
                        }),
                        glyph: .wifi
                    )
                    .padding(.horizontal, -14)
                    PrimaryButton(label: current.offlinePicks ? "Pick new videos now" : "Pick new Shorts now") {
                        Task { await OfflinePicksWork.refresh() }
                        dismiss()
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 24)
            .padding(.bottom, 24)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    /// A row of chips to pick one of `values`, the chosen one lit.
    private func chips(_ values: [Int], chosen: Int, label: @escaping (Int) -> String, onPick: @escaping (Int) -> Void) -> some View {
        HStack(spacing: 8) {
            ForEach(values, id: \.self) { value in
                Chip(label: label(value), selected: value == chosen) { onPick(value) }
            }
        }
    }

    /// How many picked Shorts can be kept ready.
    private static let shortCounts = [10, 20, 30, 50]

    /// Roughly how much room the picks take at their quality, the videos and the Shorts as they are on; a Short of
    /// about a minute takes a tenth of the room of a ten-minute pick.
    private static func sizeWords(_ current: Preferences) -> String {
        let videos = current.offlinePicks ? Int(current.offlinePicksCount) : 0
        let shorts = current.offlineShortPicks ? Int(current.offlineShortPicksCount) : 0
        let each = bytesPerPick(Int(current.offlinePicksHeight))
        let bytes = Int64(videos) * each + Int64(shorts) * each / 10
        let what = [videos > 0 ? videosText(videos) : nil, shorts > 0 ? "\(shorts) Shorts" : nil].compactMap { $0 }.joined(separator: " and ")
        return "About \(sizeText(bytes)) for \(what)"
    }

    /// Roughly how big one pick of about ten minutes is at `height`.
    private static func bytesPerPick(_ height: Int) -> Int64 {
        let mb: Int64 = height <= 360 ? 60 : height <= 480 ? 100 : height <= 720 ? 200 : 380
        return mb << 20
    }
}

/// A playlist the person made: play it, rename it, take videos out, or delete it.
struct MyPlaylistView: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var editing = false
    @State private var renaming = false
    @State private var deleting = false
    @State private var sorting = false
    @State private var newName = ""
    /// The playlist as a text file, while the system's save dialog is open for it.
    @State private var linksFile: TextFile?
    /// Its videos can be picked together with a hold, to play, download, add elsewhere or take out at once.
    @StateObject private var selection = Selection()

    var body: some View {
        let playlist = library.state.myPlaylist(id: id)
        let finished = playlist.map(watched) ?? []
        VStack(spacing: 0) {
        if let playlist, selection.active, !editing {
            SelectionBar(selection: selection, videos: playlist.videos.compactMap { $0.toItem() }.map(VideoData.init), removeLabel: "Take these out of this playlist") { picked in
                library.store.removeVideosFromPlaylist(id: id, videoIds: Set(picked.map(\.id)))
            }
        } else {
        ScreenHeader(playlist?.name ?? "Playlist") {
            if let playlist, !playlist.videos.isEmpty {
                HeaderTextButton(editing ? "Done" : "Edit") {
                    editing.toggle()
                    selection.clear()
                }
            }
        }
        }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                if let playlist {
                    Thumbnail(url: playlist.picture.flatMap { URL(string: $0) }, corner: videosText(playlist.videos.count), radius: Corners.card)
                        .aspectRatio(16 / 9, contentMode: .fit)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(playlist.name).font(TextStyle.heading).foregroundStyle(colors.text)
                        // How long it all takes, from the videos whose length is known.
                        let seconds = playlist.videos.reduce(Int64(0)) { $0 + ($1.lengthSeconds?.int64Value ?? 0) }
                        if seconds > 0 {
                            Text("\(videosText(playlist.videos.count)) · \(durationText(seconds)) in all")
                                .font(TextStyle.caption)
                                .foregroundStyle(colors.muted)
                        }
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            if !playlist.videos.isEmpty {
                                ActionPill(glyph: .play, label: "Play all") { sheet.playList(PlayingList(title: playlist.name, videos: playlist.videos.compactMap { $0.toItem() }.map(VideoData.init))) }
                                ActionPill(glyph: .shuffle, label: "Shuffle") { sheet.playList(PlayingList(title: playlist.name, videos: playlist.videos.shuffled().compactMap { $0.toItem() }.map(VideoData.init))) }
                                ActionPill(glyph: .tune, label: "Sort") { sorting = true }
                            }
                            if editing && !finished.isEmpty {
                                ActionPill(glyph: .check, label: "Take out \(finished.count) watched") {
                                    library.store.removeVideosFromPlaylist(id: id, videoIds: finished)
                                }
                            }
                            if !playlist.videos.isEmpty {
                                // As words: its name, then a link to each video, one a line, which Make from links reads back.
                                ActionPill(glyph: .share, label: "Share as links") { openShareSheet(text: PlaylistLinks.shared.asText(playlist: playlist)) }
                                ActionPill(glyph: .exportFile, label: "Save as a text file") { linksFile = TextFile(text: PlaylistLinks.shared.asText(playlist: playlist)) }
                            }
                            ActionPill(glyph: .palette, label: "Rename") {
                                newName = playlist.name
                                renaming = true
                            }
                            ActionPill(glyph: .close, label: "Delete") { deleting = true }
                        }
                    }
                    if playlist.videos.isEmpty {
                        EmptyStateView(glyph: .save, title: "Nothing here yet", help: "Tap Save under any video and pick this playlist.")
                    } else if editing {
                        ForEach(Array(playlist.videos.enumerated()), id: \.element.id) { index, saved in
                            HStack {
                                if let item = saved.toItem() { VideoRow(video: VideoData(item)) }
                                // Earlier and later move a video one place at a time.
                                VStack(spacing: 0) {
                                    if index > 0 {
                                        IconButton(.up, label: "Move earlier", tint: colors.muted) {
                                            library.store.moveInPlaylist(id: id, videoId: saved.id, steps: -1)
                                        }
                                    }
                                    if index < playlist.videos.count - 1 {
                                        IconButton(.down, label: "Move later", tint: colors.muted) {
                                            library.store.moveInPlaylist(id: id, videoId: saved.id, steps: 1)
                                        }
                                    }
                                }
                                IconButton(.close, label: "Take out of this playlist", tint: colors.muted) {
                                    library.store.removeFromPlaylist(id: id, videoId: saved.id)
                                }
                            }
                        }
                    } else {
                        // A video tapped plays with the playlist after it, a short among the playlist's short videos.
                        FeedView(items: playlist.videos.compactMap { $0.toItem() })
                            .environment(\.selection, selection)
                            .playsAsList(playlist.videos.compactMap { $0.toItem() }, title: playlist.name)
                    }
                } else {
                    EmptyStateView(glyph: .save, title: "This playlist is gone", help: "It was deleted.")
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        }
        .background(colors.ground)
        .nameDialog("Rename playlist", isPresented: $renaming, initial: newName, confirm: "Save") { name in
            library.store.renamePlaylist(id: id, name: name)
        }
        .fileExporter(
            isPresented: Binding(get: { linksFile != nil }, set: { if !$0 { linksFile = nil } }),
            document: linksFile,
            contentType: .plainText,
            defaultFilename: playlist.map { String(PlaylistLinks.shared.fileName(playlist: $0).dropLast(4)) }
        ) { result in
            if case .success = result, let playlist { AppToast.shared.say("Saved \(playlist.name) as a text file") }
        }
        // Videos known only by their links, as in a playlist made from links, get their titles while it is open.
        .task(id: "\(id)|\(playlist.map(unnamed).map(\.isEmpty) ?? true)") {
            guard let playlist, case let ids = unnamed(playlist), !ids.isEmpty else { return }
            try? await Services.engine.nameVideos(ids: ids, library: library.store)
        }
        .confirmDialog("Delete this playlist?", isPresented: $deleting, message: "The videos stay on the service; only this list goes.", confirm: "Delete") {
            library.store.deletePlaylist(id: id)
            dismiss()
        }
        .sheet(isPresented: $sorting) {
            PlaylistSortSheet { order in
                library.store.sortPlaylist(id: id, order: order)
                sorting = false
            }
        }
    }

    /// The videos in `playlist` known only by their links, with no title yet.
    private func unnamed(_ playlist: MyPlaylist) -> [String] {
        playlist.videos.filter { $0.title.trimmingCharacters(in: .whitespaces).isEmpty }.map(\.id)
    }

    /// The videos in `playlist` already watched to the end, to take out in one go.
    private func watched(_ playlist: MyPlaylist) -> Set<String> {
        let done = Set(library.state.history.filter { $0.lengthSeconds != nil && !$0.isUnfinished && $0.positionSeconds > 0 }.map(\.id))
        return Set(playlist.videos.map(\.id).filter { done.contains($0) })
    }
}

/// The orders a playlist of the person's own can be put in, to pick one.
private struct PlaylistSortSheet: View {
    @Environment(\.colors) private var colors
    let onPick: (PlaylistOrder) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Sort").font(TextStyle.heading).foregroundStyle(colors.text).padding(.horizontal, 20).padding(.vertical, 8)
            ForEach(PlaylistOrder.entries, id: \.self) { order in
                Button { onPick(order) } label: {
                    Text(order.title)
                        .font(TextStyle.body)
                        .foregroundStyle(colors.text)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 14)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            Spacer(minLength: 0)
        }
        .padding(.top, 20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}

/// Moments: the seconds of videos the person marked, with their notes, newest first. Each opens
/// its video at that second, can be shared as a link to it, or forgotten.
struct MomentsView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open

    var body: some View {
        let moments = library.state.moments
        VStack(spacing: 0) {
            ScreenHeader("Moments")
            if moments.isEmpty {
                EmptyStateView(
                    glyph: .star,
                    title: "No moments yet",
                    help: "While a video plays, open its settings and pick Mark this moment. The second you marked, with your note, waits here and on the video's seek bar."
                )
                .frame(maxHeight: .infinity, alignment: .top)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        ForEach(moments, id: \.key) { moment in row(moment) }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                }
            }
        }
        .background(colors.ground)
    }

    private func row(_ moment: Moment) -> some View {
        let time = durationText(moment.atMs / 1000)
        return HStack(alignment: .center, spacing: 12) {
            Button { play(moment) } label: {
                HStack(alignment: .center, spacing: 12) {
                    Thumbnail(url: moment.picture.flatMap { URL(string: $0) }, corner: time, radius: Corners.small)
                        .frame(width: 132, height: 74)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(moment.note.trimmingCharacters(in: .whitespaces).isEmpty ? "At \(time)" : moment.note)
                            .font(TextStyle.title)
                            .foregroundStyle(colors.text)
                            .lineLimit(3)
                        Text(moment.title).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(2)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            VStack(spacing: 0) {
                IconButton(.share, label: "Share this moment") { openShareSheet(for: moment.link) }
                IconButton(.trash, label: "Forget this moment") { library.store.forgetMoment(key: moment.key) }
            }
        }
    }

    /// Plays the moment's video from its second: the one open now jumps there, another opens there.
    private func play(_ moment: Moment) {
        let seconds = Double(moment.atMs) / 1000
        if sheet.video?.id == moment.videoId {
            playback.seek(to: seconds)
            sheet.expand()
            return
        }
        sheet.startAt = seconds
        let saved = SavedVideo(id: moment.videoId, title: moment.title, channelName: moment.channelName, channelId: nil, lengthSeconds: nil, picture: moment.picture, isShort: false, positionSeconds: 0, at: 0)
        open(.watch(saved.toItem().map(VideoData.init) ?? VideoData(id: moment.videoId, title: moment.title, channel: moment.channelName, meta: "", picture: moment.picture.flatMap { URL(string: $0) }, corner: nil, badge: nil)))
    }
}

/// Fill my time: the person says how long they have, and gets a queue that fits it, from Watch
/// later, the videos they started, and, if they like, what is new from the channels they follow.
/// Nothing plays until they ask.
struct FillTimeSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var minutes = 30
    @State private var withNew = false
    /// New uploads, read only when asked for; nil while they are being read.
    @State private var fresh: [SavedVideo]? = []

    private static let choices = [10, 15, 20, 30, 45, 60, 90, 120]

    var body: some View {
        let state = library.state
        let finished = Set(state.history.filter { !$0.isUnfinished }.map(\.id))
        let candidates = state.watchLater + state.unfinished + (fresh ?? []).filter { !finished.contains($0.id) }
        let picked = TimeFillKt.fillTime(candidates: candidates, minutes: Int32(minutes))
        let filled = picked.reduce(Int64(0)) { $0 + ($1.secondsLeft()?.int64Value ?? 0) }
        let videos = picked.compactMap { $0.toItem() }.map(VideoData.init)
        FitScroll {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Fill my time").font(TextStyle.heading).foregroundStyle(colors.text)
                    Text("Say how long you have, and get a queue that fits it, from Watch later and the videos you started.")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                }
                let flow = FlowRows(spacing: 8)
                flow {
                    ForEach(Self.choices, id: \.self) { each in
                        Chip(label: "\(each) min", selected: minutes == each) { minutes = each }
                    }
                }
                if !state.subscriptions.isEmpty {
                    ToggleRow(title: "Add new videos", help: "Ones you haven't watched, from the channels you follow", isOn: $withNew, glyph: .bell)
                }
                if fresh == nil {
                    Text("Looking at what's new…").font(TextStyle.caption).foregroundStyle(colors.muted)
                } else if videos.isEmpty {
                    Text("Nothing fits yet. Save videos to Watch later, or add new ones from the channels you follow.")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                } else {
                    Text("\(videos.count) \(videos.count == 1 ? "video" : "videos") · \(Self.minutesText(filled)) of \(minutes) min")
                        .font(TextStyle.title)
                        .foregroundStyle(colors.text)
                    ForEach(Array(videos.enumerated()), id: \.element.id) { index, video in
                        VideoRow(video: video) {
                            sheet.playList(PlayingList(title: "Fill my time", videos: videos), from: index)
                            dismiss()
                        }
                    }
                    Button {
                        sheet.playList(PlayingList(title: "Fill my time", videos: videos))
                        dismiss()
                    } label: {
                        Text("Play them")
                            .font(TextStyle.label)
                            .foregroundStyle(colors.onAccent)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(colors.accent, in: Capsule())
                    }
                    .buttonStyle(PressStyle())
                }
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task(id: withNew) {
            guard withNew else { return fresh = [] }
            fresh = nil
            let found = (try? await Services.engine.subscriptionFeed.latest(channels: library.state.subscriptions, shorts: false)) ?? []
            if !Task.isCancelled { fresh = found.map { SavedVideo.Companion.shared.from(video: $0) } }
        }
    }

    /// 1500 seconds as "25 min", 59 as "1 min".
    private static func minutesText(_ seconds: Int64) -> String { "\(max((seconds + 59) / 60, 1)) min" }
}

/// The person's groups of followed channels, such as News or Music: made, named, filled and
/// taken apart here. Each group becomes a chip over the subscriptions feed on Home.
struct ChannelGroupsSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    /// The group open now; nil shows the list of groups.
    @State private var open: String?
    @State private var naming = false
    @State private var renaming = false
    @State private var deleting = false

    var body: some View {
        let state = library.state
        let group = state.groups.first { $0.id == open }
        FitScroll {
            VStack(alignment: .leading, spacing: 12) {
                if let group {
                    HStack(spacing: 8) {
                        Text(group.name).font(TextStyle.heading).foregroundStyle(colors.text).frame(maxWidth: .infinity, alignment: .leading)
                        HeaderTextButton("Done") { open = nil }
                    }
                    HStack(spacing: 8) {
                        ActionPill(glyph: .edit, label: "Rename") { renaming = true }
                        ActionPill(glyph: .trash, label: "Delete") { deleting = true }
                    }
                    Text("Pick the channels in this group.").font(TextStyle.caption).foregroundStyle(colors.muted)
                    ForEach(state.subscriptions, id: \.id) { channel in
                        let inside = group.channelIds.contains(channel.id)
                        Button { library.store.toggleInGroup(id: group.id, channelId: channel.id) } label: {
                            HStack(spacing: 12) {
                                Initial(name: channel.name, picture: channel.picture.flatMap { URL(string: $0) })
                                    .frame(width: 36, height: 36)
                                Text(channel.name)
                                    .font(TextStyle.body)
                                    .foregroundStyle(colors.text)
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                // The whole row switches it; the switch only shows which way it is.
                                Toggle("", isOn: .constant(inside))
                                    .labelsHidden()
                                    .toggleStyle(EmberToggleStyle())
                                    .allowsHitTesting(false)
                            }
                            .padding(.vertical, 6)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(inside ? [.isSelected] : [])
                    }
                    if state.subscriptions.isEmpty {
                        Text("Follow channels first, then put them in groups.").font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                } else {
                    Text("Channel groups").font(TextStyle.heading).foregroundStyle(colors.text)
                    Text("Group the channels you follow, such as News or Music. Each group becomes a chip over your subscriptions on Home.")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                    ForEach(state.groups, id: \.id) { each in
                        PlaceRow(glyph: .rows, title: each.name, detail: "\(each.channelIds.count) \(each.channelIds.count == 1 ? "channel" : "channels")") { open = each.id }
                    }
                    ActionPill(glyph: .plus, label: "New group") { naming = true }
                }
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .nameDialog("New group", isPresented: $naming, initial: "", confirm: "Create", hint: "Such as News or Music") { name in
            open = library.store.createGroup(name: name)
        }
        .nameDialog("Rename group", isPresented: $renaming, initial: group?.name ?? "", confirm: "Save") { name in
            if let group { library.store.renameGroup(id: group.id, name: name) }
        }
        .confirmDialog("Delete this group?", isPresented: $deleting, message: "The channels stay followed; only the group goes.", confirm: "Delete") {
            if let group { library.store.deleteGroup(id: group.id) }
            open = nil
        }
    }
}

/// A Short kept for offline, small and plain: its upright picture, and how long and how big it is in the corner.
/// A tap plays it, or picks it while picking; a hold starts picking, or opens its menu where nothing is picked.
private struct OfflineShortTile: View {
    let item: DownloadItem
    let onOpen: () -> Void
    @State private var menuOpen = false

    var body: some View {
        let length = item.lengthSeconds > 0 ? durationText(item.lengthSeconds) : nil
        let bytes = item.bytesTotal > 0 ? item.bytesTotal : item.bytesDone
        let corner = [length, bytes > 0 ? sizeText(bytes) : nil].compactMap { $0 }.joined(separator: " · ")
        let picture = item.pictureFile.map { URL(fileURLWithPath: $0) } ?? URL(string: item.picture ?? "https://i.ytimg.com/vi/\(item.id)/hqdefault.jpg")
        let tile = Button { if !menuOpen { onOpen() } } label: {
            Thumbnail(url: picture, corner: corner.isEmpty ? nil : corner, radius: Corners.small, points: 240, pickId: item.id, fallback: item.picture.flatMap(URL.init(string:)))
                .frame(maxWidth: .infinity)
                .aspectRatio(9 / 16, contentMode: .fit)
        }
        .buttonStyle(PressStyle())
        if let video = item.toItem() {
            tile.holdsMenu(for: VideoData(video), open: $menuOpen)
        } else {
            tile
        }
    }
}
