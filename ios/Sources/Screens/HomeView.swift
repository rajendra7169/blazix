import BlazixCore
import SwiftUI

/// The engine and the account, set up once for the whole app.
enum Services {
    static let accountStore = AccountStore()
    static let engine = Engine(account: accountStore)
    /// Watching together: the one room this phone can be in.
    static let together = WatchTogether()
    /// Where downloads and the pictures kept with them live, inside the app.
    static let downloadsFolder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("downloads", isDirectory: true)
    /// Downloads kept inside the app: the one downloader, for the screens and for Offline picks.
    static let downloads: Downloads = {
        let made = Services.engine.downloads(folder: downloadsFolder.path) { downloadWish }
        // Picked downloads wait for Wi-Fi when the person wants that.
        made.mayFetch = { item in KotlinBoolean(value: PickGate.shared.mayFetch(picked: item.picked)) }
        // The files come through a background session, so they keep coming when the app is left.
        made.fetcher = BackgroundFetcher.shared
        return made
    }()
    /// What downloads are made of: AVPlayer plays H.264 video and AAC sound everywhere. Taller pictures come
    /// from the stream of one address, kept whole as a package.
    static var downloadWish: PlaybackWish {
        PlaybackWish(maxHeight: nil, videoCodecs: [VideoCodec.h264], audioCodecs: [AudioCodec.aac], allowHdr: false, preferDrc: false, audioTrackId: nil, originalAudio: true, decodeLimits: [:], hdrCodecs: [])
    }
    /// What videos fetched over mobile data this month, such as "2026-10", for the data budget.
    static let dataUsage = DataUsageStore {
        let now = Calendar.current.dateComponents([.year, .month], from: Date())
        return String(format: "%04d-%02d", now.year ?? 0, now.month ?? 0)
    }
}

/// The topic pages, in the order the chips and tiles show them.
let allTopics: [Topic] = [Topic.music, Topic.news, Topic.sports, Topic.live, Topic.learning, Topic.gaming, Topic.fashion, Topic.vr]

/// Home: what to pick up again, then shelves made from what the person watched
/// and follows, and today's topic pages. The chips switch to one topic.
/// Home's tab tapped again while Home shows itself: a count that goes up each time, for Home to go to its top
/// and load afresh, as the service's app does.
@MainActor
final class HomeRefreshes: ObservableObject {
    static let shared = HomeRefreshes()
    @Published private(set) var count = 0

    func ask() { count += 1 }
}

