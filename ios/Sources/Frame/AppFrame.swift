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

    /// The tab's name as the shared look keeps it among the tabs taken out of the bar, such as "Shorts".
    var name: String {
        switch self {
        case .home: "Home"
        case .shorts: "Shorts"
        case .explore: "Explore"
        case .offline: "Offline"
        case .library: "Library"
        }
    }

    /// The tabs that can never be taken out of the bar.
    static let alwaysShown: Set<AppTab> = [.home, .library]

    /// The tabs in the bar, in the order chosen in Look & feel, less any taken out there.
    static func shown(hiding hidden: [String], order: [String] = []) -> [AppTab] {
        ordered(order).filter { alwaysShown.contains($0) || !hidden.contains($0.name) }
    }

    /// Every tab in the order chosen; those the order doesn't name keep their usual places after it.
    static func ordered(_ order: [String]) -> [AppTab] {
        var named: [AppTab] = []
        for name in order {
            if let tab = allCases.first(where: { $0.name == name }), !named.contains(tab) { named.append(tab) }
        }
        return named + allCases.filter { !named.contains($0) }
    }

    /// The same line icons as on Android.
    var glyph: Glyph {
        switch self {
        case .home: .home
        case .shorts: .shorts
        case .explore: .explore
        case .offline: .offline
        case .library: .library
        }
    }
}

/// The whole app inside its frame: each tab keeps its own stack of screens,
/// and switching tabs fades the old one out while the new one rises in.
struct AppFrame: View {
    /// The player, without observing it: it changes many times a second while a video plays, and the
    /// whole app drawn again each time made every list stutter. What shows it observes it itself.
    @Environment(\.models) private var models
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var prefs: PreferencesModel
    /// What watching was paused to ask, if anything: a break, today's short videos, or bedtime.
    @State private var asking: WatchPause?
    /// The day the daily limit on short videos was asked about, and the night bedtime was, so each asks once.
    @State private var shortsAskedOn: Int64 = -1
    @State private var bedtimeAskedOn: Int64 = -1
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Environment(\.scenePhase) private var phase
    @State private var tab: AppTab = .home
    @ObservedObject private var shortcuts = AppShortcuts.shared
    @ObservedObject private var lock = AppLock.shared
    /// The app has opened once, on the tab chosen to open on.
    private static var started = false
    @State private var stacks: [AppTab: [Route]] = [:]
    @State private var barHeight: CGFloat = 68
    @StateObject private var turner = ScreenTurner()
    @ObservedObject private var alerts = NewVideoAlerts.shared
    @ObservedObject private var cast = CastModel.shared
    @ObservedObject private var shortsAhead = ShortsAhead.shared
    @ObservedObject private var network = NetworkState.shared
    @ObservedObject private var keyboard = KeyboardWatch.shared
    @State private var router = TabRouter()

    /// While the floating mini player rests at the foot, the room the pages of `tab` leave for it after their end, so the
    /// last of a list can be scrolled out from under it. None in Shorts, whose pages fill the screen and which puts it away.
    private func floatRoom(on tab: AppTab) -> CGFloat {
        guard tab != .shorts, sheet.video != nil, prefs.current.miniPlayer == MiniPlayer.floating, !sheet.floatAtTop else { return 0 }
        return floatingRoom(windowWidth())
    }

