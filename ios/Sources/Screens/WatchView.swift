import AVKit
import BlazixCore
import MediaPlayer
import SwiftUI

/// The page under the player, laid out where people expect it: the title, the
/// channel with Subscribe, a row of actions, the comments, and then what to
/// watch next, which gets most of the room. Signed in, likes and subscriptions
/// also go to the person's account.
struct WatchPage: View {
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let video: VideoData

    @State private var page: Loadable<VideoPage> = .loading
    @State private var votes: Votes?
    @State private var disliked = false
    @State private var describing = false
    @State private var saving = false
    @State private var downloading = false
    @State private var showComments = false
    @State private var comments: CommentListModel?
    @StateObject private var related = PagedModel(
        first: { nil },
        more: { next in (try? await Services.engine.videos.moreRelated(next: next)) ?? nil }
    )

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                details
                channel
                actions
                if let chapters = page.value?.chapters, !chapters.isEmpty {
                    ChaptersRow(chapters: chapters)
                }
                if let comments { CommentsTeaser(list: comments) { showComments = true } }
                if !sheet.queue.isEmpty {
                    Text("Playing next").font(TextStyle.heading).foregroundStyle(colors.text)
                    ForEach(sheet.queue) { queued in
                        VideoRow(video: queued) {
                            sheet.playNext(queued)
                            sheet.advance()
                        }
                    }
                }
                HStack {
                    Text("Up next").font(TextStyle.heading).foregroundStyle(colors.text)
                    Spacer()
                    Text("Autoplay").font(TextStyle.caption).foregroundStyle(colors.muted)
                    Toggle("", isOn: Binding(get: { prefs.current.autoplay }, set: { on in prefs.update { $0.with(autoplay: on) } }))
                        .labelsHidden()
                        .tint(colors.accent)
                }
                switch page {
                case .loading: FeedSkeleton(count: 2)
                case .failed: ProblemView { Task { await loadPage() } }
                case .ready: PagedFeed(model: related)
                }
            }
            .padding(EdgeInsets(top: 12, leading: 16, bottom: 32, trailing: 16))
        }
        .background(colors.ground)
        .task(id: video.id) { await loadPage() }
        .onChange(of: related.items.count) { _, _ in
            // Videos not watched yet come first, so autoplay doesn't go round in circles.
            let seen = Set(library.state.history.map { $0.id })
            let fresh = related.items.compactMap { $0 as? ItemVideo }.filter { !$0.isShort && "\($0.id)" != video.id }.map(VideoData.init)
            sheet.upNext = fresh.filter { !seen.contains($0.id) } + fresh.filter { seen.contains($0.id) }
        }
        // What plays next is found while this one plays, so autoplay and Next start at once.
        .onChange(of: sheet.next?.id) { _, id in
            guard let id else { return }
            // Off mobile data its item is prepared too, so autoplay starts at once.
            if playback.meteredNetwork { playback.prefetch(id) } else { playback.preload(id) }
            // Its page too, so it shows without loading when it starts.
            Task { _ = try? await Services.engine.videoPage(id: id) }
        }
        .sheet(isPresented: $saving) { if let saved { SaveSheet(video: saved) } }
        .sheet(isPresented: $downloading) { if let item = video.item { DownloadSheet(video: item) } }
        .sheet(isPresented: $showComments) {
            if let comments {
                CommentsSheet(list: comments)
                    .followsLinks(playback: playback, open: open, sheet: sheet) { showComments = false }
            }
        }
        .sheet(isPresented: $describing) {
            if let loaded = page.value {
                DescriptionSheet(page: loaded, likes: votes.map { CommunityKt.compactCount(count: $0.likes) })
                    .followsLinks(playback: playback, open: open, sheet: sheet) { describing = false }
            }
        }
    }

    private var details: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(page.value?.title ?? video.title).font(Typeface.sans(17, weight: 600)).foregroundStyle(colors.text).lineLimit(2)
            (Text(page.value.map { [$0.viewsText, $0.relativeDateText].compactMap { $0 }.joined(separator: " · ") } ?? video.meta)
                .foregroundColor(colors.muted)
                + Text("  …more").foregroundColor(colors.text))
                .font(TextStyle.caption)
                .lineLimit(1)
        }
        .contentShape(Rectangle())
        .onTapGesture { if page.value != nil { describing = true } }
    }

    @ViewBuilder private var channel: some View {
        if let owner = page.value?.channel {
            let followed = library.state.isSubscribed(channelId: owner.id)
            HStack(spacing: 12) {
                Button {
                    sheet.minimize()
                    open(.channel(id: owner.id, name: owner.name))
                } label: {
                    HStack(spacing: 10) {
                        ZStack {
                            Initial(name: owner.name)
                            RemotePicture(url: owner.thumbnails.first.flatMap { URL(string: $0.url) }, points: 38)
                                .clipShape(Circle())
                        }
                        .frame(width: 38, height: 38)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(owner.name).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                            if let subs = owner.subscribersText { Text(subs).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1) }
                        }
                        Spacer(minLength: 0)
                    }
                }
                .buttonStyle(.plain)
                Button {
                    library.store.toggleSubscription(channel: SavedChannel(id: owner.id, name: owner.name, picture: owner.thumbnails.first?.url, at: 0))
                    if Services.engine.signedIn {
                        Task {
                            if followed {
                                _ = try? await Services.engine.actions.unsubscribe(channelId: owner.id)
                            } else {
                                _ = try? await Services.engine.actions.subscribe(channelId: owner.id)
                            }
                        }
                    }
                } label: {
                    Text(followed ? "Subscribed" : "Subscribe")
                        .font(TextStyle.label)
                        .foregroundStyle(followed ? colors.text : colors.ground)
                        .padding(.horizontal, 16)
                        .frame(height: 36)
                        .background(followed ? colors.surface : colors.text, in: Capsule())
                }
                .buttonStyle(PressStyle())
            }
        } else if case .loading = page {
            Shimmer().frame(height: 44).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        }
    }

    private var actions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                RatingPill(
                    liked: library.state.isLiked(id: video.id),
                    disliked: disliked,
                    likes: votes.map { CommunityKt.compactCount(count: $0.likes) } ?? page.value?.likesText,
                    dislikes: votes.map { CommunityKt.compactCount(count: $0.dislikes) },
                    onLike: like,
                    onDislike: dislike
                )
                // Partway in, the person can share the moment they are at, as the link's start.
                if let link = URL(string: "https://youtu.be/\(video.id)") {
                    let now = Int(playback.position)
                    if playback.id == video.id, !playback.live, now >= 10, let fromNow = URL(string: "https://youtu.be/\(video.id)?t=\(now)") {
                        Menu {
                            ShareLink("From \(durationText(Int64(now)))", item: fromNow)
                            ShareLink("From the start", item: link)
                        } label: {
                            pill("arrowshape.turn.up.right", "Share", on: false)
                        }
                    } else {
                        ShareLink(item: link) { pill("arrowshape.turn.up.right", "Share", on: false) }
                    }
                }
                // A broadcast that is live now can only be watched, not kept.
                if video.item?.isLive != true && !(playback.id == video.id && playback.live) {
                    Button { downloading = true } label: {
                        let state = downloads.label(video.id)
                        pill(state.1 ? "checkmark.circle" : "arrow.down.to.line", state.0, on: state.1)
                    }
                    .buttonStyle(PressStyle())
                }
                Button { saving = true } label: {
                    let kept = library.state.isInWatchLater(id: video.id) || library.state.myPlaylists.contains { $0.has(videoId: video.id) }
                    pill(kept ? "bookmark.fill" : "bookmark", kept ? "Saved" : "Save", on: kept)
                }
                .buttonStyle(PressStyle())
            }
        }
    }

    private func pill(_ symbol: String, _ label: String, on: Bool) -> some View {
        HStack(spacing: 8) {
            SwiftUI.Image(systemName: symbol).font(.system(size: 15, weight: .semibold))
            Text(label).font(TextStyle.label)
        }
        .foregroundStyle(on ? colors.accent : colors.text)
        .padding(.horizontal, 14)
        .frame(height: 40)
        .background(on ? colors.accent.opacity(0.16) : colors.surface, in: Capsule())
    }

    private var saved: SavedVideo? { video.item.map { SavedVideo.Companion.shared.from(video: $0) } }

    private func like() {
        guard let saved else { return }
        let liked = library.state.isLiked(id: video.id)
        library.store.toggleLike(video: saved)
        if !liked { disliked = false }
        if Services.engine.signedIn {
            let id = video.id
            Task {
                if liked {
                    _ = try? await Services.engine.actions.unrate(videoId: id)
                } else {
                    _ = try? await Services.engine.actions.like(videoId: id)
                }
            }
        }
    }

    private func dislike() {
        disliked.toggle()
        if disliked, library.state.isLiked(id: video.id), let saved { library.store.toggleLike(video: saved) }
        if Services.engine.signedIn {
            let now = disliked
            let id = video.id
            Task {
                if now {
                    _ = try? await Services.engine.actions.dislike(videoId: id)
                } else {
                    _ = try? await Services.engine.actions.unrate(videoId: id)
                }
            }
        }
    }

    private func loadPage() async {
        if let loaded = page.value, "\(loaded.id)" == video.id { return }
        page = .loading
        guard let found = (try? await Services.engine.videoPage(id: video.id)) ?? nil else {
            page = .failed
            return
        }
        related.seed(found.related)
        page = .ready(found)
        // A video opened from a link starts with no title; its page says what it is, for the player and the library.
        if video.title.isEmpty {
            sheet.describe(title: found.title, channelName: found.channel?.name, channelId: found.channel?.id)
            library.store.describe(id: video.id, title: found.title, channelName: found.channel?.name, channelId: found.channel?.id)
        }
        sheet.chapters = found.chapters
        sheet.replays = found.replays.map { $0.floatValue }
        sheet.mostReplayed = found.mostReplayedMs.map { Double($0.int64Value) / 1000 }
        disliked = found.likeStatus == "DISLIKE"
        if let key = found.commentsKey {
            let list = CommentListModel(first: key)
            comments = list
            await list.start()
        }
        if prefs.current.dislikes {
            votes = (try? await Services.engine.community.votes(videoId: video.id)) ?? nil
        }
        // Signed in, the account's own like and subscription come with the page.
        if Services.engine.signedIn, let owner = found.channel {
            if found.subscribed && !library.state.isSubscribed(channelId: owner.id) {
                library.store.toggleSubscription(channel: SavedChannel(id: owner.id, name: owner.name, picture: owner.thumbnails.first?.url, at: 0))
            }
            if found.likeStatus == "LIKE" && !library.state.isLiked(id: video.id), let saved {
                library.store.toggleLike(video: saved)
            }
        }
    }
}