struct HomeView: View {
    @EnvironmentObject private var library: LibraryModel
    @ObservedObject private var refreshes = HomeRefreshes.shared
    /// Loading afresh after Home's tab was tapped again, with the spinner pulling down shows.
    @State private var refreshing = false
    @ObservedObject private var network = NetworkState.shared
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.search) private var search
    @Environment(\.tabShowing) private var showing
    @Environment(\.scenePhase) private var phase
    /// Whether Home is in front now, read again when the feed has stood still, before a preview takes the player.
    @State private var front = ScreenFront()
    /// The player and its sheet, without observing them: Home was drawn again many times a second while
    /// a video played, and on every drag of the small player. What Home needs of them is followed below.
    @Environment(\.models) private var models

    @State private var topic: Topic?
    @State private var shelves: Loadable<[HomeShelf]> = .loading
    @State private var attempt = 0
    @State private var loadedKey: String?
    /// Which card is in the middle as the feed scrolls, kept out of what Home draws.
    @State private var middle = MiddleCard()
    @State private var preview: String?
    /// True while nothing is open in the player, followed by a small part that observes it.
    @State private var playerIdle = true
    /// How far the floating header has slid away, followed by the header alone, and how tall it is.
    @State private var slide = HeaderSlide()
    @State private var headerHeight: CGFloat = 0
    /// The chips fold away under the header a second after the app opens, as in the service's app; any
    /// scroll back up brings them back.
    @State private var chipsShown = !HomeChips.folded
    /// The chips' own height, so they fold by closing like a drawer instead of being taken out and put
    /// back, which made them flash in from nothing each time.
    @State private var chipsHeight: CGFloat = 58
    /// Room kept over the feed for the header. It follows the header's height only at the top of the
    /// feed, so the chips folding or coming back while the feed is scrolled never move the feed under
    /// the finger.
    @State private var feedTop: CGFloat = 0
    @State private var subscriptions = false
    /// The group of followed channels picked over the subscriptions, kept while the app is open; nil is all of them.
    @State private var group: String?
    @State private var round = 0
    /// The person's own feed failed with nothing in it, as when Wi-Fi has just gone and the phone hasn't said so yet.
    @State private var ownFailed = false
    /// Back online, Home says so for a moment.
    @State private var backOnline = false
    /// Bumped when Home reloads by itself (back online, or an unreachable feed tried again): the list goes to its top.
    @State private var topRequest = 0
    @State private var wasOffline = !NetworkState.shared.online

    private var own: Bool { account.account != nil && topic == nil }

    /// Not signed in, Subscriptions is the newest from the channels followed on this phone.
    private var local: Bool { subscriptions && account.account == nil && topic == nil }

    // Switching to another account starts Home over with that account's feed.
    private var key: String { "\(topic?.title ?? "all")|\(attempt)|\(account.account?.id ?? "")" }

    /// Home couldn't be reached: its feed or its shelves failed.
    private var unreachable: Bool {
        if own { return ownFailed }
        if local { return false }
        if case .failed = shelves { return true }
        return false
    }

    /// Loads Home afresh, from the library as it is now.
    private func reload() {
        if own || local {
            ownFailed = false
            round += 1
        } else {
            attempt += 1
        }
    }

    var body: some View {
        // The header and the chips float over the feed, as in the service's app: scrolling down slides them
        // away with the feed, any scroll up brings them straight back, and at the very top they always show.
        // Clipped, so the header sliding away goes under the status bar instead of over it.
        ZStack(alignment: .top) {
        ScrollViewReader { scroller in
        ScrollView {
            VStack(spacing: 0) {
            // The very top, for a refresh and Home's tab tapped again to go back to: above the room kept for the
            // header, or going back to it put the room, and the top of the first card with it, behind the header.
            Color.clear.frame(height: 0).id(Self.top)
            LazyVStack(alignment: .leading, spacing: 18) {
                if refreshing {
                    LogoLoader(size: 28)
                        .frame(maxWidth: .infinity)
                        .transition(.opacity)
                }
                if backOnline && network.online {
                    HStack(spacing: 8) {
                        LineIcon(.wifi, size: 18).foregroundStyle(colors.accent)
                        Text("Back online").font(TextStyle.label).foregroundStyle(colors.accent)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(colors.accent.opacity(0.14), in: Capsule())
                    .transition(.opacity)
                }
                // With no connection, or when Home can't be reached, Home says so and shows what is on the
                // phone, the way it shows a feed.
                if !network.online || unreachable {
                    OfflineHome(online: network.online) { reload() }
                } else {
                if topic == nil && !subscriptions && prefs.current.homeContinueWatching && !library.state.unfinished.isEmpty {
                    ContinueRail(videos: Array(library.state.unfinished.prefix(12))).riseIn(2)
                }

                if local {
                    let chosen = library.state.groups.first { $0.id == group }
                    if !library.state.groups.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                Chip(label: "All", selected: chosen == nil) { group = nil }
                                ForEach(library.state.groups, id: \.id) { each in
                                    Chip(label: each.name, selected: each.id == chosen?.id) { group = each.id }
                                }
                            }
                        }
                    }
                    FollowedFeed(only: chosen?.channelIds).id(round)
                } else if own {
                    // Signed in, Home is the person's own endless feed, as in the service's app, or their subscriptions,
                    // with the whole screen and no heading over it.
                    OwnFeed(subscriptions: subscriptions) { failed in ownFailed = failed }.id("\(subscriptions)|\(round)")
                } else {
                    switch shelves {
                    case .loading: FeedSkeleton()
                    case .failed: ProblemView { attempt += 1 }
                    case .ready(let list): ShelvesView(shelves: list)
                    }
                }
                }
            }
            .scrollTargetLayout()
            .padding(.horizontal, 20)
            .padding(.top, feedTop + 26)
            .padding(.bottom, 32)
            }
            // How far the feed has scrolled, read as it moves, for the header to follow.
            .background(GeometryReader { box in
                Color.clear.onChange(of: box.frame(in: CoordinateSpace.named(Self.feedSpace)).minY) { _, top in slide.scrolled(to: -top) }
            })
        }
        // SwiftUI says which card is in the middle; Home is drawn again only when the preview changes. The
        // binding only listens: given the card back, SwiftUI would hold it in the middle, so a chapter strip
        // opening under a card, or anything else growing, slid the whole feed up after a scroll had stopped.
        .scrollPosition(id: Binding(get: { nil }, set: { middle.moved(to: $0) }), anchor: .center)
        .environment(\.preview, preview)
        .background(PlayerIdleWatch { playerIdle = $0 })
        // A video with chapters shows them under its card, as the service's app does in its feed.
        .environment(\.chapterPeek, true)
        // A Home built afresh opens at its top, as on Android, whatever the new feed moved.
        .refreshable {
            await refresh()
            scroller.scrollTo(Self.top, anchor: .top)
        }
        // Home that reloads by itself opens at its top, as on Android: the offline page gives way to the feed, which
        // would otherwise open partway down, its first pictures under the header.
        .onChange(of: topRequest) { _, _ in
            Task { @MainActor in
                // The new feed lays out first, then the list goes to its top.
                try? await Task.sleep(for: .milliseconds(150))
                scroller.scrollTo(Self.top, anchor: .top)
            }
        }
        // Home's tab tapped again on Home: to the top, and built afresh, with a spinner as pulling down shows.
        .onChange(of: refreshes.count) { _, _ in
            withAnimation(.easeOut(duration: 0.3)) { scroller.scrollTo(Self.top, anchor: .top) }
            Task { @MainActor in
                withAnimation(.easeOut(duration: 0.2)) { refreshing = true }
                await refresh()
                // A feed of the person's own builds itself afresh; the spinner shows long enough to be seen.
                if own || local { try? await Task.sleep(for: .milliseconds(Self.refreshSpinMs)) }
                withAnimation(.easeOut(duration: 0.2)) { refreshing = false }
                scroller.scrollTo(Self.top, anchor: .top)
            }
        }
        }
        headerBlock.modifier(SlidingHeader(slide: slide))
        }
        // Named here, not on the list, so the feed's top reads 0 at rest whatever room the list keeps for the status bar.
        .coordinateSpace(name: Self.feedSpace)
        .clipped()
        .background(colors.ground)
        .task(id: key) { await load() }
        // Looked at again when the player closes or the preview settings change, not only on a scroll.
        .onChange(of: "\(playerIdle)|\(prefs.current.previews)|\(prefs.current.previewsOnMobile)") { _, _ in middle.restart() }
        .task {
            guard !HomeChips.folded else { return }
            try? await Task.sleep(for: .milliseconds(HomeChips.foldMs))
            guard !Task.isCancelled else { return }
            HomeChips.folded = true
            withAnimation(.easeOut(duration: 0.25)) { chipsShown = false }
        }
        .onAppear {
            front.set(onScreen: true)
            slide.onUp = { if !chipsShown { withAnimation(.easeOut(duration: 0.25)) { chipsShown = true } } }
            slide.onTop = { settleFeedTop() }
            middle.settled = { id in choosePreview(id) }
        }
        // Out of sight, under another tab or a screen opened over it, Home previews nothing.
        .onDisappear {
            front.set(onScreen: false)
            middle.restart()
        }
        .onChange(of: showing, initial: true) { _, now in
            front.set(tabShowing: now)
            if !now { middle.restart() }
        }
        .onChange(of: preview) { _, id in showPreview(id) }
        // The app left for the background, as when the phone locks: the preview stops, rather than fetching the
        // video on, silent and unseen, until it ends. Back in front, the card in the middle previews again.
        .onChange(of: phase) { _, now in
            if now == .background {
                let shown = preview
                front.set(inApp: false)
                middle.restart()
                if let shown, let playback = models.playback, playback.id == shown, models.sheet?.video == nil { playback.stop() }
            } else if now == .active && !front.inApp {
                front.set(inApp: true)
                middle.restart()
            }
        }
        // Back online, Home loads afresh and says so for a moment.
        .onChange(of: network.online) { _, online in
            guard online else {
                wasOffline = true
                return
            }
            guard wasOffline else { return }
            wasOffline = false
            reload()
            topRequest += 1
            withAnimation { backOnline = true }
        }
        .task(id: backOnline) {
            guard backOnline else { return }
            try? await Task.sleep(for: .seconds(Self.backOnlineSeconds))
            if !Task.isCancelled { withAnimation { backOnline = false } }
        }
        // A feed that failed while the phone says it is online is tried again a little later.
        .task(id: "\(unreachable)|\(network.online)") {
            guard unreachable, network.online else { return }
            try? await Task.sleep(for: .seconds(Self.retryUnreachableSeconds))
            if !Task.isCancelled {
                reload()
                topRequest += 1
            }
        }
    }

    /// The header row and, while Home can be reached, the chips: the block that floats over the feed.
    private var headerBlock: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                HStack(spacing: 10) {
                    Wordmark()
                    // While incognito, Home says so, so it is never left on by mistake.
                    if prefs.current.incognito {
                        Text("Incognito")
                            .font(TextStyle.label)
                            .foregroundStyle(colors.accent)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(colors.accent.opacity(0.14), in: Capsule())
                    }
                }
                Spacer()
                IconButton(.search, label: "Search") { search() }
                BellButton { open(.notifications) }
                Button { open(.account) } label: { Avatar(account: account.account, size: 32).frame(width: 44, height: 44) }
                    .accessibilityLabel("Account")
            }
            .padding(.top, 12)
            .riseIn(0)
            if network.online && !unreachable {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        Chip(label: "All", selected: topic == nil && !subscriptions) {
                            if topic == nil && !subscriptions {
                                if own { round += 1 } else { attempt += 1 }
                            }
                            topic = nil
                            subscriptions = false
                        }
                        if account.account != nil || !library.state.subscriptions.isEmpty {
                            Chip(label: "Subscriptions", selected: subscriptions && topic == nil) {
                                topic = nil
                                subscriptions = true
                            }
                        }
                        // Music opens the music side, the same page as Explore's Music, rather than a feed of music videos.
                        ForEach(allTopics, id: \.self) { each in
                            Chip(label: each.title, selected: topic == each) {
                                if each == Topic.music {
                                    open(.music)
                                } else {
                                    topic = each
                                    subscriptions = false
                                }
                            }
                        }
                    }
                }
                .padding(.top, 12)
                .padding(.bottom, 10)
                .fixedSize(horizontal: false, vertical: true)
                .background(GeometryReader { box in
                    Color.clear
                        .onAppear { chipsHeight = box.size.height }
                        .onChange(of: box.size.height) { _, now in chipsHeight = now }
                })
                .riseIn(1)
                // Folding, the row closes upward under the header with a fade, and opens the same way.
                .frame(height: chipsShown ? chipsHeight : 0, alignment: .top)
                .clipped()
                .opacity(chipsShown ? 1 : 0)
                .allowsHitTesting(chipsShown)
            }
        }
        .clipped()
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.ground)
        .background(GeometryReader { box in
            Color.clear
                .onAppear { measured(box.size.height) }
                .onChange(of: box.size.height) { _, now in measured(now) }
        })
    }

    private func measured(_ height: CGFloat) {
        slide.height = height
        headerHeight = height
        if slide.atTop { settleFeedTop() }
    }

    /// At the top of the feed, the feed makes room for the header as it is now: gliding, when the chips
    /// fold or come back there, and at once the first time.
    private func settleFeedTop() {
        guard feedTop != headerHeight else { return }
        if feedTop == 0 {
            feedTop = headerHeight
        } else {
            withAnimation(.easeOut(duration: 0.25)) { feedTop = headerHeight }
        }
    }

    /// Home's frame, named, for how far the feed has scrolled within it.
    private static let feedSpace = "home-feed"
    private static let top = "home-top"
    private static let refreshSpinMs = 900

    /// Loads Home afresh, as pulling it down does.
    private func refresh() async {
        if own || local {
            reload()
        } else {
            loadedKey = nil
            await load()
        }
    }

    /// How long Home says it is back online, and how long it waits to try a feed again that failed while online.
    private static let backOnlineSeconds: Double = 2.5
    private static let retryUnreachableSeconds: Double = 6

    /// Built once per choice from the library as it is now, so liking a video doesn't reshuffle the page.
    private func load() async {
        guard loadedKey != key else { return }
        let asked = key
        shelves = .loading
        let started = Date()
        defer { if case .failed = shelves { noteEmpty("shelves", since: started) } }
        if let chosen = topic {
            let found = (try? await Services.engine.topics.get(topic: chosen)) ?? nil
            shelves = found.map { list in .ready(list.map { HomeShelf(reason: chosen.title, title: $0.title, items: $0.items) }) } ?? .failed
        } else {
            let found = (try? await Services.engine.home.build(library: library.state)) ?? []
            shelves = found.isEmpty ? .failed : .ready(found)
        }
        if case .ready = shelves { loadedKey = asked }
        // The shelves' pictures are fetched ahead, so they are there by the time their cards are reached.
        if case .ready(let list) = shelves { PicturesAhead.fetch(list.flatMap { $0.items }) }
        // The first videos are looked up ahead, so tapping one starts at once; not while one
        // is already playing, as when the app was opened from a link.
        if case .ready(let list) = shelves, models.sheet?.video == nil {
            for video in list.flatMap({ $0.items }).compactMap({ $0 as? ItemVideo }).filter({ !$0.isShort }).prefix(2) {
                models.playback?.prefetch("\(video.id)")
                Task { _ = try? await Services.engine.videoPage(id: "\(video.id)") }
            }
        }
    }

    /// When the feed stops scrolling, the large card nearest the middle plays silently in its picture;
    /// while it scrolls, `middle` is nil and nothing previews.
    private func choosePreview(_ middle: String?) {
        let metered = models.playback?.meteredNetwork ?? true
        let allowed = front.inFront && prefs.current.previews && (prefs.current.previewsOnMobile || !metered) && models.sheet?.video == nil
        var chosen: String?
        if allowed, let middle, middle.hasPrefix("v:") {
            chosen = middle.dropFirst(2).split(separator: "#").first.map(String.init)
        }
        if chosen != preview { preview = chosen }
    }

    private func showPreview(_ id: String?) {
        guard let playback = models.playback else { return }
        if let id {
            // Looked at again here: a preview never takes the player from a video opened meanwhile, or off Home.
            guard front.inFront, models.sheet?.video == nil else { return }
            // Silent, and never shown on the lock screen as playing.
            playback.preview(id)
        } else if models.sheet?.video == nil && playback.muted && playback.id != nil {
            // A preview that ended without being opened lets go of the player.
            playback.stop()
        }
    }
}