    /// One tab with the screens opened over it, shown only while it is the one picked.
    @ViewBuilder private func tabStack(_ each: AppTab) -> some View {
        let showing = each == tab
        NavigationStack(path: path(each)) {
            TabRoot(tab: each)
                .toolbar(.hidden, for: .navigationBar)
                // Every screen opened on top draws its own header, as on Android, in place of the system's bar.
                .navigationDestination(for: Route.self) { RouteView(route: $0).toolbar(.hidden, for: .navigationBar) }
        }
        .environment(\.open, OpenAction(router: router, tab: each))
        .environment(\.search, SearchAction(router: router, tab: each))
        .environment(\.tabShowing, showing)
        // Clear and untouchable, the room only moves where a list may end; it scrolls on under the window.
        .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: floatRoom(on: each)).allowsHitTesting(false) }
        .opacity(showing ? 1 : 0)
        .offset(y: showing || appearance.motion != MotionLevel.full ? 0 : 12)
        .allowsHitTesting(showing)
        .accessibilityHidden(!showing)
    }

    var body: some View {
        let _ = wire()
        ZStack {
            VStack(spacing: 0) {
                ZStack {
                    ForEach(AppTab.allCases, id: \.self) { each in tabStack(each) }
                }
                .animates(Motion.enter, value: tab)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                // Room for the mini player bar, so it never covers the end of a list; the floating one's is above.
                if sheet.video != nil && prefs.current.miniPlayer == MiniPlayer.docked { Color.clear.frame(height: miniRoom) }
                // While the keyboard is up the tabs make way for it, so none can be tapped from above it.
                if !keyboard.up {
                    BottomBar(selected: $tab) { again in
                        // Home tapped again while showing itself goes to its top and loads afresh; any tab with a screen
                        // open over it goes back to its first screen.
                        if again == .home && (stacks[.home] ?? []).isEmpty { HomeRefreshes.shared.ask() }
                        stacks[again] = []
                    }
                        .background(GeometryReader { geometry in
                            Color.clear.onAppear { barHeight = geometry.size.height }
                        })
                }
            }
            PlayerOverlay(bottomInset: keyboard.up ? 0 : barHeight)
                .environment(\.open, OpenAction(router: router, tab: nil))
        }
        .background(colors.ground)
        .environment(\.picturesBlurred, prefs.current.thumbnails == "blur")
        // A fresh start opens on the tab chosen in Look & feel; only then, not each time the app comes back.
        .onAppear {
            guard !Self.started else { return }
            Self.started = true
            if let start = AppTab.allCases.first(where: { $0.name == prefs.current.startTab }), start != .home,
               AppTab.shown(hiding: appearance.hiddenTabs).contains(start) {
                tab = start
            }
        }
        // Watching together: the player kept in step with the room, and the room's sheet.
        .background(TogetherRunner())
        // What plays is told to the account as it plays, by a part that observes the player on its own.
        .background(WatchingReporter())
        // A link from another app: the share sheet's "Open in Blazix", Shortcuts, or a blazix:// address.
        .onOpenURL { url in openIncoming(url) }
        // Lock Blazix: the app opens covered, the phone's lock asking by itself once the app is in front.
        .onAppear { lock.opened(prefs.current) }
        .onChange(of: lock.locked && phase == .active, initial: true) { _, ask in if ask { lock.askByItself() } }
        // The cover over everything while locked, and while out of sight with the lock on, so the recent apps show it.
        .onChange(of: lockCovered, initial: true) { _, covered in LockWindow.shared.show(covered, colors: colors) }
        .onChange(of: colors) { _, now in if lockCovered { LockWindow.shared.show(true, colors: now) } }
        // A quick action on the app's icon, the way a link is.
        .onChange(of: shortcuts.pending, initial: true) { _, url in
            guard let url else { return }
            shortcuts.pending = nil
            openIncoming(url)
        }
        // A short word over the app for a moment, from wherever it is said.
        .overlay(alignment: .top) { ToastLayer() }
        // A newer version, or a star asked for, on a card over everything.
        .overlay { PromptLayer() }
        // The screen turns only on a video's page and in full screen, as on Android.
        .background {
            GeometryReader { box in
                Color.clear.onChange(of: box.size.width > box.size.height) { _, sideways in turner.turned(sideways: sideways) }
            }
        }
        .onAppear { turner.attach(sheet) }
        // A tab taken out of the bar while open gives way to Home.
        .onChange(of: appearance.hiddenTabs, initial: true) { _, hidden in
            if !AppTab.shown(hiding: hidden).contains(tab) { tab = .home }
        }
        // A tapped new-video notification opens its video in the player.
        .onChange(of: alerts.tapped?.id, initial: true) { _, _ in
            guard let video = alerts.tapped else { return }
            alerts.tapped = nil
            sheet.open(video)
        }
        .onChange(of: sheet.fullscreen) { _, now in turner.fullscreen(now) }
        .onChange(of: sheet.expanded) { _, _ in turner.turnScreen() }
        .onChange(of: sheet.video?.id) { _, _ in turner.turnScreen() }
        // The player keeps the place of the video open in it as it plays, here or in the background.
        // On-the-go mode plays the sound only, until it is left, by its cross or by the player closing, and
        // Sound only does until it is turned off.
        .onChange(of: sheet.onTheGo || sheet.soundOnly, initial: true) { _, on in models.page?.setSoundOnly(on) }
        .onChange(of: sheet.video?.id, initial: true) { _, now in
            models.playback?.keepsPlaceOf = now
            models.playback?.openIsSong = sheet.video?.isSong ?? false
            models.playback?.openIsShort = sheet.video?.item?.isShort ?? false
        }
        // Its channel, as soon as it is known, which for a link opened from elsewhere is once its page is read.
        .onChange(of: "\(sheet.video?.id ?? "")|\(sheet.video?.item?.channelId ?? "")", initial: true) { _, _ in
            models.playback?.openChannel = sheet.video?.item?.channelId
        }
        .onAppear { SystemWatch.firstScreen() }
        // Moving to another tab or screen puts the keyboard away, so it can never be left up over a page.
        .onChange(of: "\(tab)|\(stacks[tab]?.count ?? 0)") { _, _ in KeyboardWatch.putAway() }
        .onChange(of: tab) { _, now in
            Diagnostics.shared.info(area: "screen", text: "\(now.title) tab")
            // Leaving Explore any other way forgets where its search came from.
            if now != .explore { SearchAsk.shared.cameFrom = nil }
            // Signed in, what was watched on another device shows here soon after, as on Android.
            AccountSync.shared.look(library.store)
        }
        // The buttons outside the app follow "Headphone buttons jump" and the double-tap jump.
        .onChange(of: "\(prefs.current.buttonsJump)|\(prefs.current.seekSeconds)", initial: true) { _, _ in models.playback?.applyButtons(prefs.current) }
        .onChange(of: phase) { _, now in
            models.page?.leftApp(now == .background)
            turner.front(now == .active)
            // TVs and speakers are looked for only while the app is in front.
            if now == .active { cast.appActive(true) } else if now == .background { cast.appActive(false) }
            // Noted, so the app stopping in the background isn't taken for a crash.
            if now == .background { Diagnostics.shared.left() } else if now == .active { Diagnostics.shared.back() }
            // Back after a while away, the player starts again whatever lost its connection meanwhile.
            if now == .background { models.playback?.leftApp() } else if now == .active { models.playback?.cameBack() }
            // The icon's Continue follows the video last left part way through.
            if now == .background { AppShortcuts.refresh(library.store.current) }
            // Lock Blazix: away long enough, the app is covered again until it is unlocked.
            if now == .background { lock.left() } else if now == .active { lock.cameBack(prefs.current) }
            // Back in front, the account's history is looked at again, and everything is backed up when that is due.
            if now == .active {
                AccountSync.shared.look(library.store)
                AutoBackup.backUp(library: library.store, preferences: prefs.store, appearance: AppearanceStore())
            }
            // Back in front, when each reminder's video starts is looked at again, a start put off moving it.
            if now == .active { Task { await RemindersModel.shared.refresh() } }
            // Back in front, the bell asks how many of the account's notifications are new, at most every quarter of an hour.
            if now == .active { Task { await InboxModel.shared.checkService() } }
            // Opened again while the video shows in the floating window: the full player opens with it, as the
            // service's app does, not the small one.
            if now == .active, models.playback?.inPictureInPicture == true, sheet.video != nil {
                sheet.expand()
                models.playback?.endPictureInPicture()
                Diagnostics.shared.info(area: "player", text: "back from picture in picture: the full player opens")
            }
        }
        .task {
            cast.appActive(true)
            await InboxModel.shared.checkService()
        }
        // The next visit to Shorts is got ready while the person is elsewhere, a few seconds after the app
        // opens and after each visit, so the tab opens on a short that plays at once.
        .task(id: "\(tab == .shorts)|\(network.online)|\(shortsAhead.queue == nil)") {
            guard tab != .shorts, network.online, shortsAhead.queue == nil else { return }
            try? await Task.sleep(for: .seconds(ShortsAhead.delaySeconds))
            guard !Task.isCancelled else { return }
            guard let local = models.playback else { return }
            await shortsAhead.getReady(library: library.state, playback: local)
        }
        // Tapped back from the system's floating window, the player opens, as on Android.
        .task { models.playback?.onRestore = { [sheet] in sheet.expand() } }
        // The list of TVs and speakers, over the whole app, whichever cast button opened it.
        .sheet(isPresented: $cast.chooserOpen) { CastSheet() }
        // Signed in, the account's whole library joins the phone's as the app opens.
        .task { AccountSync.shared.look(library.store) }
        // A backup by itself, when one is due, as the app opens.
        .task { AutoBackup.backUp(library: library.store, preferences: prefs.store, appearance: AppearanceStore()) }
        // Every reminder has its notification waiting, made sure of as the app opens.
        .task { await RemindersModel.shared.refresh() }
        .task { await countWatchTime() }
        // Over today's limit already, a short stops as it starts, once it has had a moment to, rather than half a minute in.
        .task {
            ShortsNow.started = { _ in
                Task { @MainActor in
                    try? await Task.sleep(for: .milliseconds(1_500))
                    checkShorts()
                }
            }
        }
        .confirmDialog(
            "Time for a break?",
            isPresented: asked(.rest),
            message: "You've been watching for \(prefs.current.breakMinutes) minutes. The video is paused for now.",
            confirm: "Keep watching",
            cancel: "Take a break"
        ) {
            models.page?.play()
        }
        .confirmDialog(
            "That's today's short videos",
            isPresented: asked(.shorts),
            message: "You've watched \(watchedText(library.store.current.shortsOn(day: localDay()))) of short videos today, your limit of \(prefs.current.shortsLimitMinutes) min. Longer videos aren't counted.",
            confirm: "Keep watching",
            cancel: "Done for today"
        ) {
            models.page?.play()
        }
        .confirmDialog(
            "It's bedtime",
            isPresented: asked(.bedtime),
            message: "It's past \(hourText(Int(prefs.current.bedtime))), the time you asked to be reminded. The video is paused, so you can get some rest.",
            confirm: "Keep watching",
            cancel: "Good night"
        ) {
            models.page?.play()
        }
    }

    /// Opens a link another app handed over, as a link pasted into search opens: a video plays, from the
    /// moment it names, a short opens in Shorts, a playlist or channel as a page.
    private func openIncoming(_ url: URL) {
        // Only where it came from is noted: never the link itself, which can say what was watched.
        Diagnostics.shared.info(area: "links", text: "a link was handed over (\(url.scheme ?? "?")://\(url.host ?? ""))")
        // A watch-together room's link opens its sheet with the code filled in.
        if url.scheme?.lowercased() == "blazix", url.host?.lowercased() == "together" {
            let room = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "room" }?.value
            TogetherModel.shared.open(code: room)
            return
        }
        // The places the app's own addresses open: search, the Shorts and Offline tabs, and the channels followed.
        if url.scheme?.lowercased() == "blazix", let place = url.host?.lowercased(), ["search", "shorts", "offline", "subscriptions"].contains(place) {
            sheet.minimize()
            let shown = AppTab.shown(hiding: appearance.hiddenTabs)
            switch place {
            case "search": router.search(tab)
            case "shorts": if shown.contains(.shorts) { tab = .shorts }
            case "subscriptions":
                tab = .library
                open(.saved(.subscriptions), in: .library)
            default: if shown.contains(.offline) { tab = .offline } else { open(.offline, in: tab) }
            }
            return
        }
        if let text = IncomingLink.text(of: url), OpenAction(router: router, tab: nil).link(text, sheet: sheet) { return }
        Diagnostics.shared.warn(area: "links", text: "the link handed over had no video, playlist or channel in it")
        AppToast.shared.say("There's no video link in that")
    }

    /// Points the lasting router at this frame as it is now, so every tab's actions reach it.
    private func wire() {
        router.open = { route, at in open(route, in: at ?? tab) }
        // Search lives in Explore; from Home, or with Explore out of the bar, it opens as a screen over the tab instead,
        // so Home stays lit in the bar and Back comes back to it.
        router.search = { from in
            SearchAsk.shared.ask()
            if from != .home && AppTab.shown(hiding: appearance.hiddenTabs).contains(.explore) {
                // Explore's way back returns here.
                if from != .explore { SearchAsk.shared.cameFrom = from }
                tab = .explore
            } else {
                open(.explore, in: from)
            }
        }
        SearchAsk.shared.select = { tab = $0 }
    }

    /// Whether the lock's cover is over the app: while locked, and while out of sight with the lock on,
    /// unless the phone's own lock is what took it out of sight.
    private var lockCovered: Bool {
        lock.locked || (prefs.current.appLock && phase != .active && !lock.asking && AppLock.canLock)
    }

    /// Counts the time spent watching, by day and by hour, whatever is playing, short videos apart as well;
    /// silent previews don't count. Three things the person can ask for pause playing once and ask whether to
    /// go on: a break after so many minutes, a daily limit on short videos, and bedtime. Each asks once; going
    /// on means it won't ask again until the next break, the next day, or the next night.
    private func countWatchTime() async {
        var sinceBreak: Int64 = 0
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(Self.tickSeconds))
            guard let playback = models.page, playback.playing, !playback.muted else { continue }
            let day = localDay()
            let hour = localHour()
            let store = library.store
            let short = shortPlaying()
            LibraryWrites.run { store.countWatching(day: day, hour: Int32(hour), seconds: Self.tickSeconds, short: short) }
            sinceBreak += Self.tickSeconds
            let current = prefs.current
            let night = nightOf(day: day, hour: hour, bedtime: Int(current.bedtime))
            if current.breakMinutes > 0, sinceBreak >= Int64(current.breakMinutes) * 60 {
                sinceBreak = 0
                pause(for: .rest)
            } else if let night, bedtimeAskedOn != night {
                bedtimeAskedOn = night
                pause(for: .bedtime)
            } else {
                checkShorts()
            }
        }
    }

    private static let tickSeconds: Int64 = 30

    /// A short video is what plays: the one the Shorts screen started, with the full player closed.
    private func shortPlaying() -> Bool {
        guard let short = ShortsNow.id else { return false }
        return models.playback?.id == short && sheet.video == nil
    }

    /// Over today's limit on short videos while one plays, it pauses and asks, once a day.
    private func checkShorts() {
        let limit = Int64(prefs.current.shortsLimitMinutes)
        let today = localDay()
        guard limit > 0, shortsAskedOn != today, shortPlaying(), library.store.current.shortsOn(day: today) >= limit * 60 else { return }
        shortsAskedOn = today
        pause(for: .shorts)
    }

    private func pause(for reason: WatchPause) {
        models.page?.pause()
        asking = reason
    }

    /// Whether `reason` is being asked about now, for its dialog.
    private func asked(_ reason: WatchPause) -> Binding<Bool> {
        Binding(get: { asking == reason }, set: { if !$0, asking == reason { asking = nil } })
    }

    /// Videos open in the player over everything; everything else opens on top of the tab.
    private func open(_ route: Route, in tab: AppTab) {
        if case .watch(let video) = route {
            sheet.open(video)
        } else {
            Diagnostics.shared.info(area: "screen", text: "opened \(route.screenName)")
            stacks[tab, default: []].append(route)
        }
    }

    private func path(_ tab: AppTab) -> Binding<[Route]> {
        Binding(get: { stacks[tab] ?? [] }, set: { stacks[tab] = $0 })
    }
}