/// Like and dislike in one pill, split by a thin line, the way people know it.
struct RatingPill: View {
    @Environment(\.colors) private var colors
    let liked: Bool
    let disliked: Bool
    let likes: String?
    let dislikes: String?
    let onLike: () -> Void
    let onDislike: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            Button(action: onLike) {
                HStack(spacing: 6) {
                    SwiftUI.Image(systemName: liked ? "hand.thumbsup.fill" : "hand.thumbsup").font(.system(size: 15, weight: .semibold))
                    Text(likes ?? "Like").font(TextStyle.label)
                }
                .foregroundStyle(liked ? colors.accent : colors.text)
                .padding(.leading, 14)
                .padding(.trailing, 12)
                .frame(height: 40)
            }
            Rectangle().fill(colors.line).frame(width: 1, height: 22)
            Button(action: onDislike) {
                HStack(spacing: 6) {
                    SwiftUI.Image(systemName: disliked ? "hand.thumbsdown.fill" : "hand.thumbsdown").font(.system(size: 15, weight: .semibold))
                    if let dislikes { Text(dislikes).font(TextStyle.label) }
                }
                .foregroundStyle(disliked ? colors.accent : colors.text)
                .padding(.leading, 12)
                .padding(.trailing, 14)
                .frame(height: 40)
            }
        }
        .buttonStyle(.plain)
        .background(colors.surface, in: Capsule())
    }
}

