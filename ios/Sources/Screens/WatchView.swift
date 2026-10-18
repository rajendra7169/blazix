import BlazixCore
import SwiftUI

/// A video's page: the player, what the video is, the person's own actions on
/// it, its channel, its description and what to watch next. It picks up where
/// the person stopped last time, and remembers where they are as they watch.
struct WatchView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.tabShowing) private var showing
    let video: VideoData

    @State private var page: Loadable<VideoPage> = .loading
    @State private var describing = false
    @State private var noted: Int64 = -1
    @State private var saving = false
    @StateObject private var related = PagedModel(
        first: { nil },
        more: { next in (try? await Services.engine.videos.moreRelated(next: next)) ?? nil }
    )

    var body: some View {
        VStack(spacing: 0) {
            PlayerBox(id: video.id).aspectRatio(16 / 9, contentMode: .fit)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    details
                    actions
                    channel
                    if let text = page.value?.description_, !text.isEmpty {
                        Text(text)
                            .font(TextStyle.body)
                            .foregroundStyle(colors.muted)
                            .lineLimit(describing ? nil : 3)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                            .onTapGesture { withAnimation(.easeOut(duration: 0.25)) { describing.toggle() } }
                    }
                    SectionHeader(title: "Up next")
                    switch page {
                    case .loading: FeedSkeleton(count: 2)
                    case .failed: ProblemView { Task { await loadPage() } }
                    case .ready: PagedFeed(model: related)
                    }
                }
                .padding(20)
            }
        }
        .background(colors.ground)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $saving) {
            if let saved { SaveSheet(video: saved) }
        }
        .task { await start() }
        .onChange(of: showing) { _, now in
            if now { resume() } else { leave() }
        }
        .onChange(of: playback.position) { _, seconds in note(seconds) }
        .onDisappear { leave() }
    }

    private var details: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(page.value?.title ?? video.title).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(3)
            Text(page.value.map { [$0.viewsText, $0.relativeDateText].compactMap { $0 }.joined(separator: " · ") } ?? video.meta)
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
        }
    }

    private var actions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                let liked = library.state.isLiked(id: video.id)
                ActionPill(symbol: liked ? "heart.fill" : "heart", label: liked ? "Liked" : (page.value?.likesText ?? "Like"), on: liked) {
                    saved.map { library.store.toggleLike(video: $0) }
                }
                let kept = library.state.isInWatchLater(id: video.id) || library.state.myPlaylists.contains { $0.has(videoId: video.id) }
                ActionPill(symbol: kept ? "bookmark.fill" : "bookmark", label: kept ? "Saved" : "Save", on: kept) {
                    saving = true
                }
                ActionPill(symbol: "arrow.down.to.line", label: "Download soon", enabled: false) {}
            }
        }
    }

    @ViewBuilder private var channel: some View {
        if let owner = page.value?.channel {
            let followed = library.state.isSubscribed(channelId: owner.id)
            Button { open(.channel(id: owner.id, name: owner.name)) } label: {
                ChannelRow(name: owner.name, detail: owner.subscribersText ?? "", picture: owner.thumbnails.first.flatMap { URL(string: $0.url) }) {
                    Chip(label: followed ? "Following" : "Follow", selected: followed) {
                        library.store.toggleSubscription(channel: SavedChannel(id: owner.id, name: owner.name, picture: owner.thumbnails.first?.url, at: 0))
                    }
                }
            }
            .buttonStyle(PressStyle(pressed: 0.98))
        } else if case .loading = page {
            Shimmer().frame(height: 84).clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
    }

    private var saved: SavedVideo? {
        video.item.map { SavedVideo.Companion.shared.from(video: $0) }
    }

    private func start() async {
        if let saved { library.store.watched(video: saved, positionSeconds: nil) }
        resume()
        if page.value == nil { await loadPage() }
    }

    private func resume() {
        let before = library.state.history.first { $0.id == video.id }
        let start = before.map { $0.isUnfinished ? Double($0.positionSeconds) : 0 } ?? 0
        playback.load(video.id, start: start)
    }

    private func loadPage() async {
        page = .loading
        if let found = (try? await Services.engine.videoPage(id: video.id)) ?? nil {
            related.seed(found.related)
            page = .ready(found)
        } else {
            page = .failed
        }
    }

    /// Notes where the person is every few seconds.
    private func note(_ seconds: Double) {
        guard playback.id == video.id, playback.duration > 0 else { return }
        let whole = Int64(seconds)
        if abs(whole - noted) >= 5 {
            noted = whole
            library.store.progress(id: video.id, positionSeconds: whole, lengthSeconds: Int64(playback.duration))
        }
    }

    private func leave() {
        guard playback.id == video.id else { return }
        library.store.progress(id: video.id, positionSeconds: Int64(playback.position), lengthSeconds: Int64(playback.duration))
        playback.pause()
    }
}