/// Each tab's first screen. It is given only its tab, so it isn't drawn again when the frame around it is.
private struct TabRoot: View {
    let tab: AppTab

    var body: some View {
        switch tab {
        case .home: HomeView()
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
        case .watch(let video): WatchPage(video: video)
        case .shorts(let id): ShortsView(startId: id)
        case .channel(let id, let name): ChannelView(id: id, name: name)
        case .channelTab(let id, let name, let tab): ChannelView(id: id, name: name, startTab: tab)
        case .shortsOf(let start, let ids, let ends): ShortsView(startId: start, fixed: ids, ends: ends)
        case .sound(let key, let title, let picture, let fromShort): SoundView(key: key, title: title, picture: picture, fromShort: fromShort)
        case .savedSounds: SavedSoundsView()
        case .playlist(let id, let title): PlaylistView(id: id, title: title)
        case .topic(let topic): TopicView(topic: topic)
        case .shelf(let shelf): ShelfView(shelf: shelf)
        case .saved(let kind): SavedListView(kind: kind)
        case .myPlaylist(let id): MyPlaylistView(id: id)
        case .playlists: PlaylistsView()
        case .account: AccountView()
        case .signIn: SignInView()
        case .settings: SettingsView()
        case .settingsPage(let page): SettingsView(page: page)
        case .lookAndFeel: LookAndFeelView()
        case .music: MusicHubView()
        case .musicAlbum(let id, let title): MusicAlbumView(id: id, title: title)
        case .musicArtist(let id, let name): MusicArtistView(id: id, name: name)
        case .musicPlaylist(let id, let title): MusicPlaylistView(id: id, title: title)
        case .musicMood(let mood): MusicMoodView(mood: mood)
        case .musicMore(let browseId, let title): MusicMoreView(browseId: browseId, title: title)
        case .offline: OfflineView(opened: true)
        case .moments: MomentsView()
        case .reminders: RemindersView()
        case .notifications: NotificationsView()
        case .explore: ExploreView(opened: true)
        }
    }
}