/// What the controls can do, beyond playing and seeking. Each is left out when nil.
struct PlayerActions {
    var onMinimize: (() -> Void)?
    var onPrevious: (() -> Void)?
    var onFullscreen: (() -> Void)?
    var onSettings: (() -> Void)?
    var onNext: (() -> Void)?
    var onCaptions: (() -> Void)?
    var captionsOn = false
}

/// The picture with its controls, which appear on a tap and fade away again
/// while it plays: minimise, AirPlay, captions and settings along the top,
/// play and next in the middle, and the time, full screen and seek bar along
/// the bottom. A double tap on the right half jumps on, on the left half back.
/// Black in every theme, as films are.
struct PlayerBox: View {
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let id: String
    var actions = PlayerActions()
    var fullscreen = false
    var segments: [Segment] = []
    var seekSeconds = 10
    var caption: String?
    var chapters: [Chapter] = []
    var replays: [Float] = []
    /// The moments viewers replay most, in seconds, for the jump button.
    var mostReplayed: [Double] = []
    /// Just the picture, with no controls or gestures, for the mini player and picture in picture.
    var bare = false
    /// Crop the picture to fill the frame, as the small mini player does.
    var fill = false
    @State private var controls = true
    @State private var width: CGFloat = 1
    @State private var height: CGFloat = 1
    /// In full screen, what a vertical swipe is changing and its level now, for the marker.
    @State private var level: (kind: String, value: Double)?
    @State private var swipe: (kind: String, start: Double)?
    /// The last jump in seconds, and a count that changes on every one so the marker shows again.
    @State private var jump: (seconds: Int, count: Int) = (0, 0)
    /// While a finger holds the picture it plays at twice the speed; this is the speed to go back to.
    @State private var hurried: Float?

