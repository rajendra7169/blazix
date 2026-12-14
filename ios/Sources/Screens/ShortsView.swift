import BlazixCore
import SwiftUI

/// The short videos to swipe through: a starting point, then more as the person nears the end.
@MainActor
final class ShortsQueue: ObservableObject {
    @Published private(set) var ids: [String] = []
    @Published private(set) var failed = false
    private var next: String?
    private var busy = false
    private let startId: String?
    /// A short to start from this time instead, as the one left playing when the tab was left.
    private var from: String?
    /// A list to start with, such as a channel's short videos, with what the service would show next after it.
    private var fixed: [String]?
    /// Nothing after the list, as for the short videos downloaded, with no connection.
    private var ends = false
    /// What a short picked afresh is picked from, should the service stop handing out more.
    private var interests: [String] = []
    private var library: LibraryState?

    init(startId: String?) {
        self.startId = startId
    }

    /// Lets the short videos go, so the next start begins somewhere new.
    func reset() {
        ids = []
        next = nil
        failed = false
        fixed = nil
        ends = false
        from = nil
    }

    /// Starts afresh from `id`, the ones after it new, as when a short is opened from a feed.
    func restart(from id: String) {
        reset()
        from = id
    }

    /// Swipes through `list` first, and with `ends` nothing more, as the short videos downloaded with no connection.
    func fix(_ list: [String], ends: Bool = false) {
        reset()
        fixed = list
        self.ends = ends
    }

    /// Carries on from the short videos `other` found, as those got ready ahead of a visit.
    func take(_ other: ShortsQueue) {
        reset()
        ids = other.ids
        next = other.next
    }

    /// What to look for short videos about: what the person watches, likes and follows, then what anyone might like.
    static func interests(of state: LibraryState) -> [String] {
        var seen = Set<String>()
        let names = (state.history.compactMap(\.channelName) + state.liked.compactMap(\.channelName) + state.subscriptions.map(\.name))
            .filter { seen.insert($0).inserted }
        return Array(names.shuffled().prefix(6)) + ["shorts", "funny shorts", "satisfying"]
    }

    func start(interests: [String], library: LibraryState) async {
        self.interests = interests
        self.library = library
        guard ids.isEmpty, !busy else { return }
        if let fixed {
            ids = fixed
            failed = fixed.isEmpty
            if failed { Diagnostics.shared.warn(area: "shorts", text: "couldn't find short videos (offline)") }
            return
        }
        busy = true
        failed = false
        defer { busy = false }
        var seed = from ?? startId
        if seed == nil { seed = await freshSeed(interests: interests, library: library) }
        guard let seed else {
            failed = true
            Diagnostics.shared.warn(area: "shorts", text: "couldn't find short videos (online)")
            return
        }
        // The first one plays as soon as it is known, while the ones after it are found.
        ids = [seed]
        let page = (try? await Services.engine.shorts.after(seed: seed)) ?? nil
        var all = [seed]
        for id in page?.ids ?? [] where !all.contains(id) { all.append(id) }
        ids = all
        next = page?.next
    }

    /// A short video to start at, picked for the person and different each visit, as in the
    /// service's own app: from their own feed when signed in, else the newest shorts of the
    /// channels they follow, else shorts about what they watch. Shorts already seen are skipped.
    private func freshSeed(interests: [String], library: LibraryState) async -> String? {
        let seen = Set(library.history.filter { $0.isShort }.map(\.id))
        func pick(_ found: [String]) -> String? {
            let unseen = found.filter { !seen.contains($0) }
            return (unseen.isEmpty ? found : unseen).randomElement()
        }
        if Services.engine.signedIn {
            let own = (((try? await Services.engine.home.recommended()) ?? nil)?.items ?? []).compactMap { $0 as? ItemVideo }.filter { $0.isShort }
            if let id = pick(own.map { "\($0.id)" }) { return id }
        }
        let followed = Array(library.subscriptions.shuffled().prefix(Self.followedForSeeds))
        if !followed.isEmpty {
            let theirs = ((try? await Services.engine.subscriptionFeed.latest(channels: followed, shorts: true)) ?? []).filter { $0.isShort }
            if let id = pick(theirs.map { "\($0.id)" }) { return id }
        }
        for interest in interests.shuffled() {
            if let id = pick((try? await Services.engine.shorts.seeds(query: interest)) ?? []) { return id }
        }
        return nil
    }

    /// How many of the person's channels are asked for shorts per visit.
    private static let followedForSeeds = 6

    /// More to follow these, so there is always a next one: the service's next lot, else what it would show after
    /// the last one here, else after one picked afresh. It can stop handing out more partway, and a list opened from
    /// a channel or a sound has no next lot at all.
    func more() async {
        guard !busy, !ends, let last = ids.last else { return }
        busy = true
        defer { busy = false }
        if let key = next, added((try? await Services.engine.shorts.more(next: key)) ?? nil) { return }
        if added((try? await Services.engine.shorts.after(seed: last)) ?? nil) { return }
        guard let library, let seed = await freshSeed(interests: interests, library: library) else { return }
        _ = added((try? await Services.engine.shorts.after(seed: seed)) ?? nil, first: seed)
    }

    /// Whether `page`, after `first` if there is one, brought any short video not here yet.
    private func added(_ page: ShortsPage?, first: String? = nil) -> Bool {
        var found = first.map { [$0] } ?? []
        found += page?.ids ?? []
        var all = ids
        for id in found where !all.contains(id) { all.append(id) }
        let grew = all.count > ids.count
        ids = all
        if let page { next = page.next }
        return grew
    }
}

/// The short videos got ready for the next visit to the Shorts tab, the first one's start already fetched.
@MainActor
final class ShortsAhead: ObservableObject {
    static let shared = ShortsAhead()
    @Published private(set) var queue: ShortsQueue?

    /// Gets the next visit ready while the person is elsewhere: the first short is picked and its start
    /// fetched, so the tab opens on a short that plays at once. On mobile data only its streams are found.
    func getReady(library: LibraryState, playback: PlaybackModel) async {
        guard queue == nil else { return }
        let made = ShortsQueue(startId: nil)
        await made.start(interests: ShortsQueue.interests(of: library), library: library)
        guard queue == nil, let first = made.ids.first else { return }
        queue = made
        if playback.meteredNetwork { playback.prefetch(first) } else { playback.preload(first) }
        if made.ids.count > 1 { playback.prefetch(made.ids[1]) }
    }

