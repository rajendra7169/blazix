import BlazixCore
import SwiftUI
import UIKit

/// The height of the mini player, and the room it takes above the tabs with its margins.
let miniHeight: CGFloat = 64
let miniRoom: CGFloat = miniHeight + 12

/// The player over the whole app. Open, it fills the screen with the video and
/// its page; dragged down by the video, it follows the finger into the mini
/// player over the tabs; the mini player dragged up or tapped opens it again.
/// Swiping up on the open video goes full screen, swiping down comes back.
struct PlayerOverlay: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    /// How tall the tabs are, so the mini player sits above them.
    let bottomInset: CGFloat

    @State private var settings = false
    @State private var segments: [Segment] = []
    @State private var skipped: Set<Int64> = []
    @State private var lines: [CaptionLine] = []
    @State private var noted: (id: String, seconds: Int64) = ("", -1)
    @State private var dragStart: CGFloat?
    @State private var pulled: CGFloat = 0
    @State private var toast: String?
    /// Seconds before autoplay starts the next video, while it counts down.
    @State private var countdown: Int?
    @State private var counting: Task<Void, Never>?

    var body: some View {
        if let video = sheet.video {
            content(video)
                .task(id: video.id) { await open(video) }
                .onChange(of: sheet.expanded) { _, now in
                    withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) { sheet.collapse = now ? 0 : 1 }
                }
                .onChange(of: sheet.fullscreen) { _, now in turn(now) }
                .onChange(of: playback.ended) { _, ended in if ended { atEnd(video) } else { stopCountdown() } }
                .onChange(of: playback.position) { _, seconds in tick(video, seconds) }
                .task(id: sheet.sleepStarts) {
                    guard let minutes = sheet.sleep.minutes else { return }
                    try? await Task.sleep(for: .seconds(Double(minutes) * 60))
                    if !Task.isCancelled {
                        playback.pause()
                        sheet.slept()
                    }
                }
                .task(id: "\(video.id)|\(sheet.captions)") {
                    lines = sheet.captions ? (((try? await Services.engine.captions.linesFor(id: video.id, language: "en")) ?? nil) ?? []) : []
                }
                .sheet(isPresented: $settings) { PlayerSettingsSheet() }
        }
    }

    @ViewBuilder private func content(_ video: VideoData) -> some View {
        let actions = PlayerActions(
            onMinimize: { sheet.minimize() },
            onFullscreen: { sheet.fullscreen.toggle() },
            onSettings: { settings = true },
            onNext: sheet.next.map { _ in { sheet.advance() } },
            onCaptions: { sheet.captions.toggle() },
            captionsOn: sheet.captions
        )
        let caption = lines.last { Double($0.startMs) / 1000 <= playback.position && playback.position < Double($0.startMs + $0.durationMs) / 1000 }?.text
        if sheet.fullscreen {
            ZStack {
                Color.black.ignoresSafeArea()
                PlayerBox(id: video.id, actions: actions, fullscreen: true, segments: segments, seekSeconds: Int(prefs.current.seekSeconds), caption: caption, chapters: sheet.chapters, replays: sheet.replays, mostReplayed: sheet.mostReplayed)
                    .overlay { upNextCard(compact: false) }
                    .aspectRatio(16 / 9, contentMode: .fit)
            }
            .gesture(DragGesture(minimumDistance: 30).onEnded { drag in if drag.translation.height > 64 { sheet.fullscreen = false } })
            .statusBarHidden()
        } else {
            GeometryReader { geometry in
                card(video, geometry, actions, caption)
            }
            .ignoresSafeArea(edges: .top)
            .overlay(alignment: .bottom) {
                if let toast {
                    Text(toast)
                        .font(TextStyle.label)
                        .foregroundStyle(colors.text)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(colors.raised, in: Capsule())
                        .padding(.bottom, bottomInset + miniRoom + 8)
                        .transition(.opacity)
                }
            }
        }
    }

    private func card(_ video: VideoData, _ geometry: GeometryProxy, _ actions: PlayerActions, _ caption: String?) -> some View {
        let p = sheet.collapse
        let top = geometry.safeAreaInsets.top
        let width = geometry.size.width
        let miniTop = geometry.size.height - bottomInset - miniHeight - 6
        let videoHeight = lerp(top + width * 9 / 16, miniHeight, p)
        let videoWidth = lerp(width, miniHeight * 16 / 9, p)
        let margin = lerp(0, 8, p)
        return ZStack(alignment: .top) {
            if p < 0.999 {
                colors.ground.opacity(Double(1 - p)).ignoresSafeArea()
            }
            VStack(spacing: 0) {
                ZStack(alignment: .topLeading) {
                    Group {
                        if p < 0.5 {
                            PlayerBox(id: video.id, actions: actions, segments: segments, seekSeconds: Int(prefs.current.seekSeconds), caption: caption, chapters: sheet.chapters, replays: sheet.replays, mostReplayed: sheet.mostReplayed)
                                .overlay { upNextCard(compact: true) }
                        } else {
                            VideoSurface(player: playback.player, fill: true)
                        }
                    }
                    .frame(width: videoWidth, height: videoHeight - lerp(top, 0, p))
                    .background(Color.black)
                    .padding(.top, lerp(top, 0, p))
                    if p > 0.5 {
                        miniControls(video)
                            .padding(.leading, miniHeight * 16 / 9)
                            .opacity(Double((p - 0.5) * 2))
                    }
                }
                .frame(width: width - margin * 2, height: videoHeight, alignment: .topLeading)
                .gesture(drag(range: miniTop))
                if p < 0.999 {
                    WatchPage(video: video)
                        .opacity(Double(max(0, 1 - p * 2)))
                        .frame(height: max(0, geometry.size.height - videoHeight - lerp(0, miniTop, p)))
                }
                if p > 0.5 && playback.duration > 0 {
                    GeometryReader { bar in
                        ZStack(alignment: .leading) {
                            Rectangle().fill(colors.line)
                            Rectangle().fill(colors.accent).frame(width: bar.size.width * min(max(playback.position / playback.duration, 0), 1))
                        }
                    }
                    .frame(height: 2)
                }
            }
            .background(p > 0.5 ? colors.raised : colors.ground)
            .clipShape(RoundedRectangle(cornerRadius: p > 0.01 ? Corners.card : 0, style: .continuous))
            .padding(.horizontal, margin)
            .offset(y: lerp(0, miniTop, p))
        }
    }

    private func miniControls(_ video: VideoData) -> some View {
        HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 2) {
                Text(playback.title ?? video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                if let channel = playback.channelName ?? video.channel {
                    Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
            }
            .padding(.horizontal, 12)
            Spacer(minLength: 0)
            Button { playback.toggle() } label: {
                SwiftUI.Image(systemName: playback.playing ? "pause.fill" : "play.fill")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(colors.text)
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel(playback.playing ? "Pause" : "Play")
            Button {
                playback.stop()
                sheet.close()
            } label: {
                SwiftUI.Image(systemName: "xmark")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(colors.muted)
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Close")
        }
        .frame(height: miniHeight)
        .contentShape(Rectangle())
        .onTapGesture { sheet.expand() }
    }

    /// Follows the finger between the full page and the mini player; a swipe up on the open video goes full screen.
    private func drag(range: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 10)
            .onChanged { drag in
                let start = dragStart ?? sheet.collapse
                if dragStart == nil { dragStart = start }
                pulled = drag.translation.height
                sheet.collapse = min(max(start + drag.translation.height / max(range, 1), 0), 1)
            }
            .onEnded { drag in
                let wasOpen = (dragStart ?? 1) < 0.02
                dragStart = nil
                let velocity = drag.predictedEndTranslation.height - drag.translation.height
                if wasOpen && pulled < -48 {
                    sheet.fullscreen = true
                } else if velocity > 200 || (abs(velocity) <= 200 && sheet.collapse > 0.5) {
                    sheet.minimize()
                } else {
                    sheet.expand()
                }
                withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) { sheet.collapse = sheet.expanded ? 0 : 1 }
            }
    }

    // MARK: Playing

    /// A new video starts where the person stopped last time, unless they asked not to.
    private func open(_ video: VideoData) async {
        stopCountdown()
        let prefs = prefs.current
        let before = library.state.history.first { $0.id == video.id }
        if !prefs.pauseHistory, let item = video.item {
            library.store.watched(video: SavedVideo.Companion.shared.from(video: item), positionSeconds: nil)
        }
        sheet.captions = prefs.captions
        playback.setLooping(false)
        // A link that names a moment starts there; otherwise where the person stopped, if they want that.
        let asked = sheet.startAt
        sheet.startAt = nil
        let start = asked ?? (prefs.resume ? (before.map { $0.isUnfinished ? Double($0.positionSeconds) : 0 } ?? 0) : 0)
        playback.load(video.id, start: start)
        playback.setMuted(false)
        playback.setSpeed(prefs.speed)
        skipped = []
        segments = prefs.skipSponsors
            ? (((try? await Services.engine.community.segments(videoId: video.id, categories: prefs.sponsorCategories)) ?? nil) ?? [])
            : []
    }

    /// Notes where the person is every few seconds, and skips the marked parts once each.
    private func tick(_ video: VideoData, _ seconds: Double) {
        guard playback.id == video.id else { return }
        if playback.duration > 0, !prefs.current.pauseHistory {
            let whole = Int64(seconds)
            if noted.id != video.id || abs(whole - noted.seconds) >= 5 {
                noted = (video.id, whole)
                library.store.progress(id: video.id, positionSeconds: whole, lengthSeconds: Int64(playback.duration))
            }
        }
        let now = Int64(seconds * 1000)
        if let part = segments.first(where: { !skipped.contains($0.startMs) && now >= $0.startMs && now < $0.endMs - 500 }) {
            skipped.insert(part.startMs)
            playback.seek(to: Double(part.endMs) / 1000)
            withAnimation { toast = part.category == "sponsor" ? "Skipped a sponsor" : "Skipped \(part.category.replacingOccurrences(of: "_", with: " "))" }
            Task {
                try? await Task.sleep(for: .seconds(2.5))
                withAnimation { toast = nil }
            }
        }
    }

    /// When it ends: the sleep timer may say stop; otherwise autoplay counts down to what
    /// plays next, which the person can start at once or cancel.
    private func atEnd(_ video: VideoData) {
        guard playback.id == video.id, !sheet.looping else { return }
        if sheet.sleep.atEnd {
            sheet.slept()
        } else if prefs.current.autoplay, sheet.next != nil {
            counting?.cancel()
            counting = Task { @MainActor in
                for left in stride(from: 5, through: 1, by: -1) {
                    countdown = left
                    try? await Task.sleep(for: .seconds(1))
                    if Task.isCancelled { return }
                }
                countdown = nil
                sheet.advance()
            }
        }
    }

    private func stopCountdown() {
        counting?.cancel()
        counting = nil
        countdown = nil
    }

    /// The next video over the finished one: what it is, how soon it starts, and the choice to start or stay.
    @ViewBuilder private func upNextCard(compact: Bool) -> some View {
        if let left = countdown, let next = sheet.next {
            ZStack {
                Color.black.opacity(0.72)
                VStack(spacing: compact ? 6 : 12) {
                    Text("Up next in \(left)").font(TextStyle.label).foregroundStyle(.white.opacity(0.8))
                    if !compact {
                        Thumbnail(url: next.picture, corner: next.corner).frame(width: 220).aspectRatio(16 / 9, contentMode: .fit)
                    }
                    Text(next.title)
                        .font(TextStyle.title)
                        .foregroundStyle(.white)
                        .lineLimit(2)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: 420)
                    HStack(spacing: 12) {
                        Button { stopCountdown() } label: {
                            Text("Cancel").font(TextStyle.label).foregroundStyle(.white)
                                .padding(.horizontal, 18).padding(.vertical, 10)
                                .background(Color.white.opacity(0.16), in: Capsule())
                        }
                        Button {
                            stopCountdown()
                            sheet.advance()
                        } label: {
                            PillLabel("Play now")
                        }
                    }
                    .buttonStyle(PressStyle())
                }
                .padding(.horizontal, 24)
            }
            .transition(.opacity)
        }
    }

    /// Full screen turns the phone sideways; leaving it turns it back.
    private func turn(_ fullscreen: Bool) {
        guard let scene = UIApplication.shared.connectedScenes.first as? UIWindowScene else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: fullscreen ? .landscapeRight : .portrait)) { _ in }
    }
}

func lerp(_ from: CGFloat, _ to: CGFloat, _ fraction: CGFloat) -> CGFloat { from + (to - from) * fraction }
