import BlazixCore
import SwiftUI

/// The engine and the account, set up once for the whole app.
enum Services {
    static let accountStore = AccountStore()
    static let engine = Engine(account: accountStore)
    /// Where downloads and the pictures kept with them live, inside the app.
    static let downloadsFolder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("downloads", isDirectory: true)
    /// Downloads kept inside the app: the one downloader, for the screens and for Offline picks.
    static let downloads: Downloads = {
        let made = Services.engine.downloads(folder: downloadsFolder.path) {
            // AVPlayer plays H.264 video and AAC sound everywhere, so downloads are made of those.
            PlaybackWish(maxHeight: nil, videoCodecs: [VideoCodec.h264], audioCodecs: [AudioCodec.aac], allowHdr: false, preferDrc: false, audioTrackId: nil, originalAudio: true, decodeLimits: [:])
        }
        // Picked downloads wait for Wi-Fi when the person wants that.
        made.mayFetch = { item in KotlinBoolean(value: PickGate.shared.mayFetch(picked: item.picked)) }
        return made
    }()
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
struct HomeView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var downloads: DownloadsModel
    @ObservedObject private var network = NetworkState.shared
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let onSearch: () -> Void

    @State private var topic: Topic?
    @State private var shelves: Loadable<[HomeShelf]> = .loading
    @State private var attempt = 0
    @State private var loadedKey: String?
    @State private var middle: String?
    @State private var preview: String?
    @State private var subscriptions = false
    /// The group of followed channels picked over the subscriptions, kept while the app is open; nil is all of them.
    @State private var group: String?
    @State private var round = 0
    /// The person's own feed failed with nothing in it, as when Wi-Fi has just gone and the phone hasn't said so yet.
    @State private var ownFailed = false
    /// Back online, Home says so for a moment.
    @State private var backOnline = false
    @State private var wasOffline = !NetworkState.shared.online

    private var own: Bool { account.account != nil && topic == nil }

    /// Not signed in, Subscriptions is the newest from the channels followed on this phone.
    private var local: Bool { subscriptions && account.account == nil && topic == nil }

    private var key: String { "\(topic?.title ?? "all")|\(attempt)|\(account.account != nil)" }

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
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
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
                    IconButton(.search, label: "Search", action: onSearch)
                    Button { open(.account) } label: { Avatar(account: account.account, size: 32).frame(width: 44, height: 44) }
                        .accessibilityLabel("Account")
                }
                .padding(.top, 12)
                .riseIn(0)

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
                    let saved = downloads.items.filter { $0.isDone }.compactMap { $0.toItem() }
                    HStack(spacing: 12) {
                        LineIcon(.offline, size: 22).foregroundStyle(colors.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(network.online ? "Can't reach YouTube right now" : "You're offline").font(TextStyle.title).foregroundStyle(colors.text)
                            Text(saved.isEmpty
                                ? "Nothing is downloaded yet. Turn on Offline picks, or download videos, to have something ready next time."
                                : "\(videosText(saved.count)) ready on this device")
                                .font(TextStyle.caption)
                                .foregroundStyle(colors.muted)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if network.online {
                            Button { reload() } label: {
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
                } else {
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
                        ForEach(allTopics, id: \.self) { each in
                            Chip(label: each.title, selected: topic == each) {
                                topic = each
                                subscriptions = false
                            }
                        }
                    }
                }
                .riseIn(1)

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
                    case .ready(let list): ShelvesView(shelves: list.map { prefs.current.shortsInFeeds ? $0 : $0.withoutShorts() }.filter { !$0.items.isEmpty })
                    }
                }
                }
            }
            .scrollTargetLayout()
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .scrollPosition(id: $middle, anchor: .center)
        .environment(\.preview, preview)
        // A video with chapters shows them under its card, as the service's app does in its feed.
        .environment(\.chapterPeek, true)
        .refreshable {
            if own || local {
                reload()
            } else {
                loadedKey = nil
                await load()
            }
        }
        .background(colors.ground)
        .task(id: key) { await load() }
        // Looked at again when the player closes or the preview settings change, not only on a scroll.
        .task(id: "\(middle ?? "")|\(sheet.video == nil)|\(prefs.current.previews)|\(prefs.current.previewsOnMobile)") { await choosePreview() }
        .onChange(of: preview) { _, id in showPreview(id) }
        // Back online, Home loads afresh and says so for a moment.
        .onChange(of: network.online) { _, online in
            guard online else {
                wasOffline = true
                return
            }
            guard wasOffline else { return }
            wasOffline = false
            reload()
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
            if !Task.isCancelled { reload() }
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
        if case .ready(let list) = shelves, sheet.video == nil {
            for video in list.flatMap({ $0.items }).compactMap({ $0 as? ItemVideo }).filter({ !$0.isShort }).prefix(2) {
                playback.prefetch("\(video.id)")
                Task { _ = try? await Services.engine.videoPage(id: "\(video.id)") }
            }
        }
    }

    /// When the feed stops scrolling, the large card nearest the middle plays silently in its picture.
    private func choosePreview() async {
        preview = nil
        try? await Task.sleep(for: .milliseconds(900))
        guard !Task.isCancelled else { return }
        let allowed = prefs.current.previews && (prefs.current.previewsOnMobile || !playback.meteredNetwork) && sheet.video == nil
        guard allowed, let middle, middle.hasPrefix("v:") else { return }
        preview = middle.dropFirst(2).split(separator: "#").first.map(String.init)
    }

    private func showPreview(_ id: String?) {
        if let id {
            playback.load(id)
            playback.setMuted(true)
        } else if sheet.video == nil && playback.muted && playback.id != nil {
            // A preview that ended without being opened lets go of the player.
            playback.stop()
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

extension HomeShelf {
    /// The shelf without short videos, for people who keep them in the Shorts tab only.
    func withoutShorts() -> HomeShelf {
        HomeShelf(reason: reason, title: title, items: items.filter { !(($0 as? ItemVideo)?.isShort ?? false) })
    }
}

/// The signed-in person's own feed, page after page, with its rows straight in
/// the surrounding feed so previews know which card is in the middle.
private struct OwnFeed: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.appearance) private var appearance
    @Environment(\.colors) private var colors
    @StateObject private var model: PagedModel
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
        let items = (prefs.current.shortsInFeeds ? model.items : model.items.filter { !(($0 as? ItemVideo)?.isShort ?? false) })
            .filter { !library.hides($0, rules: prefs.current.feedRules(), hideWatched: prefs.current.hideWatched) }
        ForEach(feedRows(items, layout: appearance.cards)) { row in FeedRowView(row: row).id(row.id) }
        Group {
            if model.failed {
                ProblemView { Task { await model.retry() } }
            } else if model.loading && model.items.isEmpty {
                FeedSkeleton()
            } else if model.hasMore || model.loading {
                Shimmer().frame(height: 6).clipShape(Capsule())
            }
        }
        .task { await model.start() }
        .onChange(of: model.failed && model.items.isEmpty, initial: true) { _, failed in onFailed(failed) }
        .task(id: model.items.count) {
            if model.items.count > 0 && model.items.count <= 40 && sheet.video == nil {
                for video in model.items.compactMap({ $0 as? ItemVideo }).filter({ !$0.isShort }).prefix(2) {
                    playback.prefetch("\(video.id)")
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