    var body: some View {
        let mine = playback.id == id
        ZStack {
            Color.black
            // Always the same picture, so it never goes black as the player changes form.
            VideoSurface(player: playback.player, fill: fill, main: true)
            if bare {
                if !mine || playback.loading { ProgressView().tint(colors.accent) }
            } else {
            if let caption {
                VStack {
                    Spacer()
                    Text(caption)
                        .font(fullscreen ? TextStyle.title : TextStyle.label)
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Color.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 6))
                        .padding(.bottom, controls ? 56 : 16)
                        .padding(.horizontal, 24)
                }
            }
            if mine, let problem = playback.problem {
                VStack(spacing: 12) {
                    Text(problem).font(TextStyle.body).foregroundStyle(.white).multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { playback.retry() }
                }
                .padding(24)
            } else if !mine || playback.loading {
                ProgressView().tint(colors.accent).scaleEffect(1.4)
            }
            if hurried != nil {
                Text("2×  ▸▸")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.55), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 16)
                    .transition(.opacity)
            }
            if jump.seconds != 0 {
                Text(jump.seconds < 0 ? "« \(-jump.seconds) s" : "\(jump.seconds) s »")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.55), in: Capsule())
                    .frame(maxWidth: .infinity, alignment: jump.seconds < 0 ? .leading : .trailing)
                    .padding(.horizontal, 32)
                    .transition(.opacity)
            }
            if controls && !(mine && playback.problem != nil) {
                controlsLayer(mine).transition(.opacity)
            }
            }
        }
        .contentShape(Rectangle())
        .overlay(alignment: .top) {
            if let level {
                Text("\(level.kind) \(Int(level.value * 100))%")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.6), in: Capsule())
                    .padding(.top, 24)
            }
        }
        .background(GeometryReader { geometry in
            Color.clear
                .onAppear {
                    width = geometry.size.width
                    height = geometry.size.height
                }
                .onChange(of: geometry.size) { _, now in
                    width = now.width
                    height = now.height
                }
        })
        .simultaneousGesture(fullscreen && !bare ? adjusting : nil)
        // Holding the picture plays at twice the speed until it is let go.
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.45)
                .sequenced(before: DragGesture(minimumDistance: 0))
                .onChanged { value in
                    guard case .second(true, _) = value, hurried == nil, mine, !playback.live else { return }
                    hurried = playback.speed
                    playback.setSpeed(2)
                    withAnimation(.easeOut(duration: 0.2)) { controls = false }
                }
                .onEnded { _ in
                    guard let before = hurried else { return }
                    playback.setSpeed(before)
                    hurried = nil
                },
            including: bare ? .subviews : .all
        )
        .gesture(
            SpatialTapGesture(count: 2)
                .onEnded { tap in skip(tap.location.x < width / 2 ? -seekSeconds : seekSeconds) }
                .exclusively(before: TapGesture().onEnded { withAnimation(.easeOut(duration: 0.2)) { controls.toggle() } }),
            including: bare ? .subviews : .all
        )
        .task(id: "\(controls)|\(playback.playing)") {
            guard controls && playback.playing else { return }
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.3)) { controls = false } }
        }
        .task(id: jump.count) {
            guard jump.seconds != 0 else { return }
            try? await Task.sleep(for: .milliseconds(650))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.25)) { jump.seconds = 0 } }
        }
    }

    /// In full screen: the left half sets the brightness and the right half the
    /// volume; a swipe down from the top leaves full screen.
    private var adjusting: some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { drag in
                if swipe == nil {
                    let kind = drag.startLocation.y < height * 0.25 ? "leave" : (drag.startLocation.x < width / 2 ? "Brightness" : "Volume")
                    swipe = (kind, kind == "Brightness" ? Double(UIScreen.main.brightness) : SystemVolume.shared.level)
                }
                guard let swipe, swipe.kind != "leave" else { return }
                let value = min(max(swipe.start - drag.translation.height / max(height, 1), 0), 1)
                if swipe.kind == "Brightness" {
                    UIScreen.main.brightness = CGFloat(value)
                } else {
                    SystemVolume.shared.set(value)
                }
                level = (swipe.kind, value)
            }
            .onEnded { drag in
                if swipe?.kind == "leave", drag.translation.height > 64 { actions.onFullscreen?() }
                swipe = nil
                level = nil
            }
    }

    private func controlsLayer(_ mine: Bool) -> some View {
        ZStack {
            Color.black.opacity(0.38)
            VStack {
                HStack(spacing: 0) {
                    if let minimize = actions.onMinimize { glyph("chevron.down", "Minimise", minimize) }
                    Spacer()
                    AirPlayButton().frame(width: 44, height: 44)
                    if let captions = actions.onCaptions { glyph("captions.bubble", actions.captionsOn ? "Captions off" : "Captions on", captions, on: actions.captionsOn) }
                    if let settings = actions.onSettings { glyph("gearshape", "Settings", settings) }
                }
                Spacer()
                HStack(spacing: 4) {
                    if mine && playback.live {
                        LivePill()
                    } else {
                        let now = durationText(Int64(mine ? playback.position : 0))
                        let chapter = chapters.last { Double($0.startMs) / 1000 <= playback.position }?.title
                        Text((mine && playback.duration > 0 ? "\(now) / \(durationText(Int64(playback.duration)))" : now) + (chapter.map { "  ·  \($0)" } ?? ""))
                            .font(TextStyle.label)
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    Spacer()
                    // The next moment viewers replay most, a tap away.
                    if mine, !playback.live, let peak = mostReplayed.first(where: { $0 > playback.position + 5 }) {
                        Button { playback.seek(to: peak - 2) } label: {
                            Text("Most replayed ▸")
                                .font(Typeface.sans(12, weight: 600))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(Color.white.opacity(0.16), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    if let full = actions.onFullscreen {
                        glyph(fullscreen ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right", fullscreen ? "Leave full screen" : "Full screen", full)
                    }
                }
                .padding(.leading, 14)
                if mine && playback.live {
                    Spacer().frame(height: 12)
                } else {
                    SeekBar(position: mine ? playback.position : 0, duration: mine ? playback.duration : 0, segments: segments, chapters: chapters, replays: replays) { playback.seek(to: $0) }
                }
            }
            .padding(.top, 4)
            HStack(spacing: 28) {
                if let previous = actions.onPrevious {
                    Button(action: previous) {
                        SwiftUI.Image(systemName: "backward.end.fill")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.45), in: Circle())
                    }
                    .accessibilityLabel("Previous")
                }
                if mine && !playback.loading {
                    Button { playback.toggle() } label: {
                        SwiftUI.Image(systemName: playback.playing ? "pause.fill" : "play.fill")
                            .font(.system(size: 28, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 64, height: 64)
                            .background(Color.black.opacity(0.45), in: Circle())
                    }
                    .accessibilityLabel(playback.playing ? "Pause" : "Play")
                }
                if let next = actions.onNext {
                    Button(action: next) {
                        SwiftUI.Image(systemName: "forward.end.fill")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.45), in: Circle())
                    }
                    .accessibilityLabel("Next video")
                }
            }
        }
    }

    private func glyph(_ symbol: String, _ label: String, _ action: @escaping () -> Void, on: Bool = false) -> some View {
        Button(action: action) {
            SwiftUI.Image(systemName: symbol)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(on ? colors.accent : .white)
                .frame(width: 44, height: 44)
        }
        .accessibilityLabel(label)
    }

    private func skip(_ seconds: Int) {
        guard playback.id == id, playback.duration > 0 else { return }
        playback.seek(to: min(max(playback.position + Double(seconds), 0), playback.duration))
        withAnimation(.easeOut(duration: 0.15)) { jump = (seconds, jump.count + 1) }
    }
}

/// The system's own AirPlay picker, for sending the video to a TV or speaker.
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = .white
        picker.prioritizesVideoDevices = true
        return picker
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}