/// The five tabs, less any taken out in Look & feel. A soft ember pill slides to the chosen one.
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
                ForEach(AppTab.shown(hiding: appearance.hiddenTabs, order: appearance.tabOrder), id: \.self) { tab in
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
                                LineIcon(tab.glyph, size: 22)
                            }
                            .frame(height: 30)
                            // The name shows under every tab, under the open one only, or nowhere, as the look and feel says.
                            if appearance.tabLabels == TabLabels.always || (appearance.tabLabels == TabLabels.selected && chosen) {
                                Text(tab.title).font(Typeface.sans(11, weight: chosen ? 600 : 400))
                            }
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

/// Today's number, counted in days from the first of January 1970 in the person's own time.
func localDay() -> Int64 {
    Int64(floor((Date().timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT())) / 86_400))
}

/// A length of time watched, such as "1 h 5 min" or "40 min".
func watchedText(_ seconds: Int64) -> String {
    let minutes = seconds / 60
    if minutes < 1 { return "under a minute" }
    if minutes < 60 { return "\(minutes) min" }
    return "\(minutes / 60) h \(minutes % 60) min"
}

/// Tells the account what plays as it plays, as the service's own players do, so its history and where
/// each video was left are the same on every device: never while history is paused, in incognito, with
/// the sound off (as for previews in feeds) or on a TV, which tells it itself. It observes the player on
/// its own, so only this small part is drawn again as the video plays.
private struct WatchingReporter: View {
    /// Where the video is, ticking as it plays, for what this shows of the time.
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var prefs: PreferencesModel

