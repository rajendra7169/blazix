import BlazixCore
import SwiftUI
import UIKit

/// The height of the mini player, and the room it takes above the tabs with its margins.
let miniHeight: CGFloat = 64
let miniRoom: CGFloat = miniHeight + 12

/// The player over the whole app. Open, it fills the screen with the video and
/// its page; dragged down by the video, it follows the finger into the mini
/// player, a floating window or a bar over the tabs as the settings say; the mini
/// player tapped opens it again. Swiping up on the open video goes full screen,
/// swiping down comes back.
struct PlayerOverlay: View {
    @Environment(\.appearance) private var appearance
    // Not the playback clock: what shows the time observes it itself (the player box, the small player's
    // line, the watch below), so the whole player, the video's page with it, isn't made again four times a
    // second while a video plays, which made lists scrolled under the small player stutter.
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    /// How tall the tabs are, so the mini player sits above them.
    let bottomInset: CGFloat

    @State private var settings = false
    /// In full screen: the video's page, for its channel and comments, and its comments, save and menu sheets.
    @State private var fullPage: VideoPage?
    @State private var fullComments: CommentListModel?
    @State private var fullCommentsOpen = false
    /// In full screen, a broadcast's live chat, which the comments button opens in place of the comments.
    @State private var fullChat: ChatFeedModel?
    @State private var fullChatOpen = false
    @State private var fullSaving = false
    @State private var fullMenu = false
    @State private var fullSharing = false
    /// The marked parts and the note of one just skipped, from the player's own skipper, which goes on in the background.
    @ObservedObject private var skip = SponsorSkip.shared
    @State private var lines: [CaptionLine] = []
    /// The small pictures for the seek bar, found once per video.
    @State private var storyboard: Storyboard?
    @State private var noted: (id: String, seconds: Int64) = ("", -1)
    @State private var dragStart: CGFloat?
    @State private var pulled: CGFloat = 0
    /// The drag under way is the seek bar's or sideways, so it doesn't pull the player.
    @State private var dragIgnored = false
    /// True while a pull is under way, set back by the system too when it is taken away.
    @GestureState private var pulling = false
    /// How far the floating window has been moved from where it rests.
    @State private var nudge: CGSize = .zero
    /// Seconds before autoplay starts the next video, while it counts down.
    @State private var countdown: Int?
    @State private var counting: Task<Void, Never>?
    /// Whether a practice loop has just gone back to its start this time round, and when.
    @State private var loopJumped = false
    @State private var loopJumpedAt = Date.distantPast