/// Where the video is: a slim bar that thickens under the finger, with the
/// parts viewers marked to skip. Tap anywhere on it to jump there, or drag.
struct SeekBar: View {
    @Environment(\.colors) private var colors
    let position: Double
    let duration: Double
    var segments: [Segment] = []
    var chapters: [Chapter] = []
    /// How much each stretch is replayed, drawn as a soft hill over the bar.
    var replays: [Float] = []
    let onSeek: (Double) -> Void
    @State private var dragging: Double?

    var body: some View {
        let shown = min(max(dragging ?? (duration > 0 ? position / duration : 0), 0), 1)
        let thick: CGFloat = dragging == nil ? 4 : 6
        let dot: CGFloat = dragging == nil ? 12 : 18
        GeometryReader { geometry in
            let width = geometry.size.width
            ZStack(alignment: .leading) {
                // How much each part is watched again: faint at rest, clearer while dragging.
                if replays.count > 1 {
                    ReplayHill(replays: replays)
                        .fill(Color.white.opacity(dragging == nil ? 0.12 : 0.32))
                        .frame(width: width, height: 22)
                        .offset(y: -(thick / 2 + 13))
                }
                Capsule().fill(Color.white.opacity(0.25)).frame(height: thick)
                ForEach(Array(segments.enumerated()), id: \.offset) { _, part in
                    let start = duration > 0 ? Double(part.startMs) / 1000 / duration : 0
                    let end = duration > 0 ? Double(part.endMs) / 1000 / duration : 0
                    Rectangle()
                        .fill(Color(hex: 0xE8C547))
                        .frame(width: max(width * (end - start), 2), height: thick)
                        .offset(x: width * start)
                }
                Capsule().fill(colors.accent).frame(width: width * shown, height: thick)
                // A small gap where one chapter ends and the next begins.
                ForEach(Array(chapters.dropFirst().enumerated()), id: \.offset) { _, chapter in
                    Rectangle().fill(Color.black).frame(width: 2, height: thick)
                        .offset(x: width * (duration > 0 ? Double(chapter.startMs) / 1000 / duration : 0) - 1)
                }
                Circle().fill(colors.accent).frame(width: dot, height: dot).offset(x: width * shown - dot / 2)
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { drag in dragging = min(max(drag.location.x / max(width, 1), 0), 1) }
                    .onEnded { drag in
                        if duration > 0 { onSeek(min(max(drag.location.x / max(width, 1), 0), 1) * duration) }
                        dragging = nil
                    }
            )
        }
        .frame(height: 28)
        .padding(.horizontal, 14)
        .animation(.easeOut(duration: 0.15), value: dragging == nil)
    }
}