    var body: some View {
        Color.clear
            .frame(width: 0, height: 0)
            .onChange(of: watchingNow) { _, _ in
                let allowed = Services.engine.signedIn && prefs.current.keepsHistory && !playback.muted && playback.castTo == nil
                Services.engine.watching.update(id: playback.id, positionMs: Int64(playback.position * 1000), playing: playback.playing, allowed: allowed)
            }
    }

    /// What plays, where it is to the second, whether it plays, and whether it may be told to the account:
    /// each change is passed on.
    private var watchingNow: String {
        "\(playback.id ?? "")|\(Int(playback.position))|\(playback.playing)|\(playback.muted)|\(playback.castTo ?? "")|\(prefs.current.keepsHistory)"
    }
}

/// Whether the keyboard is up, so the tabs can make way for it, as in the service's app: a tab tapped from
/// above the keyboard used to leave it stuck there over a page with nothing to type into.
@MainActor
final class KeyboardWatch: ObservableObject {
    static let shared = KeyboardWatch()
    @Published private(set) var up = false
    private var watching: [NSObjectProtocol] = []

    private init() {
        let center = NotificationCenter.default
        watching.append(center.addObserver(forName: UIResponder.keyboardWillShowNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in KeyboardWatch.shared.up = true }
        })
        watching.append(center.addObserver(forName: UIResponder.keyboardWillHideNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in KeyboardWatch.shared.up = false }
        })
    }

    /// Puts the keyboard away, whichever box has the typing.
    static func putAway() {
        _ = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.endEditing(true)
    }
}