    /// The short videos got ready, for a visit to take; they are let go here.
    func take() -> ShortsQueue? {
        guard let ready = queue, !ready.ids.isEmpty else { return nil }
        queue = nil
        return ready
    }

    /// How long after the app opens, or a visit ends, the next visit's short videos are got ready.
    static let delaySeconds: Double = 3
}

/// Short videos, one screen each, swiped upwards. The one showing plays and
/// loops; the ones beside it wait as pictures. Black in every theme. Over them, as in the service's
/// app: back when opened from somewhere, and sound on or off, search and more on the right.
struct ShortsView: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var downloads: DownloadsModel
    @Environment(\.tabShowing) private var showing
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    @Environment(\.search) private var search
    @Environment(\.open) private var open
    let startId: String?
    /// Only these short videos, starting on `startId` with the ones before it a swipe back, such as a sound's.
    let fixed: [String]?
    /// Nothing after `fixed`, which opens on `startId` with the ones before it a swipe back, as Offline's Shorts.
    let ends: Bool
    /// The current short's comments are open, so the icons along the top fade and swiping waits.
    @State private var commentsOpen = false
    @StateObject private var queue: ShortsQueue
    @State private var current: String?
    /// The tab was left since its short videos started, so the next visit starts somewhere new.
    @State private var away = false
    /// The visit began with no connection, so it shows the short videos downloaded.
    @State private var offline = false
    /// Sound off stays off from one short to the next, as in the service's app, until turned back on.
    @State private var muted = ShortsView.mutedInSession
    /// A clean screen: nothing over the shorts but the button that brings it all back, from one to the next.
    @State private var clean = ShortsView.cleanInSession
    /// The short whose menu is open.
    @State private var menuFor: ShortRef?
    /// How far into each short the person was when a channel or a sound was opened over them, to carry on from there.
    @State private var resumeAt: [String: Double] = [:]
    @State private var covered = false
    /// Whether this screen is in front now, read again after every wait before it takes the player.
    @State private var front = ScreenFront()

    /// Sound off, kept for the whole time the app is open.
    private static var mutedInSession = false
    /// How long a short may take to start before it is found afresh, once.
    private static let firstStartSeconds: Double = 8
    /// The short being watched when the Shorts tab was left, and how far into it, so coming back resumes it.
    private static var lastShort: (id: String, at: Double)?
    /// A clean screen, kept for the whole time the app is open.
    private static var cleanInSession = false

    init(startId: String?, fixed: [String]? = nil, ends: Bool = false) {
        self.startId = startId
        self.fixed = fixed
        self.ends = ends
        _queue = StateObject(wrappedValue: ShortsQueue(startId: startId))
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea(edges: .top)
            if !queue.ids.isEmpty {
                ScrollView(.vertical) {
                    LazyVStack(spacing: 0) {
                        ForEach(queue.ids, id: \.self) { id in
                            ShortPage(id: id, active: id == current && showing, clean: clean) { open in if id == current { commentsOpen = open } }
                                .containerRelativeFrame([.horizontal, .vertical])
                        }
                    }
                    .scrollTargetLayout()
                }
                .scrollTargetBehavior(.paging)
                .scrollPosition(id: $current)
                // A short's comments open: it stays put under them.
                .scrollDisabled(commentsOpen)
                .scrollIndicators(.hidden)
                // One short fills the screen, up under the status bar, as in the service's app. Left inside the
                // safe area, the list's top inset shifted every page down by the status bar's height, so the end of
                // the short before showed above, and no short lined up to count as the current one.
                .ignoresSafeArea(edges: .top)
            } else if queue.failed && offline {
                VStack(spacing: 10) {
                    LineIcon(.offline, size: 32).foregroundStyle(colors.accent)
                    Text("You're offline").font(TextStyle.title).foregroundStyle(.white)
                    Text("Short videos you download show here, to watch with no connection.")
                        .font(TextStyle.body)
                        .foregroundStyle(.white.opacity(0.7))
                        .multilineTextAlignment(.center)
                }
                .padding(32)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if queue.failed {
                VStack(spacing: 14) {
                    Text("Couldn't find short videos right now.").font(TextStyle.body).foregroundStyle(.white)
                    PrimaryButton(label: "Try again") {
                        let visit = front.visit
                        Task {
                            await queue.start(interests: interests, library: library.state)
                            guard stillHere(since: visit, "the retried start") else { return }
                            if current == nil { current = startingShort }
                            play()
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ShortsSkeleton()
            }
            // A short's comments open: the icons along the top fade, leaving the shrunk short alone above them.
            topBar
                .opacity(commentsOpen ? 0 : 1)
                .allowsHitTesting(!commentsOpen)
                .animation(.easeOut(duration: 0.2), value: commentsOpen)
        }
        .toolbar(.hidden, for: .navigationBar)
        .onChange(of: showing, initial: true) { _, now in front.set(tabShowing: now) }
        .task(id: showing) {
            guard showing else {
                // Left from the tab, the short playing is kept, to come back to; from a feed or a sound, the tab's own one stays.
                if startId == nil && fixed == nil, let current {
                    Self.lastShort = (current, playback.id == current ? playback.position : resumeAt[current] ?? 0)
                }
                away = true
                return pauseMine()
            }
            if let fixed, queue.ids.isEmpty {
                // Opened from a list, such as a sound's page, the short videos of that list first, from the one tapped.
                queue.fix(fixed, ends: ends)
            } else if startId == nil && (away || queue.ids.isEmpty) {
                // Opened from the tab, each visit starts somewhere new, on the shorts got ready ahead when there are
                // some; opened from a short in a feed, that short. With no connection, the short videos downloaded.
                away = false
                current = nil
                offline = !NetworkState.shared.online
                // The short left playing comes back first, from where it was; the ones after it are new.
                let resumed = Self.lastShort
                if offline {
                    let saved = downloads.items.filter { $0.isDone && $0.isShort }.map(\.id).shuffled()
                    let first = resumed.flatMap { saved.contains($0.id) ? $0.id : nil }
                    queue.fix((first.map { [$0] } ?? []) + saved.filter { $0 != first }, ends: true)
                } else if let resumed {
                    queue.restart(from: resumed.id)
                } else if let ready = ShortsAhead.shared.take() {
                    queue.take(ready)
                } else {
                    queue.reset()
                }
                if let resumed, resumed.at > 0 { resumeAt[resumed.id] = resumed.at }
            }
            // Finding the first short videos can take a while on mobile data; by then the person may be
            // elsewhere, watching a video, so the start takes the player only if this is still in front.
            let visit = front.visit
            await queue.start(interests: interests, library: library.state)
            guard !Task.isCancelled, stillHere(since: visit, "the first short") else { return }
            if current == nil { current = startingShort }
            play()
        }
        .onChange(of: current) { _, _ in
            play()
        }
        // Asked again while near the end, less and less often, as the asking can fail on a bad connection and then
        // nothing would come next until the person moved. Only while Shorts shows: left in another tab, it asked on
        // every minute for as long as the app was open.
        .task(id: "\(current ?? "") \(queue.ids.count) \(showing)") {
            guard showing else { return }
            var wait: UInt64 = 5
            while !Task.isCancelled, let current, let index = queue.ids.firstIndex(of: current), queue.ids.count - index <= 4 {
                await queue.more()
                try? await Task.sleep(nanoseconds: wait * 1_000_000_000)
                wait = min(wait * 2, 60)
            }
        }
        // The short showing that hasn't started a few seconds after it was asked for, as when finding it hung, or what
        // was got ready ahead for it had gone stale, is found afresh once rather than spinning for ever; one never
        // handed to the player is handed to it again.
        .task(id: "\(current ?? "")|\(showing)") {
            guard showing, let id = current else { return }
            try? await Task.sleep(for: .seconds(Self.firstStartSeconds))
            guard !Task.isCancelled, showing, front.inFront, current == id, sheet.video == nil, NetworkState.shared.online else { return }
            let started = playback.id == id && (playback.problem != nil || playback.playing || playback.position > 0 || !playback.loading)
            guard !started else { return }
            let handed = playback.id == id
            Diagnostics.shared.warn(area: "shorts", text: "short \(id) hadn't started after \(Int(Self.firstStartSeconds)) s, so it was \(handed ? "found afresh" : "handed to the player again")")
            if handed { playback.retry() } else { play() }
        }
        // A channel or a sound opened over the short videos: where the short was is kept, and coming back
        // carries on from there, on the same short.
        .onDisappear {
            front.set(onScreen: false)
            if showing, let id = playback.id, queue.ids.contains(id), playback.position > 0 {
                resumeAt[id] = playback.position
                covered = true
            }
            pauseMine()
        }
        .onAppear {
            front.set(onScreen: true)
            guard covered else { return }
            covered = false
            play()
        }
        // The first short plays as soon as it is known; more found later are got ready behind it.
        .onChange(of: queue.ids.count) { _, _ in
            if current == nil, showing, let first = startingShort { current = first } else { getReady() }
        }
        // With "Short videos move on", the one that ends gives way to the next; not while it is watched
        // in the full player, which moving on would close.
        .onChange(of: playback.ended) { _, ended in
            guard ended, sheet.video == nil, prefs.current.shortsAutoAdvance, let current, playback.id == current,
                  let index = queue.ids.firstIndex(of: current), index + 1 < queue.ids.count else { return }
            withAnimation(.easeInOut(duration: 0.35)) { self.current = queue.ids[index + 1] }
        }
        // A short watched in the full player plays on here once that player is closed.
        .onChange(of: sheet.video == nil) { _, closed in
            guard closed, let current, playback.id != current else { return }
            play()
        }
        .sheet(item: $menuFor) { short in
            ShortMenu(id: short.id) { onToNext() }
        }
    }

    /// Back when opened from somewhere, and on the right sound, search and more, as in the service's app.
    private var topBar: some View {
        HStack(spacing: 0) {
            if startId != nil && !clean { TopIcon(.back, label: "Back") { leave() } }
            Spacer(minLength: 0)
            // A clean screen: everything over the shorts goes, until this is tapped again; it stays as shorts are
            // swiped, and only this stays, faintly, to bring the rest back.
            TopIcon(clean ? .eyeOff : .eye, label: clean ? "Show everything" : "Clean screen") {
                clean.toggle()
                Self.cleanInSession = clean
            }
            .opacity(clean ? 0.55 : 1)
            if !queue.ids.isEmpty && !clean {
                TopIcon(muted ? .volumeOff : .volume, label: muted ? "Sound on" : "Sound off") {
                    muted.toggle()
                    Self.mutedInSession = muted
                    playback.setMuted(muted)
                }
            }
            if !clean { TopIcon(.search, label: "Search") { search() } }
            if let current, !clean { TopIcon(.dotsUpright, label: "More") { menuFor = ShortRef(id: current) } }
        }
        .animation(.easeOut(duration: 0.2), value: clean)
        // As on Android: 4 points around the row, each icon in its own 44-point box.
        .padding(4)
        .frame(maxWidth: .infinity, alignment: .top)
    }

    /// Back. Opened from a feed, the short playing goes on in the mini player, as a video does, and the mini player
    /// brings it back here, among the same short videos; on the Shorts tab's own screens, it just goes back.
    private func leave() {
        if !open.opensInShortsTab, let id = current, playback.id == id, playback.problem == nil, sheet.video == nil {
            let picture = "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"
            let saved = SavedVideo(id: id, title: playback.title ?? "", channelName: playback.channelName, channelId: nil, lengthSeconds: nil, picture: picture, isShort: false, positionSeconds: 0, at: 0)
            let video = saved.toItem().map(VideoData.init) ?? VideoData(id: id, title: playback.title ?? "", channel: playback.channelName, meta: "", picture: URL(string: picture), corner: nil, badge: nil)
            let ids = queue.ids
            let reopen = open
            sheet.openSmall(video) { reopen(.shortsOf(start: id, ids: ids, ends: ends)) }
        }
        dismiss()
    }

    /// Fewer like it: on to the next short at once.
    private func onToNext() {
        guard let current, let index = queue.ids.firstIndex(of: current), index + 1 < queue.ids.count else { return }
        withAnimation(.easeInOut(duration: 0.35)) { self.current = queue.ids[index + 1] }
    }

    /// The short to start on: the one tapped, inside a list opened from a channel or a sound, so the ones before it
    /// are a swipe back, as they are after swiping on in the Shorts tab; else the first.
    private var startingShort: String? {
        if let startId, queue.ids.contains(startId) { return startId }
        return queue.ids.first
    }

    /// Start from what the person watches, likes and follows, else from short videos anyone might like.
    private var interests: [String] { ShortsQueue.interests(of: library.state) }

    /// After a wait: whether what was started then may still take the player. Not when the person has left
    /// the tab or this screen meanwhile; the start is dropped, and noted for the problem report.
    private func stillHere(since visit: Int, _ what: String) -> Bool {
        if front.stillHere(since: visit) { return true }
        Diagnostics.shared.warn(area: "shorts", text: "\(what) was ready after the Shorts screen had gone out of sight, so it didn't take the player")
        return false
    }

    private func play() {
        guard showing, front.inFront, let current else { return }
        // A video open in the full player keeps it: short videos never close it from under the person.
        if sheet.video != nil && sheet.expanded {
            Diagnostics.shared.warn(area: "shorts", text: "short \(current) didn't start: a video is open in the player")
            return
        }
        // Short videos take the one player, so the video in the mini player gives way.
        if sheet.video != nil { sheet.close() }
        ShortsNow.id = current
        playback.load(current, start: resumeAt.removeValue(forKey: current) ?? 0, loop: !prefs.current.shortsAutoAdvance)
        playback.setMuted(muted)
        playback.setSpeed(1)
        getReady()
    }

    /// The next ones are found while this one plays, so a swipe starts at once.
    private func getReady() {
        guard showing, let current else { return }
        if let index = queue.ids.firstIndex(of: current) {
            // The very next one is got ready in a player of its own, its first picture already showing on its
            // page, and the ones after are found and prepared, while this one plays, so a swipe starts at once.
            let after = Array(queue.ids.dropFirst(index + 1).prefix(3))
            playback.ready(after.first)
            for (offset, next) in after.dropFirst().enumerated() {
                if offset + 1 < (playback.meteredNetwork ? 1 : 2) { playback.preload(next) } else { playback.prefetch(next) }
            }
        }
    }

    private func pauseMine() {
        // Made small into the mini player, it plays on there.
        if let id = playback.id, queue.ids.contains(id), sheet.video?.id != id { playback.pause() }
        playback.ready(nil)
    }
}

/// The short video the Shorts screen last started, so what follows the player knows a short from a video.
@MainActor
enum ShortsNow {
    static var id: String? {
        didSet { if let id, id != oldValue { started?(id) } }
    }
    /// Told as each short starts, for the daily limit on short videos.
    static var started: ((String) -> Void)?
}

/// A short video's id, for the sheet of its menu.
struct ShortRef: Identifiable {
    let id: String
}

/// One short video filling the screen, with its words and actions over it, as in the service's app: who
/// made it with Subscribe, its title on one line that opens in full, and its sound, at the bottom; plain
/// white buttons down the right, with the sound's picture at their foot.
struct ShortPage: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let id: String
    let active: Bool
    /// A clean screen: the words, buttons and line fade and go, so no tap lands on them unseen.
    var clean = false
    /// Hears when this short's comments open or close.
    var onComments: (Bool) -> Void = { _ in }
    @State private var noted = false
    @State private var comments: CommentListModel?
    @State private var showComments = false
    /// The short's page: how many liked it and commented, and the way to its comments.
    @State private var page: VideoPage?
    /// How many liked and disliked it, as the open project estimates it, when dislike counts are on.
    @State private var votes: Votes?
    /// Who made it, with their picture, and its sound, as the service shows them over the short.
    @State private var details: ShortDetails?
    /// The title open in full with the description.
    @State private var titleOpen = false
    @State private var disliked = false
    /// Held down, the short plays faster until let go, as in the service's app.
    @State private var hurried = false
    /// A hold just ended, so the lifting finger isn't taken for a tap.
    @State private var heldJustNow = false
    /// The hearts double taps left, each rising from where its finger was.
    @State private var hearts: [HeartTap] = []
    /// Where the page is on the screen, so the short knows the room above its comments. It moves on every frame of a
    /// swipe, so it is kept where setting it draws nothing; only while the comments are open does a move draw the page again.
    @State private var place = PagePlace()
    @State private var placeWhileOpen: CGRect = .zero

    var body: some View {
        let mine = active && playback.id == id
        // Read, so the page follows a move made while its comments are open.
        let _ = placeWhileOpen
        ZStack {
            ZStack {
                // Its own upright picture until the video starts, or its wide one where it has none.
                Color.black.overlay {
                    RemotePicture(url: URL(string: "https://i.ytimg.com/vi/\(id)/oardefault.jpg"), points: 900, placeholder: .black, fallback: picture)
                }
                .clipped()
                // The video over it, already showing its first picture when it was got ready ahead; until
                // the player has a picture its layer is clear, so swiping never shows a black screen.
                // The short playing is also the picture the system's floating window takes over when the app is left,
                // unless it was opened in the usual player, which shows it then.
                if let holder = playback.holder(of: id), sheet.video?.id != id {
                    VideoSurface(player: holder, fill: true, main: active && holder === playback.player)
                }
            }
            // While its comments are open the short shrinks into the room above them, still playing, as in
            // the service's app.
            .scaleEffect(showComments ? shrunk : 1, anchor: .top)
            .animation(.spring(response: 0.35, dampingFraction: 0.9), value: showComments)
            if mine, let problem = playback.problem {
                VStack(spacing: 12) {
                    Text(problem).font(TextStyle.body).foregroundStyle(.white).multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { playback.retry() }
                }
                .padding(32)
            } else {
                // Play, and the spinner while it loads, sit in the middle of the picture, and move up with it
                // into the middle of the shrunk short while its comments are open.
                Group {
                    if mine && !playback.loading && !playback.playing && !titleOpen {
                        RoundButton(.play, label: "Play", size: 64) { playback.toggle() }
                    } else if active && (!mine || playback.loading) {
                        // Loading shows as a small spinner in the middle, as in the service's app, after a moment.
                        LoadingSpinner()
                    }
                }
                .offset(y: showComments ? -place.frame.height / 2 * (1 - shrunk) : 0)
                .animation(.spring(response: 0.35, dampingFraction: 0.9), value: showComments)
            }
            if !clean {
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                ZStack(alignment: .bottom) {
                    // The words at the bottom, over a soft shade so they read on any picture, the shade running
                    // under the progress line to the very foot of the video; darker while the title is open.
                    words
                        // Above the seek line's room to grab it, so a finger for one never lands on the other.
                        .padding(EdgeInsets(top: 48, leading: 12, bottom: shortSeekRoom - 8, trailing: Self.sideRoom))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(LinearGradient(colors: [.clear, Color.black.opacity(titleOpen ? 0.85 : 0.6)], startPoint: .top, endPoint: .bottom))
                    HStack {
                        Spacer(minLength: 0)
                        actions.padding(.trailing, 4).padding(.bottom, shortSeekRoom - 6)
                    }
                    // How far it has played, along the foot over the shade, staying where it is while the video
                    // catches up after a jump. The phone's own player, which short videos always use.
                    if mine && playback.duration > 0 {
                        ShortPlayedLine()
                    }
                }
            }
            // Its words and buttons fade while the comments are open.
            .opacity(showComments ? 0 : 1)
            .allowsHitTesting(!showComments)
            .animation(.easeOut(duration: 0.2), value: showComments)
            .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.2), value: clean)
        .background(GeometryReader { box in
            Color.clear
                .onAppear { place.frame = box.frame(in: .global) }
                .onChange(of: box.frame(in: .global)) { _, frame in
                    place.frame = frame
                    if showComments, placeWhileOpen != frame { placeWhileOpen = frame }
                }
        })
        .overlay(alignment: .top) {
            if hurried {
                Text("\(speedText(prefs.current.holdSpeed))  ▸▸")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.55), in: Capsule())
                    .padding(.top, 64)
                    .transition(.opacity)
            }
        }
        .overlay {
            ZStack {
                ForEach(hearts) { heart in
                    HeartBurst(heart: heart) { hearts.removeAll { $0.id == heart.id } }
                }
            }
            .allowsHitTesting(false)
        }
        .contentShape(Rectangle())
        // Held down, it plays faster until let go; a swipe still moves to the next short.
        .onLongPressGesture(minimumDuration: 0.5, maximumDistance: 10, perform: {
            guard mine, !titleOpen, !showComments else { return }
            playback.setSpeed(prefs.current.holdSpeed)
            withAnimation(.easeOut(duration: 0.15)) { hurried = true }
        }, onPressingChanged: { pressing in
            guard !pressing, hurried else { return }
            playback.setSpeed(1)
            withAnimation(.easeOut(duration: 0.15)) { hurried = false }
            heldJustNow = true
        })
        // Tapped twice, it is liked, never unliked, with a heart rising where the finger was, as in the
        // service's app. Set before the single tap, so a single tap waits to see it isn't a double one.
        .onTapGesture(count: 2, coordinateSpace: .local) { at in
            guard active, !titleOpen, !showComments else { return }
            likeIt()
            hearts.append(HeartTap(at: at, tilt: Double.random(in: -15...15)))
        }
        // A tap on the page closes the title when it is open, or else plays or pauses.
        .onTapGesture(count: 1, coordinateSpace: .local) { at in
            if heldJustNow {
                heldJustNow = false
                return
            }
            // With the comments open, a tap on the shrunk short plays or pauses it, as at full size; a tap
            // beside it puts the comments away.
            if showComments {
                if shrunkPicture.contains(at) {
                    if mine { playback.toggle() }
                } else {
                    showComments = false
                }
                return
            }
            if titleOpen { withAnimation(.easeOut(duration: 0.2)) { titleOpen = false } } else if mine { playback.toggle() }
        }
        // The ones beside it are read too, so the counts are there before a swipe.
        .task(id: id) { page = (try? await Services.engine.videoPage(id: id)) ?? nil }
        .task(id: id) { details = (try? await Services.engine.shorts.details(id: id)) ?? nil }
        .task(id: "\(id)|\(prefs.current.dislikes)") {
            guard prefs.current.dislikes else { votes = nil; return }
            votes = (try? await Services.engine.community.votes(videoId: id)) ?? nil
        }
        .sheet(isPresented: $showComments) { if let comments { ShortCommentsSheet(list: comments, height: windowHeight() * shortCommentsShare) } }
        .onChange(of: showComments) { _, open in onComments(open) }
        .onChange(of: playback.title) { _, title in
            guard mine, let title, !noted else { return }
            noted = true
            // Nothing is kept with history paused or incognito on.
            if prefs.current.keepsHistory {
                library.store.watched(video: SavedVideo(id: id, title: title, channelName: playback.channelName, channelId: nil, lengthSeconds: nil, picture: picture?.absoluteString, isShort: true, positionSeconds: 0, at: 0), positionSeconds: nil)
            }
        }
    }

    // MARK: The words at the bottom

    private var words: some View {
        VStack(alignment: .leading, spacing: 8) {
            maker
            if let title = shownTitle, !title.isEmpty {
                if titleOpen {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(title).font(TextStyle.body).foregroundStyle(.white).shadow(color: .black.opacity(0.6), radius: 3)
                            let when = [prefs.current.hideCounts ? nil : page?.viewsText, page?.relativeDateText].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
                            if !when.isEmpty {
                                Text(when).font(TextStyle.caption).foregroundStyle(.white.opacity(0.75))
                            }
                            if let about = page?.description_, !about.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                Text(about).font(TextStyle.caption).foregroundStyle(.white.opacity(0.9))
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .frame(maxHeight: Self.openTitleHeight)
                    .fixedSize(horizontal: false, vertical: true)
                    .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { titleOpen = false } }
                } else {
                    Text(title)
                        .font(TextStyle.body)
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .shadow(color: .black.opacity(0.6), radius: 3)
                        .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { titleOpen = true } }
                        .accessibilityAddTraits(.isButton)
                        .accessibilityHint("Shows the whole title and the description")
                }
            }
            if let sound = details?.sound {
                Button { openSound(sound) } label: {
                    HStack(spacing: 6) {
                        LineIcon(.music, size: 14).foregroundStyle(.white)
                        Marquee(text: sound.title, moving: active)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Sound: \(sound.title)")
            }
        }
    }

    /// Who made it: their round picture and handle, which open their short videos, and Subscribe.
    @ViewBuilder private var maker: some View {
        let name = details?.handle ?? shownChannel
        HStack(spacing: 8) {
            Button { openChannel() } label: {
                HStack(spacing: 8) {
                    Initial(name: name ?? "", picture: channelPicture.flatMap { URL(string: $0) })
                        .frame(width: 32, height: 32)
                    if let name {
                        Text(name).font(TextStyle.label).foregroundStyle(.white).lineLimit(1).shadow(color: .black.opacity(0.6), radius: 3)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(channelId == nil)
            if let channel = channelId {
                let following = library.state.isSubscribed(channelId: channel)
                Button { toggleSubscription(channel, following: following) } label: {
                    Text(following ? "Subscribed" : "Subscribe")
                        .font(Typeface.sans(13, weight: 600))
                        .foregroundStyle(following ? Color.white : Color.black)
                        .lineLimit(1)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(following ? Color.white.opacity(0.22) : Color.white, in: Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
    }

    /// How small the short gets while its comments are open: as tall as the room above them, the same shape.
    private var shrunk: CGFloat {
        let window = windowHeight()
        guard place.frame.height > 0, window > 0 else { return 1 }
        let room = window * (1 - shortCommentsShare) - place.frame.minY
        return min(1, max(0.1, room / place.frame.height))
    }

    /// Where the shrunk short is on its page while the comments are open: at the top, in the middle across.
    private var shrunkPicture: CGRect {
        let scale = shrunk
        let width = place.frame.width * scale
        return CGRect(x: (place.frame.width - width) / 2, y: 0, width: width, height: place.frame.height * scale)
    }

    /// Likes the short, here and on the account when signed in; a short already liked stays liked.
    private func likeIt() {
        guard !library.state.isLiked(id: id) else { return }
        library.store.toggleLike(video: saved)
        disliked = false
        if Services.engine.signedIn { Task { _ = try? await Services.engine.actions.like(videoId: id) } }
    }

    // MARK: The buttons down the right

    private var actions: some View {
        VStack(spacing: 10) {
            let liked = library.state.isLiked(id: id)
            ShortAction(glyph: liked ? .heartFilled : .heart, label: liked ? "Liked" : "Like", under: prefs.current.hideCounts ? "Like" : shownLikes(page?.likesText, votes) ?? "Like", lit: liked) {
                let now = !liked
                library.store.toggleLike(video: saved)
                if now { disliked = false }
                if Services.engine.signedIn { Task { _ = try? await (now ? Services.engine.actions.like(videoId: id) : Services.engine.actions.unrate(videoId: id)) } }
            }
            ShortAction(glyph: disliked ? .thumbDownFilled : .thumbDown, label: disliked ? "Disliked" : "Dislike", under: prefs.current.hideCounts ? "Dislike" : votes.map { CommunityKt.compactCount(count: $0.dislikes) } ?? "Dislike") {
                disliked.toggle()
                if disliked && liked { library.store.toggleLike(video: saved) }
                let now = disliked
                if Services.engine.signedIn { Task { _ = try? await (now ? Services.engine.actions.dislike(videoId: id) : Services.engine.actions.unrate(videoId: id)) } }
            }
            ShortAction(glyph: .comment, label: "Comments", under: page?.commentsText ?? "Comments") { Task { await openComments() } }
            ShortAction(glyph: .share, label: "Share", under: "Share") { openShareSheet(for: "https://youtube.com/shorts/\(id)") }
            let download = downloads.label(id)
            ShortAction(glyph: download.1 ? .check : .offline, label: download.0, under: download.0) {
                if !download.1 {
                    let best = prefs.current.downloadQuality.maxHeight?.int32Value ?? 0
                    downloads.downloads.add(id: id, title: shownTitle ?? "", channelName: shownChannel, picture: picture?.absoluteString, lengthSeconds: Int64(playback.duration), isShort: true, maxHeight: best, audioOnly: false)
                }
            }
            // The sound's picture, as the service's app has it at the foot of the column, opening the sound.
            if let sound = details?.sound {
                Button { openSound(sound) } label: {
                    Thumbnail(url: (sound.picture ?? channelPicture).flatMap { URL(string: $0) }, radius: 8)
                        .frame(width: 38, height: 38)
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Color.white, lineWidth: 2))
                }
                .buttonStyle(PressStyle())
                .padding(.top, 4)
                .accessibilityLabel("Sound: \(sound.title)")
            }
        }
    }

    // MARK: What it is

    private var picture: URL? { URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg") }
    private var kept: DownloadItem? { downloads.items.first { $0.id == id } }

    /// Its title and channel, from the short's own details and page, else from the player while it plays.
    private var shownTitle: String? { details?.title ?? page?.title ?? (playback.id == id ? playback.title : nil) }
    private var shownChannel: String? { (playback.id == id ? playback.channelName : nil) ?? page?.channel?.name ?? kept?.channelName }
    private var channelId: String? { details?.channelId ?? page?.channel?.id ?? kept?.channelId }
    private var channelPicture: String? { details?.channelPicture ?? kept?.channelPictureFile.map { "file://\($0)" } ?? kept?.channelPicture }

    private var saved: SavedVideo {
        SavedVideo(id: id, title: shownTitle ?? "", channelName: shownChannel, channelId: channelId, lengthSeconds: nil, picture: picture?.absoluteString, isShort: true, positionSeconds: 0, at: 0)
    }

    /// The maker's page, on its short videos.
    private func openChannel() {
        guard let channelId else { return }
        open(.channelTab(id: channelId, name: shownChannel, tab: ChannelTabKind.shorts))
    }

    private func openSound(_ sound: ShortSound) {
        open(.sound(key: sound.pageKey, title: sound.title, picture: sound.picture, fromShort: id))
    }

    private func toggleSubscription(_ channel: String, following: Bool) {
        library.store.toggleSubscription(channel: SavedChannel(id: channel, name: shownChannel ?? details?.handle ?? "", picture: channelPicture, at: 0))
        if Services.engine.signedIn {
            Task { _ = try? await (following ? Services.engine.actions.unsubscribe(channelId: channel) : Services.engine.actions.subscribe(channelId: channel)) }
        }
    }

    /// The comments come from the short's own page, opened the first time they are asked for.
    private func openComments() async {
        var known = page
        if comments == nil, known == nil { known = (try? await Services.engine.videoPage(id: id)) ?? nil }
        if comments == nil, let key = known?.commentsKey {
            comments = CommentListModel(first: key)
        }
        showComments = comments != nil
    }

    /// The room kept down the right for the column of buttons.
    private static let sideRoom: CGFloat = 72
    /// How tall the title opens to before it scrolls.
    private static let openTitleHeight: CGFloat = 280
}

/// One of the buttons down the side of a short video: a plain white icon with its count or name under it.
private struct ShortAction: View {
    let glyph: Glyph
    let label: String
    let under: String
    /// Lit as a short the person loves: the heart turns red.
    var lit = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 2) {
                ShadedIcon(glyph: glyph, size: 30, tint: lit ? lovedRed : .white)
                Text(under)
                    .font(Typeface.sans(12, weight: 600))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                    .shadow(color: .black.opacity(0.6), radius: 3)
            }
            .frame(width: 64)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(label)
        .accessibilityValue(under == label ? "" : under)
    }
}

/// A white icon with a faint shadow under it, so it reads on a light picture without a background.
struct ShadedIcon: View {
    let glyph: Glyph
    let size: CGFloat
    var tint: Color = .white

    var body: some View {
        ZStack {
            LineIcon(glyph, size: size).foregroundStyle(Color.black.opacity(0.35)).offset(x: 0.6, y: 1)
            LineIcon(glyph, size: size).foregroundStyle(tint)
        }
    }
}

/// The heart of a short the person loves.
private let lovedRed = Color(hex: 0xFF3B5C)

/// A double tap on a short: where on it, and how far its heart leans.
private struct HeartTap: Identifiable {
    let id = UUID()
    let at: CGPoint
    let tilt: Double
}

/// The heart a double tap leaves: it pops up where the finger was, past its size and back, then rises a
/// little and fades.
private struct HeartBurst: View {
    let heart: HeartTap
    let done: () -> Void
    @State private var scale: CGFloat = 0.5
    @State private var opacity: Double = 1
    @State private var rise: CGFloat = 0

    var body: some View {
        LineIcon(.heartFilled, size: 96)
            .foregroundStyle(lovedRed)
            .scaleEffect(scale)
            .rotationEffect(.degrees(heart.tilt))
            .opacity(opacity)
            .offset(y: rise)
            .position(heart.at)
            .task {
                withAnimation(.spring(response: 0.22, dampingFraction: 0.45)) { scale = 1 }
                withAnimation(.easeIn(duration: 0.45).delay(0.35)) {
                    opacity = 0
                    rise = -40
                }
                try? await Task.sleep(for: .milliseconds(850))
                done()
            }
    }
}

/// A plain icon button over short videos, at the top: back, sound on or off, search and more.
struct TopIcon: View {
    let glyph: Glyph
    let label: String
    let action: () -> Void

    init(_ glyph: Glyph, label: String, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            ShadedIcon(glyph: glyph, size: 26)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// One line of words that scrolls sideways, over and over, when it is longer than its room, as a sound's
/// name does under a short video; it stands still when it fits.
struct Marquee: View {
    let text: String
    /// Whether it may move: only on the short in front. The ones beside it, and any left in a tab out of sight, keep
    /// still rather than drawing the screen again on every frame for words no one sees.
    var moving = true
    @State private var textWidth: CGFloat = 0
    @State private var began = Date()

    var body: some View {
        let line = Text(text).font(TextStyle.caption).foregroundStyle(.white).lineLimit(1)
            .shadow(color: .black.opacity(0.6), radius: 3)
        // The room it is given, one line high; the words in full only ever overflow inside it, so a long
        // name never pushes the page wider.
        line.hidden()
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(alignment: .leading) {
                line.fixedSize().hidden().background(GeometryReader { box in
                    Color.clear
                        .onAppear { textWidth = box.size.width }
                        .onChange(of: box.size.width) { _, now in textWidth = now }
                })
            }
            .overlay(alignment: .leading) {
                GeometryReader { box in
                    let room = box.size.width
                    // Words moving at 30 points a second look no smoother at 120 frames a second than at 60.
                    TimelineView(.animation(minimumInterval: 1.0 / 60, paused: !moving || textWidth <= room)) { context in
                        let travel = textWidth + Self.gap
                        let moving = textWidth > room
                        let seconds = max(context.date.timeIntervalSince(began) - Self.pause, 0)
                        let offset = moving ? -CGFloat(seconds * Self.speed).truncatingRemainder(dividingBy: travel) : 0
                        HStack(spacing: Self.gap) {
                            line.fixedSize()
                            if moving { line.fixedSize() }
                        }
                        .offset(x: offset)
                    }
                }
            }
            .clipped()
            .accessibilityElement()
            .accessibilityLabel(text)
            .onChange(of: text) { _, _ in began = Date() }
    }

    private static let gap: CGFloat = 40
    private static let speed: Double = 30
    private static let pause: Double = 1.2
}

/// More for a short video, as the service's app has under its dots: saving it, watching it in the full
/// player, downloading it, and fewer like it.
private struct ShortMenu: View {
    private enum Step { case menu, save, download }

    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let id: String
    /// On to the next short, after Not interested or Don't recommend.
    let onFewer: () -> Void
    @State private var step = Step.menu
    @State private var page: VideoPage?
    @State private var details: ShortDetails?

    var body: some View {
        switch step {
        case .save:
            SaveSheet(video: saved)
        case .download:
            if let item = saved.toItem() { DownloadSheet(video: item) }
        case .menu:
            VStack(alignment: .leading, spacing: 0) {
                if !title.isEmpty {
                    Text(title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 6)
                }
                row(.save, "Save to a playlist") { step = .save }
                let later = library.state.isInWatchLater(id: id)
                row(later ? .check : .later, later ? "Remove from Watch later" : "Save to Watch later") {
                    library.store.toggleWatchLater(video: saved)
                    dismiss()
                }
                if !downloads.items.contains(where: { $0.id == id }) {
                    row(.offline, "Download") { step = .download }
                }
                // The short in the usual player, to seek in it, slow it down or read its captions; it carries on from where it is.
                row(.fullscreen, "Watch in the full player") {
                    dismiss()
                    let video = SavedVideo(id: id, title: title, channelName: channelName, channelId: channelId, lengthSeconds: nil, picture: picture, isShort: false, positionSeconds: 0, at: 0)
                    sheet.open(video.toItem().map(VideoData.init) ?? VideoData(id: id, title: title, channel: channelName, meta: "", picture: URL(string: picture), corner: nil, badge: nil))
                }
                row(.close, "Not interested") {
                    library.store.notInterested(id: id)
                    onFewer()
                    dismiss()
                }
                if let channel = channelId {
                    row(.close, "Don't recommend this channel") {
                        library.store.dontRecommend(channelId: channel)
                        onFewer()
                        dismiss()
                    }
                }
            }
            .padding(.top, 24)
            .padding(.bottom, 12)
            .fitsSheet(colors.surface)
            .task { page = (try? await Services.engine.videoPage(id: id)) ?? nil }
            .task { details = (try? await Services.engine.shorts.details(id: id)) ?? nil }
        }
    }

    private var picture: String { "https://i.ytimg.com/vi/\(id)/hqdefault.jpg" }
    private var title: String { details?.title ?? page?.title ?? (playback.id == id ? playback.title : nil) ?? "" }
    private var channelName: String? { page?.channel?.name ?? (playback.id == id ? playback.channelName : nil) }
    private var channelId: String? { details?.channelId ?? page?.channel?.id }
    private var saved: SavedVideo {
        SavedVideo(id: id, title: title, channelName: channelName, channelId: channelId, lengthSeconds: nil, picture: picture, isShort: true, positionSeconds: 0, at: 0)
    }

    private func row(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.text)
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The shape of the short videos while the first ones are found: the buttons, the words and a spinner.
private struct ShortsSkeleton: View {
    var body: some View {
        let faint = Color.white.opacity(0.1)
        ZStack(alignment: .bottom) {
            Color(hex: 0x111114).ignoresSafeArea()
            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 10) {
                    Capsule().fill(faint).frame(width: 120, height: 12)
                    Capsule().fill(faint).frame(width: 240, height: 12)
                    Capsule().fill(faint).frame(width: 160, height: 12)
                }
                Spacer()
                VStack(spacing: 14) {
                    ForEach(0..<5, id: \.self) { _ in
                        VStack(spacing: 6) {
                            Circle().fill(faint).frame(width: 48, height: 48)
                            Capsule().fill(faint).frame(width: 28, height: 8)
                        }
                    }
                }
            }
            .padding(EdgeInsets(top: 0, leading: 16, bottom: 28, trailing: 12))
            LoadingSpinner().frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

/// How far a short video has played, a thin line along its foot, which can be tapped or dragged to go back or on,
/// as the main player's bar is: the room to grab it is a finger tall above the line, the line thickens while it is
/// dragged, and the time shows above it.
/// Where a short's page is on the screen, kept without drawing anything again as it changes.
private final class PagePlace {
    var frame: CGRect = .zero
}

/// The seek line of the short playing. It observes the playback clock itself, so only the line is drawn again as the
/// short plays, not its whole page, with its words and buttons, four times a second.
private struct ShortPlayedLine: View {
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PlaybackModel

    var body: some View {
        ShortSeekBar(position: playback.position, duration: playback.duration) { playback.seek(to: $0) }
    }
}

private struct ShortSeekBar: View {
    @Environment(\.colors) private var colors
    let position: Double
    let duration: Double
    let onSeek: (Double) -> Void
    /// Where the finger holds it, from 0 to 1, while dragging.
    @State private var dragging: Double?
    /// True while a finger drags it, set back by the system too when the drag is taken away.
    @GestureState private var scrubbing = false

    var body: some View {
        GeometryReader { geometry in
            let width = max(geometry.size.width, 1)
            let shown = dragging ?? min(max(position / duration, 0), 1)
            let thick: CGFloat = dragging == nil ? 3 : 6
            ZStack(alignment: .bottomLeading) {
                Color.clear
                ZStack(alignment: .leading) {
                    Rectangle().fill(Color.white.opacity(0.25))
                    Rectangle().fill(colors.accent).frame(width: width * shown)
                }
                .frame(height: thick)
            }
            .overlay(alignment: .top) {
                if let part = dragging {
                    Text("\(durationText(Int64(part * duration))) / \(durationText(Int64(duration)))")
                        .font(TextStyle.label)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 4)
                        .background(Color.black.opacity(0.55), in: Capsule())
                        .offset(y: -18)
                }
            }
            .contentShape(Rectangle())
            // Ahead of the page's own taps and holds and of the swipe to the next short, as on the main player's bar.
            .highPriorityGesture(
                DragGesture(minimumDistance: 4)
                    .updating($scrubbing) { _, now, _ in now = true }
                    .onChanged { drag in dragging = min(max(drag.location.x / width, 0), 1) }
                    .onEnded { drag in
                        onSeek(min(max(drag.location.x / width, 0), 1) * duration)
                        dragging = nil
                    }
                    .exclusively(before: SpatialTapGesture().onEnded { tap in onSeek(min(max(tap.location.x / width, 0), 1) * duration) })
            )
        }
        .frame(height: shortSeekRoom)
        // A drag the system took away lets go of the line, rather than leaving it thick with the time over it.
        .onChange(of: scrubbing) { _, now in if !now { dragging = nil } }
        .accessibilityElement()
        .accessibilityLabel("Seek")
        .accessibilityValue("\(durationText(Int64(position))) of \(durationText(Int64(duration)))")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: onSeek(min(position + 5, duration))
            case .decrement: onSeek(max(position - 5, 0))
            default: break
            }
        }
    }
}

/// How tall the room to grab a short's seek line is, the line at its foot.
private let shortSeekRoom: CGFloat = 44

/// A small white spinner over the picture while it loads, shown only after a moment, so a quick load shows nothing.
private struct LoadingSpinner: View {
    @State private var shown = false

    var body: some View {
        PictureLoader()
            .opacity(shown ? 1 : 0)
            .task {
                try? await Task.sleep(for: .milliseconds(400))
                shown = true
            }
    }
}