/// How far Home's floating header has slid away: down the feed it slides off by as much as the feed
/// moved, up to its own height; any move back up brings it back by as much, so a small swipe up shows it
/// at once; at the very top it always shows, and pulled down past the top it follows the feed down,
/// so the refresh's spinner shows above it. Once the feed stands still, a header left part way glides
/// the rest of the way in or out, never stopping half shown. Only the header observes it, so Home isn't
/// drawn again as it scrolls.
@MainActor
final class HeaderSlide: ObservableObject {
    @Published private(set) var shift: CGFloat = 0
    var height: CGFloat = 0
    /// Told when the feed has moved a little way toward its top, not on every small shake of the finger.
    var onUp: (() -> Void)?
    /// Told when the feed comes back to its very top.
    var onTop: (() -> Void)?
    /// The feed is at its very top, or pulled past it.
    private(set) var atTop = true
    private var last: CGFloat?
    /// How far the feed has moved toward its top since it last moved the other way.
    private var upward: CGFloat = 0
    private var settling: Task<Void, Never>?

    nonisolated init() {}

    /// The feed has scrolled to `offset` points from its top.
    func scrolled(to offset: CGFloat) {
        defer { last = offset }
        let wasAtTop = atTop
        atTop = offset <= 1
        if atTop && !wasAtTop { onTop?() }
        if let last {
            let moved = offset - last
            upward = moved < 0 ? upward - moved : 0
            if upward >= Self.revealDistance { onUp?() }
        }
        if offset <= 0 {
            settling?.cancel()
            if shift != -offset { shift = -offset }
            return
        }
        guard let last else { return }
        let next = min(max(min(shift, 0) - (offset - last), -height), 0)
        if next != shift { shift = next }
        settleLater(at: offset)
    }