/// The player on a video's page: the picture, and controls that appear on a
/// tap and fade away again while it plays. A double tap on the right half
/// jumps ten seconds on, on the left half ten seconds back. Black in every
/// theme, as films are.
struct PlayerBox: View {
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let id: String
    @State private var controls = true
    @State private var width: CGFloat = 1
    /// The last jump in seconds, and a count that changes on every one so the marker shows again.
    @State private var jump: (seconds: Int, count: Int) = (0, 0)

    var body: some View {
        let mine = playback.id == id
        ZStack {
            Color.black
            VideoSurface(player: playback.player)
            if mine, let problem = playback.problem {
                VStack(spacing: 12) {
                    Text(problem).font(TextStyle.body).foregroundStyle(.white).multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { playback.retry() }
                }
                .padding(24)
            } else if !mine || playback.loading {
                ProgressView().tint(colors.accent).scaleEffect(1.4)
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
                ZStack {
                    Color.black.opacity(0.38)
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
                    VStack {
                        Spacer()
                        SeekBar(position: mine ? playback.position : 0, duration: mine ? playback.duration : 0) { playback.seek(to: $0) }
                    }
                }
                .transition(.opacity)
            }
        }
        .contentShape(Rectangle())
        .background(GeometryReader { geometry in
            Color.clear
                .onAppear { width = geometry.size.width }
                .onChange(of: geometry.size.width) { _, now in width = now }
        })
        .gesture(
            SpatialTapGesture(count: 2)
                .onEnded { tap in skip(tap.location.x < width / 2 ? -10 : 10) }
                .exclusively(before: TapGesture().onEnded { withAnimation(.easeOut(duration: 0.2)) { controls.toggle() } })
        )
        .task(id: jump.count) {
            guard jump.seconds != 0 else { return }
            try? await Task.sleep(for: .milliseconds(650))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.25)) { jump.seconds = 0 } }
        }
        .task(id: "\(controls)|\(playback.playing)") {
            guard controls && playback.playing else { return }
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.3)) { controls = false } }
        }
    }
}

extension PlayerBox {
    private func skip(_ seconds: Int) {
        guard playback.id == id, playback.duration > 0 else { return }
        playback.seek(to: min(max(playback.position + Double(seconds), 0), playback.duration))
        withAnimation(.easeOut(duration: 0.15)) { jump = (seconds, jump.count + 1) }
    }
}

/// Where the video is: a slim bar that thickens under the finger. Tap anywhere
/// on it to jump there, or drag.
struct SeekBar: View {
    @Environment(\.colors) private var colors
    let position: Double
    let duration: Double
    let onSeek: (Double) -> Void
    @State private var dragging: Double?

    var body: some View {
        let shown = min(max(dragging ?? (duration > 0 ? position / duration : 0), 0), 1)
        let thick: CGFloat = dragging == nil ? 4 : 6
        let dot: CGFloat = dragging == nil ? 12 : 18
        VStack(spacing: 2) {
            let now = durationText(Int64(shown * duration))
            Text(duration > 0 ? "\(now) / \(durationText(Int64(duration)))" : now)
                .font(TextStyle.label)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
            GeometryReader { geometry in
                let width = geometry.size.width
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.white.opacity(0.25)).frame(height: thick)
                    Capsule().fill(colors.accent).frame(width: width * shown, height: thick)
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
        }
        .padding(.horizontal, 14)
        .animation(.easeOut(duration: 0.15), value: dragging == nil)
    }
}
