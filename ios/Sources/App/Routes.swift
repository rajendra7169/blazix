import BlazixCore
import SwiftUI

/// Every screen that can be opened on top of a tab.
enum Route: Hashable {
    case watch(VideoData)
    /// Short videos one at a time, starting at this id.
    case shorts(String)
    case channel(id: String, name: String?)
    /// A channel's page on one of its tabs, such as its short videos, from a short's maker.
    case channelTab(id: String, name: String?, tab: ChannelTabKind)
    /// Short videos from `start`, only those of `ids`, such as a sound's; with `ends`, nothing after them and
    /// the ones before `start` a swipe back, as Offline's Shorts.
    case shortsOf(start: String, ids: [String], ends: Bool = false)
    /// A sound of short videos, with every short made with it; `fromShort` is where it was found.
    case sound(key: String, title: String, picture: String?, fromShort: String)
    /// The sounds the person saved.
    case savedSounds
    case playlist(id: String, title: String?)
    case topic(Topic)
    case shelf(ShelfData)
    case saved(SavedKind)
    /// A playlist the person made.
    case myPlaylist(String)
    /// Every playlist, made or saved.
    case playlists
    case account
    case signIn
    case settings
    /// One page of the settings, by the name its part goes by, such as "playing".
    case settingsPage(String)
    case lookAndFeel
    /// The music hub: moods, the music home's shelves, and music search.
    case music
    case musicAlbum(id: String, title: String?)
    case musicArtist(id: String, name: String?)
    case musicPlaylist(id: String, title: String?)
    /// The playlists for one mood or genre.
    case musicMood(Mood)
    /// Everything a music shelf's "More" leads to.
    case musicMore(browseId: String, title: String)
    /// The downloads, opened from the Library when the Offline tab is out of the bar.
    case offline
    /// The seconds of videos the person marked, with their notes.
    case moments
    /// The premieres and live broadcasts the person asked to be told about.
    case reminders
    /// The bell's page: the new video alerts kept on this phone, and the account's own notifications on the service.
    case notifications
    /// Explore and its search, opened from Home when the Explore tab is out of the bar.
    case explore

    /// The screen's name as Android names it, for the problem report: never its title or words.
    var screenName: String {
        switch self {
        case .watch: "Watch"
        case .shorts: "Shorts"
        case .channel, .channelTab: "Channel"
        case .shortsOf: "Shorts"
        case .sound: "Sound"
        case .savedSounds: "SavedSounds"
        case .playlist: "Playlist"
        case .topic: "TopicPage"
        case .shelf: "Shelf"
        case .saved: "Saved"
        case .myPlaylist: "MyPlaylist"
        case .playlists: "Playlists"
        case .account: "Account"
        case .signIn: "SignIn"
        case .settings: "Settings"
        case .settingsPage(let page): "Settings, \(page)"
        case .lookAndFeel: "LookAndFeel"
        case .music: "Music"
        case .musicAlbum: "MusicAlbum"
        case .musicArtist: "MusicArtist"
        case .musicPlaylist: "MusicPlaylist"
        case .musicMood: "MusicMood"
        case .musicMore: "MusicMore"
        case .offline, .explore: "Root"
        case .moments: "Moments"
        case .reminders: "Reminders"
        case .notifications: "Notifications"
        }
    }

    /// The screen for whatever `item` is: a video (short ones in the short-video player), a channel or a playlist.
    static func of(_ item: any Item) -> Route? {
        if let video = item as? ItemVideo {
            return video.isShort ? .shorts("\(video.id)") : .watch(VideoData(video))
        }
        if let channel = item as? ItemChannel {
            return .channel(id: channel.id, name: channel.name)
        }
        if let playlist = item as? ItemPlaylist {
            return .playlist(id: playlist.id, title: playlist.title)
        }
        return nil
    }
}

/// One shelf's items, carried to its "See all" page.
final class ShelfData: Hashable {
    let id = UUID()
    let reason: String?
    let title: String
    let items: [any Item]

    init(reason: String?, title: String, items: [any Item]) {
        self.reason = reason
        self.title = title
        self.items = items
    }