    var body: some View {
        if let video = sheet.video {
            content(video)
                .task(id: video.id) { await open(video) }
                // A channel given its own speed: its videos start there as soon as the video's channel is known,
                // which for a link opened from elsewhere is once its page has been read.
                .onChange(of: video.item?.channelId) { _, channel in channelSpeed(channel) }
                .task(id: video.id) { await fillUpNext(after: video) }
                // The lock screen, Control Center and headphones get the same Next and Previous as the player.
                .task(id: "\(sheet.next != nil)|\(playback.live)") {
                    let player = playback
                    let queue = sheet
                    player.setSkips(
                        next: queue.next == nil ? nil : { queue.advance() },
                        previous: player.live ? nil : { Self.goBack(player, queue) }
                    )
                }
                .onDisappear { playback.setSkips(next: nil, previous: nil) }
                // A TV keeps its own queue, so it plays on with the phone locked or away.
                .task(id: sheet.queue.map(\.id)) { playback.setQueue(sheet.queue.map(\.id)) }
                // On a TV, what plays may move on by itself, through the TV's queue, its own autoplay or its
                // remote: the player follows it there.
                .task(id: "\(playback.id ?? "")|\(playback.castTo ?? "")") { await follow() }
                // The song coming next is fetched ahead, whatever form the player is in, so songs follow without a gap.
                .task(id: sheet.next?.id) {
                    guard video.isSong, let coming = sheet.next?.id else { return }
                    playback.preload(coming)
                }
                .task(id: video.id) {
                    storyboard = nil
                    let found = (try? await Services.engine.captions.storyboard(id: video.id)) ?? nil
                    if !Task.isCancelled { storyboard = found }
                }
                // Settles into the full page or the small player each time either is asked for, and as the
                // player first shows, so a video opened always starts on its full page.
                .onChange(of: sheet.settles, initial: true) { _, _ in
                    withAnimation(.spring(response: 0.42, dampingFraction: 0.86)) { sheet.collapse = sheet.expanded ? 0 : 1 }
                }
                .onChange(of: playback.ended) { _, ended in if ended { atEnd(video) } else { stopCountdown() } }
                // The whole queue repeating with one song in it: that song starts again from the top.
                .onChange(of: sheet.startsOver) { _, _ in
                    playback.seek(to: 0)
                    playback.play()
                }
                // Autoplay turned off while it counts down: the next video waits.
                .onChange(of: prefs.current.autoplay) { _, on in if !on { stopCountdown() } }
                .background(PositionWatch { seconds in
                    tick(video, seconds)
                    practise(video, seconds)
                })
                .task(id: sheet.sleepStarts) {
                    guard let minutes = sheet.sleep.minutes else { return }
                    try? await Task.sleep(for: .seconds(max(Double(minutes) * 60 - Self.sleepFadeSeconds, 0)))
                    // The sound fades out over the last half minute instead of stopping all at once, and comes
                    // back at full loudness for the next play, or when the timer is changed or turned off.
                    let player = playback
                    defer { player.setFade(1) }
                    guard !Task.isCancelled else { return }
                    for step in 1...Self.sleepFadeSteps {
                        player.setFade(1 - Float(step) / Float(Self.sleepFadeSteps + 1))
                        try? await Task.sleep(for: .seconds(Self.sleepFadeSeconds / Double(Self.sleepFadeSteps)))
                        if Task.isCancelled { return }
                    }
                    player.pause()
                    sheet.slept()
                }
                // Captions, read once per video while they are on, in the language picked, set or the phone's.
                .task(id: "\(video.id)|\(sheet.captions)|\(sheet.captionsLanguage(prefs.current))") {
                    lines = []
                    guard sheet.captions else { return }
                    let language = sheet.captionsLanguage(prefs.current)
                    let found = await captionLines(id: video.id, language: language)
                    if !Task.isCancelled { lines = found }
                }
                .sheet(isPresented: $settings) { PlayerSettingsSheet() }
                // Full screen has the video's own buttons too: its page is read for them while it is open.
                .task(id: "\(video.id)|\(sheet.fullscreen)") {
                    guard sheet.fullscreen else { return }
                    if fullPage.map({ "\($0.id)" }) != video.id {
                        fullPage = nil
                        fullComments = nil
                        fullChat = nil
                        fullPage = (try? await Services.engine.videoPage(id: video.id)) ?? nil
                    }
                }
                .sheet(isPresented: $fullCommentsOpen) { if let fullComments { CommentsSheet(list: fullComments) } }
                .sheet(isPresented: $fullChatOpen) { if let fullChat { LiveChatSheet(feed: fullChat) } }
                .sheet(isPresented: $fullSaving) { if let item = video.item { SaveSheet(video: SavedVideo.Companion.shared.from(video: item)) } }
                // The share sheet opens once the menu has gone, so it isn't put away with it.
                .sheet(isPresented: $fullMenu, onDismiss: {
                    guard fullSharing else { return }
                    fullSharing = false
                    openShareSheet(for: "https://youtu.be/\(video.id)")
                }) {
                    ItemMenuSheet(video: video) {
                        fullSharing = true
                        fullMenu = false
                    }
                }
        }
    }

