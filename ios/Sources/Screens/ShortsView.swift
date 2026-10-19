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
    /// A set list to swipe through and nothing more, such as the short videos downloaded, with no connection.
    private var fixed: [String]?

    init(startId: String?) {
        self.startId = startId
    }

    /// Lets the short videos go, so the next start begins somewhere new.
    func reset() {
        ids = []
        next = nil
        failed = false
        fixed = nil
    }

    /// Swipes through `list` and nothing more, as the short videos downloaded with no connection.
    func fix(_ list: [String]) {
        reset()
        fixed = list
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
        var seed = startId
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

    func more() async {
        guard fixed == nil, let key = next, !busy else { return }
        busy = true
        defer { busy = false }
        if let page = (try? await Services.engine.shorts.more(next: key)) ?? nil {
            var all = ids
            for id in page.ids where !all.contains(id) { all.append(id) }
            ids = all
            next = page.next
        }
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
/// loops; the ones beside it wait as pictures. Black in every theme.
struct ShortsView: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var downloads: DownloadsModel
    @Environment(\.tabShowing) private var showing
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    let startId: String?
    @StateObject private var queue: ShortsQueue
    @State private var current: String?
    /// The tab was left since its short videos started, so the next visit starts somewhere new.
    @State private var away = false
    /// The visit began with no connection, so it shows the short videos downloaded.
    @State private var offline = false

    init(startId: String?) {
        self.startId = startId
        _queue = StateObject(wrappedValue: ShortsQueue(startId: startId))
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black
            if !queue.ids.isEmpty {
                ScrollView(.vertical) {
                    LazyVStack(spacing: 0) {
                        ForEach(queue.ids, id: \.self) { id in
                            ShortPage(id: id, active: id == current && showing)
                                .containerRelativeFrame([.horizontal, .vertical])
                        }
                    }
                    .scrollTargetLayout()
                }
                .scrollTargetBehavior(.paging)
                .scrollPosition(id: $current)
                .scrollIndicators(.hidden)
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
                        Task {
                            await queue.start(interests: interests, library: library.state)
                            if current == nil { current = queue.ids.first }
                            play()
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ShortsSkeleton()
            }
            if startId != nil {
                RoundButton(.back, label: "Back", size: 40) { dismiss() }
                    .padding(12)
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task(id: showing) {
            guard showing else {
                away = true
                return pauseMine()
            }
            // Opened from the tab, each visit starts somewhere new, on the shorts got ready ahead when there are
            // some; opened from a short in a feed, that short. With no connection, the short videos downloaded.
            if startId == nil && (away || queue.ids.isEmpty) {
                away = false
                current = nil
                offline = !NetworkState.shared.online
                if offline {
                    queue.fix(downloads.items.filter { $0.isDone && $0.isShort }.map(\.id).shuffled())
                } else if let ready = ShortsAhead.shared.take() {
                    queue.take(ready)
                } else {
                    queue.reset()
                }
            }
            await queue.start(interests: interests, library: library.state)
            if current == nil { current = queue.ids.first }
            play()
        }
        .onChange(of: current) { _, _ in
            play()
            if let current, let index = queue.ids.firstIndex(of: current), queue.ids.count - index <= 4 {
                Task { await queue.more() }
            }
        }
        .onDisappear { pauseMine() }
        // The first short plays as soon as it is known; more found later are got ready behind it.
        .onChange(of: queue.ids.count) { _, _ in
            if current == nil, showing, let first = queue.ids.first { current = first } else { getReady() }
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
    }

    /// Start from what the person watches, likes and follows, else from short videos anyone might like.
    private var interests: [String] { ShortsQueue.interests(of: library.state) }

    private func play() {
        guard showing, let current else { return }
        // Short videos take the one player, so the video in the mini player gives way.
        if sheet.video != nil { sheet.close() }
        playback.load(current, start: 0, loop: !prefs.current.shortsAutoAdvance)
        playback.setMuted(false)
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
        if let id = playback.id, queue.ids.contains(id) { playback.pause() }
        playback.ready(nil)
    }
}

/// One short video filling the screen, with its words and actions over it.
struct ShortPage: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let id: String
    let active: Bool
    @State private var noted = false
    @State private var comments: CommentListModel?
    @State private var showComments = false
    /// The short's page: how many liked it and commented, and the way to its comments.
    @State private var page: VideoPage?

    var body: some View {
        let mine = active && playback.id == id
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
            if mine, let problem = playback.problem {
                VStack(spacing: 12) {
                    Text(problem).font(TextStyle.body).foregroundStyle(.white).multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { playback.retry() }
                }
                .padding(32)
            } else if mine && !playback.loading && !playback.playing {
                RoundButton(.play, label: "Play", size: 64) { playback.toggle() }
            } else if active && (!mine || playback.loading) {
                // Loading shows as a small spinner in the middle, as in the service's app, after a moment.
                LoadingSpinner()
            }
            VStack {
                Spacer()
                HStack(alignment: .bottom, spacing: 12) {
                    VStack(alignment: .leading, spacing: 4) {
                        if let name = (mine ? playback.channelName : nil) ?? page?.channel?.name {
                            Text(name).font(TextStyle.label).foregroundStyle(.white).lineLimit(1).shadow(color: .black.opacity(0.6), radius: 3)
                        }
                        if let title = (mine ? playback.title : nil) ?? page?.title {
                            Text(title).font(TextStyle.body).foregroundStyle(.white).lineLimit(3).shadow(color: .black.opacity(0.6), radius: 3)
                        }
                    }
                    Spacer(minLength: 0)
                    VStack(spacing: 14) {
                        let liked = library.state.isLiked(id: id)
                        sideButton(liked ? .heartFilled : .heart, liked ? "Liked" : "Like", under: page?.likesText ?? "Like") { library.store.toggleLike(video: saved) }
                        sideButton(.comment, "Comments", under: page?.commentsText ?? "Comments") { Task { await openComments() } }
                        sideButton(.share, "Share", under: "Share") { openShareSheet(for: "https://youtube.com/shorts/\(id)") }
                        let later = library.state.isInWatchLater(id: id)
                        sideButton(later ? .check : .later, "Watch later", under: later ? "Saved" : "Save") { library.store.toggleWatchLater(video: saved) }
                        let download = downloads.label(id)
                        sideButton(download.1 ? .check : .offline, download.0, under: download.0) {
                            if !download.1 {
                                let best = prefs.current.downloadQuality.maxHeight?.int32Value ?? 0
                                downloads.downloads.add(id: id, title: shownTitle ?? "", channelName: shownChannel, picture: picture?.absoluteString, lengthSeconds: Int64(playback.duration), isShort: true, maxHeight: best, audioOnly: false)
                            }
                        }
                        // The short in the usual player, to seek in it, slow it down or read its captions; it carries on from where it is.
                        sideButton(.fullscreen, "Watch in the full player", under: "Player") { watchInPlayer() }
                    }
                }
                .padding(EdgeInsets(top: 48, leading: 16, bottom: 20, trailing: 12))
                .background(LinearGradient(colors: [.clear, Color.black.opacity(0.7)], startPoint: .top, endPoint: .bottom))
                // How far it has played, staying where it is while the video catches up after a jump.
                if mine && playback.duration > 0 {
                    // The phone's own player, which short videos always use.
                    // Its touch area reaches up over the room under the words, so the page keeps its place.
                    ShortSeekBar(position: playback.position, duration: playback.duration) { playback.seek(to: $0) }
                        .padding(.top, -20)
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { if mine { playback.toggle() } }
        // The ones beside it are read too, so the counts are there before a swipe.
        .task(id: id) { page = (try? await Services.engine.videoPage(id: id)) ?? nil }
        .sheet(isPresented: $showComments) { if let comments { CommentsSheet(list: comments) } }
        .onChange(of: playback.title) { _, title in
            guard mine, let title, !noted else { return }
            noted = true
            // Nothing is kept with history paused or incognito on.
            if prefs.current.keepsHistory {
                library.store.watched(video: SavedVideo(id: id, title: title, channelName: playback.channelName, channelId: nil, lengthSeconds: nil, picture: picture?.absoluteString, isShort: true, positionSeconds: 0, at: 0), positionSeconds: nil)
            }
        }
    }

    private var picture: URL? { URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg") }

    /// Opens the short in the usual player, as a video rather than a short, carrying on from where it is.
    private func watchInPlayer() {
        let playing = playback.id == id
        let title = (playing ? playback.title : nil) ?? page?.title ?? ""
        let channel = (playing ? playback.channelName : nil) ?? page?.channel?.name
        // Its length is noted from the player once it plays there.
        let video = SavedVideo(id: id, title: title, channelName: channel, channelId: page?.channel?.id, lengthSeconds: nil, picture: picture?.absoluteString, isShort: false, positionSeconds: 0, at: 0)
        sheet.open(video.toItem().map(VideoData.init) ?? VideoData(id: id, title: title, channel: channel, meta: "", picture: picture, corner: nil, badge: nil))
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

    private var saved: SavedVideo {
        SavedVideo(id: id, title: shownTitle ?? "", channelName: shownChannel, channelId: page?.channel?.id, lengthSeconds: nil, picture: picture?.absoluteString, isShort: true, positionSeconds: 0, at: 0)
    }

    /// Its title and channel, from the player while it plays, else from its page.
    private var shownTitle: String? { (playback.id == id ? playback.title : nil) ?? page?.title }
    private var shownChannel: String? { (playback.id == id ? playback.channelName : nil) ?? page?.channel?.name }

    /// One of the buttons down the side, with its count or name under it.
    private func sideButton(_ glyph: Glyph, _ label: String, under: String, action: @escaping () -> Void) -> some View {
        VStack(spacing: 4) {
            RoundButton(glyph, label: label, size: 48, action: action)
            sideLabel(under)
        }
    }

    private func sideLabel(_ text: String) -> some View {
        Text(text)
            .font(Typeface.sans(12, weight: 600))
            .foregroundStyle(.white)
            .lineLimit(1)
            .shadow(color: .black.opacity(0.6), radius: 3)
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

/// How far a short video has played, along its foot, which can be tapped or dragged to go back or
/// on: the line thickens while held, and the time shows above it.
private struct ShortSeekBar: View {
    @Environment(\.colors) private var colors
    let position: Double
    let duration: Double
    let onSeek: (Double) -> Void
    /// Where the finger holds it, from 0 to 1, while dragging.
    @State private var dragging: Double?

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
                        .offset(y: -34)
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 8)
                    .onChanged { drag in dragging = min(max(drag.location.x / width, 0), 1) }
                    .onEnded { drag in
                        onSeek(min(max(drag.location.x / width, 0), 1) * duration)
                        dragging = nil
                    }
                    .exclusively(before: SpatialTapGesture().onEnded { tap in onSeek(min(max(tap.location.x / width, 0), 1) * duration) })
            )
        }
        .frame(height: 28)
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

/// A small white spinner over the picture while it loads, shown only after a moment, so a quick load shows nothing.
private struct LoadingSpinner: View {
    @State private var shown = false

    var body: some View {
        ProgressView()
            .tint(.white)
            .scaleEffect(1.4)
            .opacity(shown ? 1 : 0)
            .task {
                try? await Task.sleep(for: .milliseconds(400))
                shown = true
            }
    }
}