    static func == (left: ShelfData, right: ShelfData) -> Bool { left.id == right.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// The library's lists.
enum SavedKind: String, CaseIterable, Hashable {
    case history = "History"
    case liked = "Liked videos"
    case watchLater = "Watch later"
    case subscriptions = "Subscriptions"
    case playlists = "Saved playlists"
}

/// Where every tab's open and search actions lead: one lasting object, so the actions handed down stay
/// the same from one drawing of the app's frame to the next, and nothing that reads them, such as every
/// card in a feed, is drawn again for it.
final class TabRouter {
    var open: (Route, AppTab?) -> Void = { _, _ in }
    var search: (AppTab) -> Void = { _ in }
}

/// Opens a screen on top of the current tab.
struct OpenAction {
    private var go: ((Route) -> Void)?
    private var router: TabRouter?
    /// The tab it opens in; nil for whichever is showing.
    private var tab: AppTab?

    init(go: ((Route) -> Void)? = nil) {
        self.go = go
    }

    /// Opens through the app's lasting router, in `tab`, or the tab showing when nil.
    init(router: TabRouter, tab: AppTab?) {
        self.router = router
        self.tab = tab
    }

    func callAsFunction(_ route: Route) {
        if let router { router.open(route, tab) } else { go?(route) }
    }

    /// Whether it opens in the Shorts tab, whose own short videos go back rather than into the mini player.
    var opensInShortsTab: Bool { tab == .shorts }

    func callAsFunction(_ item: any Item) {
        if let route = Route.of(item) { self(route) }
    }
}

extension OpenAction: Equatable {
    /// The same through the same router to the same tab, said outright rather than left to SwiftUI's own
    /// guess, so every card reading it is never drawn again because the frame was. One with its own way to
    /// open is never the same as another, as its way can't be compared.
    static func == (a: OpenAction, b: OpenAction) -> Bool {
        a.go == nil && b.go == nil && a.router === b.router && a.tab == b.tab
    }
}

/// A search button was pressed somewhere: Explore's field takes the focus and the keyboard comes up.
/// A count, so each ask is seen once.
@MainActor
final class SearchAsk: ObservableObject {
    static let shared = SearchAsk()
    @Published private(set) var asked = 0
    var handled = 0
    /// The tab a search button switched to Explore from, for the way back out of searching.
    var cameFrom: AppTab?
    /// Switches the bar to a tab, set by the app's frame.
    var select: ((AppTab) -> Void)?

    func ask() { asked += 1 }

    /// Back to the tab the search was asked from, when one was.
    func returnBack() {
        guard let from = cameFrom else { return }
        cameFrom = nil
        select?(from)
    }
}

/// Goes to search: the Explore tab, or Explore opened as a screen when its tab is out of the bar.
struct SearchAction {
    private var go: (() -> Void)?
    private var router: TabRouter?
    private var tab: AppTab = .home

    init(go: (() -> Void)? = nil) {
        self.go = go
    }

    init(router: TabRouter, tab: AppTab) {
        self.router = router
        self.tab = tab
    }

    func callAsFunction() {
        if let router { router.search(tab) } else { go?() }
    }
}

extension SearchAction: Equatable {
    /// The same through the same router from the same tab, as `OpenAction` is.
    static func == (a: SearchAction, b: SearchAction) -> Bool {
        a.go == nil && b.go == nil && a.router === b.router && a.tab == b.tab
    }
}

private struct SearchKey: EnvironmentKey {
    static let defaultValue = SearchAction()
}

private struct OpenKey: EnvironmentKey {
    static let defaultValue = OpenAction()
}

private struct ShowingKey: EnvironmentKey {
    static let defaultValue = true
}

/// Whether a screen is in front now: its tab showing and the screen itself on show, not covered by
/// another pushed over it. Kept in a lasting object, so a start that waited on the network reads it
/// afresh once the wait is over, where a view's own values may be those of when it began. `visit` goes
/// up each time the screen goes out of sight, so a start begun before is known to be stale.
@MainActor
final class ScreenFront {
    private(set) var tabShowing = false
    private(set) var onScreen = false
    /// False while the app is in the background, as when the phone is locked; only screens that say so follow it.
    private(set) var inApp = true
    private(set) var visit = 0

    nonisolated init() {}

    var inFront: Bool { tabShowing && onScreen && inApp }

    func set(tabShowing now: Bool) {
        if tabShowing && !now { visit &+= 1 }
        tabShowing = now
    }

    func set(onScreen now: Bool) {
        if onScreen && !now { visit &+= 1 }
        onScreen = now
    }

    func set(inApp now: Bool) {
        if inApp && !now { visit &+= 1 }
        inApp = now
    }

    /// True when a start begun at `visit` may still take the player.
    func stillHere(since visit: Int) -> Bool { inFront && self.visit == visit }
}

/// The app's lasting models, for code that acts on them but draws nothing from them: reading them from
/// here doesn't draw a view again each time they change, as observing them does, many times a second
/// while a video plays.
struct AppModels: Equatable {
    var sheet: PlayerSheetModel?
    var playback: PlaybackModel?
    var page: PagePlayer?

    /// The same models are the same: made afresh each time the app's root is drawn, which is each time any of
    /// them changes, they must never count as changed, or every view reading them, every card in a feed among
    /// them, would be drawn again many times a second while a video plays.
    static func == (a: AppModels, b: AppModels) -> Bool {
        a.sheet === b.sheet && a.playback === b.playback && a.page === b.page
    }
}

private struct AppModelsKey: EnvironmentKey {
    static let defaultValue = AppModels()
}

extension EnvironmentValues {
    var search: SearchAction {
        get { self[SearchKey.self] }
        set { self[SearchKey.self] = newValue }
    }

    var open: OpenAction {
        get { self[OpenKey.self] }
        set { self[OpenKey.self] = newValue }
    }

    /// The app's models, without observing them.
    var models: AppModels {
        get { self[AppModelsKey.self] }
        set { self[AppModelsKey.self] = newValue }
    }

    /// False while the tab a screen is in is hidden behind another tab.
    var tabShowing: Bool {
        get { self[ShowingKey.self] }
        set { self[ShowingKey.self] = newValue }
    }
}

extension VideoData {
    /// A video from the engine, as the cards and rows show it.
    init(_ video: ItemVideo) {
        let id = "\(video.id)"
        // No views while Focus hides counts.
        let views = Focus.countsHidden ? nil : video.viewsText.map(viewsWords)
        let meta = [views, video.publishedText].compactMap { $0 }.filter { !$0.isEmpty }
        self.init(
            id: id,
            title: video.title,
            channel: video.channelName,
            meta: meta.joined(separator: " · "),
            picture: URL(string: video.thumbnails.first?.url ?? "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"),
            corner: video.isLive ? "LIVE" : video.upcomingSeconds != nil ? "UPCOMING" : video.lengthSeconds.map { durationText($0.int64Value) },
            badge: video.badges.first { ["4K", "8K", "HDR", "LIVE", "New"].contains($0) }
        )
        item = video
    }
}

/// Some lists give a bare count such as "22M": it reads as "22M views", as the others say.
func viewsWords(_ text: String) -> String {
    let trimmed = text.trimmingCharacters(in: .whitespaces)
    // Digits with dots or commas, then maybe K, M or B: read by hand, as this runs for every card made.
    var count = Substring(trimmed)
    if let last = count.last, last == "K" || last == "M" || last == "B" { count = count.dropLast() }
    while let last = count.last, last.isWhitespace { count = count.dropLast() }
    let bare = !count.isEmpty && count.unicodeScalars.allSatisfy { $0 == "." || $0 == "," || $0.properties.generalCategory == .decimalNumber }
    return bare ? "\(trimmed) views" : text
}

/// 465 as "7:45", 3723 as "1:02:03".
func durationText(_ seconds: Int64) -> String {
    let hours = seconds / 3600
    let minutes = (seconds % 3600) / 60
    let rest = seconds % 60
    let two = { (n: Int64) in n < 10 ? "0\(n)" : "\(n)" }
    return hours > 0 ? "\(hours):\(two(minutes)):\(two(rest))" : "\(minutes):\(two(rest))"
}