    /// Once the feed has stood still a moment, a header part way out glides all the way: back in when
    /// mostly showing or near the top, away otherwise.
    private func settleLater(at offset: CGFloat) {
        settling?.cancel()
        settling = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(Self.settleMs))
            guard let self, !Task.isCancelled, self.shift < 0, self.shift > -self.height else { return }
            let target: CGFloat = offset < self.height || self.shift > -self.height / 2 ? 0 : -self.height
            withAnimation(.easeOut(duration: 0.22)) { self.shift = target }
        }
    }

    /// How far the feed moves toward its top before the folded chips come back.
    private static let revealDistance: CGFloat = 24
    /// How long the feed stands still before a header part way out settles.
    private static let settleMs = 140
}

/// The chips have folded away once since the app opened: Home shown again later keeps them folded until
/// a scroll up brings them back.
@MainActor
enum HomeChips {
    static var folded = false
    /// How long after the app opens the chips fold away.
    static let foldMs = 1_000
}

/// Home's header, moved by how far it has slid away. A modifier, so as the feed scrolls only the move is made
/// again: the header inside it, its buttons and chips, isn't built afresh on every frame of a scroll.
private struct SlidingHeader: ViewModifier {
    @ObservedObject var slide: HeaderSlide

    func body(content: Content) -> some View {
        content.offset(y: slide.shift)
    }
}