    @ViewBuilder private func content(_ video: VideoData) -> some View {
        let actions = PlayerActions(
            onMinimize: { sheet.minimize() },
            // Partway in, Previous starts the video again; at its start it goes back to the one before,
            // or, with none before, starts this one again. Always there, as people expect it to be.
            onPrevious: playback.live ? nil : { [playback, sheet] in Self.goBack(playback, sheet) },
            onFullscreen: { sheet.fullscreen.toggle() },
            onSettings: { settings = true },
            onNext: sheet.next.map { _ in { sheet.advance() } },
            onCaptions: { sheet.captions.toggle() },
            captionsOn: sheet.captions
        )
        GeometryReader { geometry in
            stage(video, geometry, actions)
        }
        // Full screen reaches every edge, beside the Dynamic Island and under the home bar too, as the
        // service's app does, so the picture and its fill and zoom go edge to edge; the buttons keep clear.
        .ignoresSafeArea(edges: sheet.fullscreen ? .all : .top)
        // A pull taken away, as by the system, leaves nothing set aside for the next one.
        .onChange(of: pulling) { _, now in if !now { dragIgnored = false } }
        .statusBarHidden(sheet.fullscreen)
        .overlay(alignment: .bottom) {
            if let category = skip.skipped {
                // The note says what was skipped, as the engine names each kind of marked part, with the way back
                // for a part worth watching after all.
                HStack(spacing: 0) {
                    Text("Skipped \(kindWords(category))")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.text)
                    Button { skip.undo() } label: {
                        Text("Undo")
                            .font(TextStyle.label)
                            .foregroundStyle(colors.accent)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressStyle())
                    .padding(.leading, 8)
                }
                .padding(.leading, 16)
                .padding(.trailing, 6)
                .padding(.vertical, 4)
                .background(colors.raised, in: Capsule())
                .padding(.bottom, bottomInset + miniRoom + 8)
                .transition(.opacity)
            }
        }
        // A kind that asks first: a button to skip it for as long as it plays, as the service's app offers for ads.
        .overlay(alignment: .bottomTrailing) {
            if let part = skip.offered {
                Button { skip.skipOffered() } label: {
                    Text("Skip \(offerWords(part.category)) ▸")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.onAccent)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 12)
                        .background(colors.accent, in: Capsule())
                }
                .buttonStyle(PressStyle())
                .padding(.trailing, 16)
                .padding(.bottom, bottomInset + miniRoom + 8)
                .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.2), value: skip.skipped)
        .animation(.easeOut(duration: 0.2), value: skip.offered?.startMs)
        // On-the-go mode, over everything, the tabs too; only the sound plays while it is open.
        .overlay {
            if sheet.onTheGo {
                OnTheGoView(video: video, onPrevious: actions.onPrevious, onNext: actions.onNext) {
                    withAnimation(.easeOut(duration: 0.2)) { sheet.onTheGo = false }
                }
                .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.2), value: sheet.onTheGo)
    }

    /// The player in whichever form it takes: the open page with the video on top, full
    /// screen, or put away as a floating window or a bar over the tabs. The video is one
    /// and the same throughout, only moved and resized, so it never goes black.
    private func stage(_ video: VideoData, _ geometry: GeometryProxy, _ actions: PlayerActions) -> some View {
        let p = sheet.collapse
        let whole = sheet.fullscreen
        let floating = prefs.current.miniPlayer == MiniPlayer.floating
        // The window's own insets as well, since the stage reaches under the status bar and the
        // Dynamic Island, so nothing rests beneath them on any iPhone.
        let insets = windowInsets()
        let top = max(geometry.safeAreaInsets.top, insets.top)
        let width = geometry.size.width
        let height = geometry.size.height
        let open = CGRect(x: 0, y: top, width: width, height: width * 9 / 16)
        let floatRect = floatSpot(width: width, height: height, top: top)
        let dockRect = CGRect(x: 8, y: height - bottomInset - miniHeight - 6, width: miniHeight * 16 / 9, height: miniHeight)
        let spot = whole ? CGRect(x: 0, y: 0, width: width, height: height) : lerp(open, floating ? floatRect : dockRect, p)
        let small = !whole && p > 0.5
        let moving = floating && !whole && p > 0.98
        let shift = moving ? nudge : .zero
        let corner: CGFloat = whole ? 0 : lerp(0, floating ? 14 : 8, p)
        return ZStack(alignment: .topLeading) {
            if whole {
                Color.black.ignoresSafeArea()
            } else if p < 0.999 {
                // Behind the open page the app fades out of view, and the page sinks away as the player is put away.
                colors.ground.opacity(Double(1 - p)).ignoresSafeArea()
                // A song has the music player instead, laid over everything below.
                if !video.isSong {
                    // Ambient mode: the video's colours glow softly around it, behind the player and the page's top.
                    if appearance.ambient {
                        AmbientGlow(id: video.id, storyboard: storyboard, playerBottom: open.maxY)
                            .opacity(Double(max(0, 1 - p * 2)))
                    }
                    // A page of its own for each video, so nothing of the one before stays on it.
                    WatchPage(video: video, ambient: appearance.ambient)
                        .id(video.id)
                        .frame(width: width, height: max(0, height - open.maxY))
                        .offset(y: open.maxY + p * max(0, height - open.maxY) * 0.3)
                        .opacity(Double(max(0, 1 - p * 2)))
                }
            }
            if !whole && !floating && p > 0.5 {
                dockBar(video)
                    .frame(width: width - 16, height: miniHeight)
                    .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                    .offset(x: 8, y: dockRect.minY)
                    .opacity(Double((p - 0.5) * 2))
                    .gesture(drag(range: height * 0.6))
            }
            // The video: the same one in every form.
            PlayerBox(
                clock: small ? PlaybackClock.still : PlaybackClock.shared,
                id: video.id, actions: actions, fullscreen: whole, segments: skip.segments(of: video.id) + loopSegment + momentSegments(video.id), seekSeconds: Int(prefs.current.seekSeconds),
                captions: lines, chapters: sheet.chapters, replays: sheet.replays, mostReplayed: sheet.mostReplayed,
                bare: small, fill: small, storyboard: storyboard, hideControls: countdown != nil,
                extras: whole ? fullscreenExtras(video) : nil,
                locked: sheet.locked && whole, onUnlock: { sheet.locked = false }, soundOnly: sheet.soundOnly
            )
            .overlay { if !small { upNextCard(compact: !whole) } }
            .overlay { if moving { floatControls } }
            .frame(width: spot.width, height: spot.height)
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
            // The floating window's shadow comes from its outline alone, behind it. Cast by the video itself it
            // was worked out again from the moving picture for every frame drawn, which made a list scrolled
            // under the window stutter.
            .background { if floating && small { WindowShadow(corner: corner) } }
            .offset(x: spot.minX + shift.width, y: spot.minY + shift.height)
            // Alongside the picture's own gestures, so a swipe on the open video is never lost: up goes full
            // screen, down puts the player away, as on Android and in the service's app. A tap still reaches
            // the picture, as the swipe needs the finger to move first, and a drag on the seek bar scrubs:
            // the swipe stands aside for it and for any mostly sideways movement.
            .simultaneousGesture(drag(range: height * 0.6), including: whole || moving ? .subviews : .all)
            .gesture(floatDrag(floatRect, width: width, height: height, top: top), including: moving ? .all : .subviews)
            .simultaneousGesture(TapGesture().onEnded { sheet.expand() }, including: small ? .all : .subviews)
            // A song shows as a music player over its video, which plays on underneath for the sound,
            // the mini player and picture in picture; pulled down, it fades and sinks as the page does,
            // gone from sight by halfway. It stays until the player is put away, as the video's page
            // does, so a pull that started on it isn't cut off before it is let go.
            if video.isSong && !whole && p < 0.999 {
                MusicPlayerPage(video: video, top: top, pull: drag(range: height * 0.6)) { settings = true }
                    .frame(width: width, height: height)
                    .offset(y: p * height * 0.3)
                    .opacity(Double(max(0, 1 - p * 2)))
            }
        }
    }

    /// Where the floating mini player rests: a corner, clear of the status bar, the Dynamic Island,
    /// the tabs and the home indicator.
    private func floatSpot(width: CGFloat, height: CGFloat, top: CGFloat) -> CGRect {
        let floatWidth = floatingWidth(width)
        let floatHeight = floatWidth * 9 / 16
        return CGRect(
            x: sheet.floatAtStart ? floatMargin : width - floatWidth - floatMargin,
            y: sheet.floatAtTop ? top + floatGap : height - floatBottom - floatHeight - floatGap,
            width: floatWidth,
            height: floatHeight
        )
    }

    /// The room the tabs take at the foot, or the home indicator's when the tabs are shorter.
    private var floatBottom: CGFloat { max(bottomInset, windowInsets().bottom) }

    /// Moves the floating window with the finger. Let go over the tabs or past an edge it
    /// goes away; anywhere else it glides to the nearest corner.
    private func floatDrag(_ rest: CGRect, width: CGFloat, height: CGFloat, top: CGFloat) -> some Gesture {
        // Far enough before it counts as a drag that a tap stays a tap.
        DragGesture(minimumDistance: 10)
            .onChanged { drag in nudge = drag.translation }
            .onEnded { drag in
                let here = CGPoint(x: rest.minX + drag.translation.width, y: rest.minY + drag.translation.height)
                let middle = CGPoint(x: here.x + rest.width / 2, y: here.y + rest.height / 2)
                if middle.y > height - bottomInset * 0.4 || middle.x < 0 || middle.x > width {
                    nudge = .zero
                    playback.stop()
                    sheet.close()
                    return
                }
                let atStart = middle.x < width / 2
                let atTop = middle.y < height / 2
                let target = CGPoint(
                    x: atStart ? floatMargin : width - rest.width - floatMargin,
                    y: atTop ? top + floatGap : height - floatBottom - rest.height - floatGap
                )
                var instant = Transaction()
                instant.disablesAnimations = true
                withTransaction(instant) {
                    sheet.floatAtStart = atStart
                    sheet.floatAtTop = atTop
                    nudge = CGSize(width: here.x - target.x, height: here.y - target.y)
                }
                withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { nudge = .zero }
            }
    }

    /// Play and close on the floating window, and how far the video has got along its foot.
    private var floatControls: some View {
        ZStack {
            // A tap anywhere on the window but its buttons opens the player, as on Android; a drag moves it.
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture { sheet.expand() }
                .accessibilityElement()
                .accessibilityLabel("Open the player")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { sheet.expand() }
            VStack {
                HStack {
                    Spacer()
                    Button {
                        playback.stop()
                        sheet.close()
                    } label: {
                        LineIcon(.close, size: 15)
                            .foregroundStyle(.white)
                            .frame(width: 28, height: 28)
                            .background(Color.black.opacity(0.55), in: Circle())
                    }
                    .accessibilityLabel("Close")
                }
                Spacer()
                HStack {
                    Button { playback.toggle() } label: {
                        LineIcon(playback.playing ? .pause : .play, size: 14)
                            .foregroundStyle(.white)
                            .frame(width: 28, height: 28)
                            .background(Color.black.opacity(0.55), in: Circle())
                    }
                    .accessibilityLabel(playback.playing ? "Pause" : "Play")
                    Spacer()
                }
            }
            .padding(6)
            if playback.duration > 0 {
                VStack {
                    Spacer()
                    PlayedLine(track: Color.white.opacity(0.3))
                }
            }
        }
    }

    /// The bar the mini player sits in over the tabs: room for the picture, the title, play and close.
    private func dockBar(_ video: VideoData) -> some View {
        ZStack(alignment: .bottom) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(playback.title ?? video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                    if let channel = playback.channelName ?? video.channel {
                        Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                }
                .padding(.horizontal, 12)
                Spacer(minLength: 0)
                IconButton(playback.playing ? .pause : .play, label: playback.playing ? "Pause" : "Play") { playback.toggle() }
                IconButton(.close, label: "Close", tint: colors.muted) {
                    playback.stop()
                    sheet.close()
                }
            }
            .padding(.leading, miniHeight * 16 / 9)
            if playback.duration > 0 { PlayedLine(track: colors.line) }
        }
        .contentShape(Rectangle())
        .onTapGesture { sheet.expand() }
    }

    /// Follows the finger between the full page and the mini player; a swipe up on the open video goes full screen.
    private func drag(range: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 10)
            .updating($pulling) { _, now, _ in now = true }
            .onChanged { drag in
                if dragStart == nil {
                    if dragIgnored { return }
                    // A finger scrubbing the seek bar, or moving mostly sideways, isn't pulling the player.
                    if SeekScrub.active || abs(drag.translation.width) > abs(drag.translation.height) {
                        dragIgnored = true
                        return
                    }
                }
                let start = dragStart ?? sheet.collapse
                if dragStart == nil { dragStart = start }
                pulled = drag.translation.height
                sheet.collapse = min(max(start + drag.translation.height / max(range, 1), 0), 1)
            }
            .onEnded { drag in
                guard !dragIgnored, dragStart != nil else {
                    dragIgnored = false
                    return
                }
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
        // From the store itself: the place noted last, which the library on screen may not show yet.
        let before = library.store.current.history.first { $0.id == video.id }
        if prefs.keepsHistory, let item = video.item {
            library.store.watched(video: SavedVideo.Companion.shared.from(video: item), positionSeconds: nil)
        }
        sheet.captions = prefs.captions
        // A video starts without repeating; a song repeats when the music player's repeat is on this song.
        playback.setLooping(sheet.looping)
        // A link that names a moment starts there; otherwise where the person stopped, if they want that.
        let asked = sheet.startAt
        sheet.startAt = nil
        let start = asked ?? (prefs.resume ? (before.map { $0.isUnfinished ? Double(Self.resumeAt($0, length: video.item?.lengthSeconds?.int64Value)) : 0 } ?? 0) : 0)
        playback.about(video.id, title: video.title, channel: video.channel)
        playback.load(video.id, start: start, loop: sheet.looping)
        playback.setMuted(false)
        playback.setSpeed(prefs.speed)
        channelSpeed(video.item?.channelId)
    }

    /// Plays at the speed the channel was given, when it was given one.
    private func channelSpeed(_ channel: String?) {
        guard let channel, let speed = prefs.current.channelSpeeds[channel] else { return }
        playback.setSpeed(speed.floatValue)
    }

    /// Opens the video the TV moved on to, from the queue or Up next when it is there, or else from its page.
    private func follow() async {
        guard playback.castTo != nil, let there = playback.id, let open = sheet.video, there != open.id else { return }
        if let known = (sheet.queue + sheet.upNext).first(where: { $0.id == there }) {
            return sheet.follow(known)
        }
        guard let page = (try? await Services.engine.videoPage(id: there)) ?? nil, !Task.isCancelled, playback.id == there else { return }
        let item = ItemVideo(
            id: page.id, title: page.title, channelName: page.channel?.name, channelId: page.channel?.id, lengthSeconds: nil,
            viewsText: page.viewsText, publishedText: page.relativeDateText, thumbnails: [], isLive: false, isShort: false, badges: [],
            channelPicture: page.channel?.thumbnails.last?.url, upcomingSeconds: nil, snippet: nil
        )
        sheet.follow(VideoData(item))
    }

    /// Full screen's own buttons, as in the service's app: like, dislike, comments, save, share and more,
    /// with autoplay along the top and more videos to go on to, the queue first.
    private func fullscreenExtras(_ video: VideoData) -> FullscreenExtras {
        let id = video.id
        let state = library.state
        let liked = state.isLiked(id: id)
        let saved = video.item.map { SavedVideo.Companion.shared.from(video: $0) }
        var seen = Set<String>()
        let more = (sheet.queue + sheet.upNext).filter { $0.id != id && seen.insert($0.id).inserted }.prefix(Self.moreVideos)
        return FullscreenExtras(
            title: video.title,
            channel: video.channel ?? fullPage?.channel?.name,
            liked: liked,
            disliked: sheet.disliked,
            saved: state.isInWatchLater(id: id) || state.myPlaylists.contains { $0.has(videoId: id) },
            autoplay: prefs.current.autoplay,
            onLike: {
                guard let saved else { return }
                let now = !liked
                library.store.toggleLike(video: saved)
                if now { sheet.disliked = false }
                if Services.engine.signedIn { Task { _ = try? await (now ? Services.engine.actions.like(videoId: id) : Services.engine.actions.unrate(videoId: id)) } }
            },
            onDislike: {
                sheet.disliked.toggle()
                if sheet.disliked, liked, let saved { library.store.toggleLike(video: saved) }
                let now = sheet.disliked
                if Services.engine.signedIn { Task { _ = try? await (now ? Services.engine.actions.dislike(videoId: id) : Services.engine.actions.unrate(videoId: id)) } }
            },
            onComments: {
                // A broadcast live now has its chat where the comments would be.
                if let key = fullPage?.chatKey, fullPage?.chatReplay == false {
                    if fullChat == nil { fullChat = ChatFeedModel(first: key, replay: false) }
                    fullChatOpen = true
                    return
                }
                if fullComments == nil, let key = fullPage?.commentsKey { fullComments = CommentListModel(first: key) }
                fullCommentsOpen = fullComments != nil
            },
            onSave: { fullSaving = video.item != nil },
            onShare: { openShareSheet(for: "https://youtu.be/\(id)") },
            onMenu: { fullMenu = true },
            onAutoplay: { prefs.update { $0.with(autoplay: !$0.autoplay) } },
            more: Array(more),
            onOpen: { next in sheet.open(next) },
            liveChat: fullPage?.chatKey != nil && fullPage?.chatReplay == false
        )
    }

    /// How the engine names a kind of marked part once skipped, such as "the sponsor".
    private func kindWords(_ category: String) -> String {
        SkipKind.Companion.shared.of(key: category)?.skipped ?? category.replacingOccurrences(of: "_", with: " ")
    }

    /// The kind as the Skip button says it: its name without the word before, as "sponsor".
    private func offerWords(_ category: String) -> String {
        guard let words = SkipKind.Companion.shared.of(key: category)?.skipped else { return "this part" }
        guard let space = words.firstIndex(of: " ") else { return words }
        return String(words[words.index(after: space)...])
    }

    /// How many videos full screen offers to go on to.
    private static let moreVideos = 20

    /// Notes where the person is every few seconds while a TV plays the video. On the phone, the player keeps
    /// the place itself, as it plays, so it goes on in the background; it skips the marked parts too.
    private func tick(_ video: VideoData, _ seconds: Double) {
        guard playback.id == video.id, playback.castTo != nil else { return }
        if playback.duration > 0, prefs.current.keepsHistory {
            let whole = Int64(seconds)
            if noted.id != video.id || abs(whole - noted.seconds) >= 5 {
                noted = (video.id, whole)
                let store = library.store
                let id = video.id
                let length = Int64(playback.duration)
                LibraryWrites.run { store.progress(id: id, positionSeconds: whole, lengthSeconds: length) }
            }
        }
    }

    /// A part looped for practice: at its end the video goes back to its start, once each time round,
    /// a little faster each time when asked, up to normal speed.
    private func practise(_ video: VideoData, _ seconds: Double) {
        guard playback.id == video.id, let from = sheet.loopFromMs, let to = sheet.loopToMs else { return }
        if Int64(seconds * 1000) < to {
            loopJumped = false
            return
        }
        // Once per time round, and never twice for one jump while the player catches up with it.
        guard !loopJumped, Date().timeIntervalSince(loopJumpedAt) > 0.5 else { return }
        loopJumped = true
        loopJumpedAt = Date()
        playback.seek(to: Double(from) / 1000)
        if sheet.loopSpeedsUp && playback.speed < 1 { playback.setSpeed(min(playback.speed + Self.loopSpeedStep, 1)) }
    }

    /// The moments marked in this video, as small dots over the seek bar.
    private func momentSegments(_ id: String) -> [Segment] {
        library.state.momentsOf(id: id).map { Segment(startMs: $0.atMs, endMs: $0.atMs, category: momentPart) }
    }

    /// The practice loop, drawn on the seek bar as a band from its start to its end, or a mark at its start.
    private var loopSegment: [Segment] {
        guard let from = sheet.loopFromMs else { return [] }
        return [Segment(startMs: from, endMs: sheet.loopToMs ?? from, category: loopPart)]
    }

    /// When it ends: the sleep timer may say stop; otherwise autoplay counts down to what
    /// plays next, which the person can start at once or cancel. Songs follow one another
    /// at once, as in a music player.
    private func atEnd(_ video: VideoData) {
        guard playback.id == video.id, !sheet.looping else { return }
        // The timer stops here at the end of this one, or, counting songs, at the end of the last of them.
        if sheet.playedThrough() {
            sheet.slept()
        } else if prefs.current.autoplay, sheet.next != nil {
            if video.isSong {
                sheet.advance()
                return
            }
            counting?.cancel()
            counting = Task { @MainActor in
                for left in stride(from: 5, through: 1, by: -1) {
                    countdown = left
                    try? await Task.sleep(for: .seconds(1))
                    if Task.isCancelled { return }
                }
                countdown = nil
                // The video that ended is still the one in the player: closed or changed meanwhile, nothing starts.
                guard sheet.video?.id == video.id else { return }
                sheet.advance()
            }
        }
    }

    private func stopCountdown() {
        counting?.cancel()
        counting = nil
        countdown = nil
    }

    /// How much faster a practice loop plays each time round, when it speeds up.
    private static let loopSpeedStep: Float = 0.05

    /// How long the sleep timer takes to fade the sound out at its end, and in how many steps.
    private static let sleepFadeSeconds: Double = 30
    private static let sleepFadeSteps = 30

    /// Coming back to a video after a while starts it a few seconds before where it was left, more
    /// the longer it has been away, so the thread isn't lost: 5 seconds after an hour, 10 after a day, 15 after a week.
    /// Left in its last few seconds, it was as good as watched to the end, and starts again from the top, rather than
    /// ending as it starts and moving on to the next video.
    private static func resumeAt(_ saved: SavedVideo, length: Int64?) -> Int64 {
        if let length = [length, saved.lengthSeconds?.int64Value].compactMap({ $0 }).first(where: { $0 > 0 }),
           saved.positionSeconds >= length - 10 {
            return 0
        }
        let away = Int64(Date().timeIntervalSince1970 * 1000) - saved.at
        let hour: Int64 = 3_600_000
        let back: Int64 = away > 7 * 24 * hour ? 15 : away > 24 * hour ? 10 : away > hour ? 5 : 0
        return max(saved.positionSeconds - back, 0)
    }

    /// Partway in, Previous starts the video again; at its start it goes back to the one before,
    /// or, with none before, starts this one again. Always there, as people expect it to be.
    private static func goBack(_ playback: PagePlayer, _ sheet: PlayerSheetModel) {
        if playback.position > 3 || !sheet.hasPrevious { playback.seek(to: 0) } else { sheet.previous() }
    }

    /// What plays next is found here, whether the page is open, put away or in picture in picture, so
    /// autoplay and Next, in the app and on the lock screen, never run dry: after the songs asked for, a
    /// song's radio plays on, endlessly; a video is followed by its related videos, unwatched ones first.
    private func fillUpNext(after video: VideoData) async {
        guard sheet.upNext.isEmpty else { return }
        var after: [VideoData] = []
        if video.isSong {
            guard let radio = (try? await Services.engine.music.radio(videoId: video.id, playlistId: nil)) ?? nil else { return }
            after = radio.songs.filter { "\($0.id)" != video.id }.map { VideoData($0.toVideo()) }
        } else {
            guard let page = (try? await Services.engine.videoPage(id: video.id)) ?? nil else { return }
            let seen = Set(library.state.history.map { $0.id })
            let related = page.related.items.compactMap { $0 as? ItemVideo }.filter { !$0.isShort && "\($0.id)" != video.id }.map(VideoData.init)
            after = related.filter { !seen.contains($0.id) } + related.filter { seen.contains($0.id) }
        }
        // The video's page may have got there first, with more of the list.
        guard !Task.isCancelled, sheet.video?.id == video.id, sheet.upNext.isEmpty else { return }
        sheet.upNext = sheet.shuffled ? after.shuffled() : after
    }

    /// The next video over the finished one: what it is, how soon it starts, and the choice to start or stay.
    @ViewBuilder private func upNextCard(compact: Bool) -> some View {
        if let left = countdown, let next = sheet.next {
            ZStack {
                Color.black.opacity(0.72)
                VStack(spacing: compact ? 6 : 12) {
                    Text("Up next in \(left)").font(TextStyle.label).foregroundStyle(.white.opacity(0.8))
                    // The next video's picture with its title and channel, as the service's app shows it:
                    // beside each other on the video's page, the picture above in full screen.
                    if compact {
                        HStack(alignment: .center, spacing: 12) {
                            Thumbnail(url: next.picture, corner: next.corner, radius: Corners.small, points: 128)
                                .frame(width: 128, height: 128 * 9 / 16)
                            upNextWords(next, centred: false)
                        }
                        .frame(maxWidth: 420)
                    } else {
                        Thumbnail(url: next.picture, corner: next.corner, points: 260).frame(width: 260, height: 260 * 9 / 16)
                        upNextWords(next, centred: true).frame(maxWidth: 420)
                    }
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
}

/// The next video's title, kept small, and its channel under it.
private func upNextWords(_ video: VideoData, centred: Bool) -> some View {
    VStack(alignment: centred ? .center : .leading, spacing: 2) {
        Text(video.title)
            .font(TextStyle.label)
            .foregroundStyle(.white)
            .lineLimit(2)
            .multilineTextAlignment(centred ? .center : .leading)
        if let channel = video.channel {
            Text(channel)
                .font(TextStyle.caption)
                .foregroundStyle(.white.opacity(0.7))
                .lineLimit(1)
                .multilineTextAlignment(centred ? .center : .leading)
        }
    }
    .fixedSize(horizontal: false, vertical: true)
}

func lerp(_ from: CGFloat, _ to: CGFloat, _ fraction: CGFloat) -> CGFloat { from + (to - from) * fraction }

/// The rectangle `fraction` of the way from `from` to `to`.
func lerp(_ from: CGRect, _ to: CGRect, _ fraction: CGFloat) -> CGRect {
    CGRect(x: lerp(from.minX, to.minX, fraction), y: lerp(from.minY, to.minY, fraction), width: lerp(from.width, to.width, fraction), height: lerp(from.height, to.height, fraction))
}

/// The gap between the floating mini player and the edges it rests against.
let floatMargin: CGFloat = 12

/// The gap between the floating mini player and the safe area above or below it.
let floatGap: CGFloat = 8

/// How wide the floating mini player is on a screen `width` across.
func floatingWidth(_ width: CGFloat) -> CGFloat { min(max(width * 0.46, 150), 280) }

/// How much of a page's foot the floating mini player covers while it rests at the bottom of a screen `width`
/// across: its height and the gap under it, so a page can leave that much room after its end.
func floatingRoom(_ width: CGFloat) -> CGFloat { floatingWidth(width) * 9 / 16 + floatGap }

/// The key window's safe-area insets: the status bar or Dynamic Island, and the home indicator.
@MainActor func windowInsets() -> UIEdgeInsets {
    UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets ?? .zero
}

/// The floating window's shadow, drawn by the system from the window's rounded outline alone, so it costs
/// nothing however often the picture over it changes or the screen under it moves.
private struct WindowShadow: UIViewRepresentable {
    let corner: CGFloat

    func makeUIView(context: Context) -> Plate {
        let plate = Plate()
        plate.backgroundColor = .clear
        plate.isUserInteractionEnabled = false
        plate.layer.shadowColor = UIColor.black.cgColor
        plate.layer.shadowOpacity = 0.35
        plate.layer.shadowRadius = 10
        plate.layer.shadowOffset = CGSize(width: 0, height: 4)
        plate.corner = corner
        return plate
    }

    func updateUIView(_ plate: Plate, context: Context) { plate.corner = corner }

    final class Plate: UIView {
        var corner: CGFloat = 0 {
            didSet { if corner != oldValue { setNeedsLayout() } }
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            layer.shadowPath = UIBezierPath(roundedRect: bounds, cornerRadius: corner).cgPath
        }
    }
}

/// How far the video has played, as a thin line along the small player's foot. It observes the playback clock
/// itself, so only this line is drawn again as the video plays.
private struct PlayedLine: View {
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    @Environment(\.colors) private var colors
    let track: Color

    var body: some View {
        GeometryReader { bar in
            ZStack(alignment: .leading) {
                Rectangle().fill(track)
                Rectangle().fill(colors.accent).frame(width: bar.size.width * played)
            }
        }
        .frame(height: 2)
    }

    private var played: CGFloat {
        guard playback.duration > 0 else { return 0 }
        return CGFloat(min(max(playback.position / playback.duration, 0), 1))
    }
}

/// Tells `moved` each time the video playing moves on, about four times a second. It observes the playback
/// clock itself, so the player around it isn't made again with every tick.
private struct PositionWatch: View {
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    let moved: (Double) -> Void

    var body: some View {
        Color.clear
            .frame(width: 0, height: 0)
            .onChange(of: playback.position) { _, seconds in moved(seconds) }
    }
}