/// The video's chapters, sideways, each with its picture, name and start; a tap jumps there.
struct ChaptersRow: View {
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let chapters: [Chapter]

    var body: some View {
        let current = chapters.last { Double($0.startMs) / 1000 <= playback.position }
        VStack(alignment: .leading, spacing: 8) {
            Text("Chapters").font(TextStyle.title).foregroundStyle(colors.text)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(Array(chapters.enumerated()), id: \.offset) { _, chapter in
                        let now = chapter == current
                        Button { playback.seek(to: Double(chapter.startMs) / 1000) } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Thumbnail(url: chapter.picture.flatMap { URL(string: $0) }, corner: durationText(chapter.startMs / 1000), radius: Corners.small)
                                    .frame(width: 150, height: 150 * 9 / 16)
                                Text(chapter.title).font(TextStyle.label).foregroundStyle(now ? colors.accent : colors.text).lineLimit(2)
                                    .multilineTextAlignment(.leading)
                                    .padding(.horizontal, 8)
                            }
                            .frame(width: 150, alignment: .leading)
                            .padding(.bottom, 8)
                            .background(now ? colors.accent.opacity(0.16) : colors.surface, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                        }
                        .buttonStyle(PressStyle())
                    }
                }
            }
        }
    }
}

/// The system volume, set through the system's own volume control, the only way an app may change it.
@MainActor
final class SystemVolume {
    static let shared = SystemVolume()
    private let control = MPVolumeView(frame: CGRect(x: -1000, y: -1000, width: 1, height: 1))

    var level: Double { Double(AVAudioSession.sharedInstance().outputVolume) }

    func set(_ value: Double) {
        // The control works only while it is in a window, so it sits off screen in one.
        if control.superview == nil,
           let window = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first {
            window.addSubview(control)
        }
        let slider = control.subviews.compactMap { $0 as? UISlider }.first
        slider?.value = Float(value)
    }
}

/// Marks a broadcast that is live now, where the time would be.
struct LivePill: View {
    var body: some View {
        HStack(spacing: 5) {
            Circle().fill(.white).frame(width: 6, height: 6)
            Text("LIVE").font(Typeface.sans(12, weight: 700)).foregroundStyle(.white)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .background(Color(hex: 0xE53935), in: Capsule())
    }
}

/// A hill whose height at each point is how much that part of the video is replayed.
struct ReplayHill: Shape {
    let replays: [Float]

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        for (index, intensity) in replays.enumerated() {
            let x = rect.width * (CGFloat(index) + 0.5) / CGFloat(replays.count)
            path.addLine(to: CGPoint(x: x, y: rect.maxY - CGFloat(intensity) * rect.height))
        }
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}