/// Which card is in the middle of Home as it scrolls, kept outside what Home draws, so a scroll doesn't
/// draw the whole of Home again each time another card passes the middle. Once the feed has stood
/// still for a moment, Home is told, to preview the card there.
@MainActor
final class MiddleCard {
    private(set) var id: String?
    /// Told nil as the feed moves, then the card in the middle once it has stood still.
    var settled: ((String?) -> Void)?
    private var waiting: Task<Void, Never>?

    nonisolated init() {}

    func moved(to id: String?) {
        guard id != self.id else { return }
        self.id = id
        restart()
    }

    /// Stops any preview and looks again once the feed has stood still.
    func restart() {
        waiting?.cancel()
        settled?(nil)
        waiting = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(Self.stillMs))
            guard !Task.isCancelled, let self else { return }
            self.settled?(self.id)
        }
    }

    private static let stillMs = 900
}

/// Follows whether anything is open in the player, observing it on its own, so what uses it isn't
/// drawn again for every other change to the player.
struct PlayerIdleWatch: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    let changed: (Bool) -> Void

    var body: some View {
        Color.clear
            .frame(width: 0, height: 0)
            .onChange(of: sheet.video == nil, initial: true) { _, idle in changed(idle) }
    }
}

/// What Home shows with no connection, or when it can't be reached: it says so, and shows what is on the
/// phone, the way it shows a feed. It follows the downloads on its own, so Home isn't drawn again as they come.
private struct OfflineHome: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @Environment(\.colors) private var colors
    let online: Bool
    let onRetry: () -> Void

    var body: some View {
        let saved = downloads.items.filter { $0.isDone }.compactMap { $0.toItem() }
        HStack(spacing: 12) {
            LineIcon(.offline, size: 22).foregroundStyle(colors.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(online ? "Can't reach YouTube right now" : "You're offline").font(TextStyle.title).foregroundStyle(colors.text)
                Text(saved.isEmpty
                    ? "Nothing is downloaded yet. Turn on Offline picks, or download videos, to have something ready next time."
                    : "\(videosText(saved.count)) ready on this device")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if online {
                Button(action: onRetry) {
                    Text("Try again")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.accent)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(14)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        if !saved.isEmpty {
            ShelfHeader(reason: "On this device", title: "Ready to watch").padding(.top, 4)
            DeviceFeed(items: saved)
        }
    }
}

private struct PreviewKey: EnvironmentKey {
    static let defaultValue: String? = nil
}

extension EnvironmentValues {
    /// The video previewing in a feed right now, by id, for its card to show it playing.
    var preview: String? {
        get { self[PreviewKey.self] }
        set { self[PreviewKey.self] = newValue }
    }
}

/// The signed-in person's own feed, page after page, with its rows straight in
/// the surrounding feed so previews know which card is in the middle.
private struct OwnFeed: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.models) private var models
    @Environment(\.appearance) private var appearance
    @Environment(\.colors) private var colors
    @StateObject private var model: PagedModel
    @State private var memo = FeedRowsMemo()
    /// Told whether the feed failed with nothing in it, so Home can say it can't be reached.
    let onFailed: (Bool) -> Void

    init(subscriptions: Bool, onFailed: @escaping (Bool) -> Void) {
        self.onFailed = onFailed
        _model = StateObject(wrappedValue: PagedModel(
            name: "feed",
            first: { (try? await (subscriptions ? Services.engine.home.subscriptions() : Services.engine.home.recommended())) ?? nil },
            more: { next in (try? await Services.engine.home.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        ForEach(memo.rows(model.items, layout: appearance.cards, library: library, prefs: prefs.current, withShorts: prefs.current.shortsInFeeds)) { row in
            FeedRowView(row: row).id(row.id)
        }
        Group {
            if model.failed {
                ProblemView { Task { await model.retry() } }
            } else if model.loading && model.items.isEmpty {
                FeedSkeleton()
            } else if model.hasMore || model.loading {
                MoreLoader()
            }
        }
        .task { await model.start() }
        .onChange(of: model.failed && model.items.isEmpty, initial: true) { _, failed in onFailed(failed) }
        .task(id: model.items.count) {
            if model.items.count > 0 && model.items.count <= 40 && models.sheet?.video == nil {
                for video in model.items.compactMap({ $0 as? ItemVideo }).filter({ !$0.isShort }).prefix(2) {
                    models.playback?.prefetch("\(video.id)")
                    Task { _ = try? await Services.engine.videoPage(id: "\(video.id)") }
                }
            }
            if model.hasMore && !model.failed { await model.loadMore() }
        }
    }
}

/// The newest videos of the channels followed on this phone, newest first, with no account.
private struct FollowedFeed: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    /// The channels of the group picked over the feed; nil for every channel followed.
    var only: [String]? = nil
    @State private var videos: Loadable<[ItemVideo]> = .loading
    @State private var attempt = 0

    var body: some View {
        // The rows go straight into Home's list, each with its id, so a large card in the middle previews.
        if case .ready(let list) = videos {
            DeviceFeed(items: prefs.current.shortsInFeeds ? list : list.filter { !$0.isShort })
        }
        VStack(alignment: .leading, spacing: 0) {
            switch videos {
            case .loading: FeedSkeleton()
            case .failed:
                if let only, !library.state.subscriptions.contains(where: { only.contains($0.id) }) {
                    // A group picked with no channels in it yet says how to fill it.
                    EmptyStateView(glyph: .rows, title: "No channels in this group yet", help: "Add some from Groups on your Subscriptions list in the Library.")
                } else if library.state.subscriptions.isEmpty {
                    EmptyStateView(glyph: .bell, title: "No channels followed yet", help: "Tap Subscribe on a channel and its new videos come here.")
                } else {
                    ProblemView { attempt += 1 }
                }
            case .ready:
                // Something to hang the loading on, so a change of group loads again.
                Color.clear.frame(height: 1)
            }
        }
        .task(id: "\(attempt)|\(only?.joined(separator: ",") ?? "all")") {
            videos = .loading
            let all = library.state.subscriptions
            let channels = only.map { ids in all.filter { ids.contains($0.id) } } ?? all
            let started = Date()
            let found = (try? await Services.engine.subscriptionFeed.latest(channels: channels, shorts: true)) ?? []
            videos = found.isEmpty ? .failed : .ready(found)
            if found.isEmpty { noteEmpty("followed", since: started) }
            PicturesAhead.fetch(found)
        }
    }
}
