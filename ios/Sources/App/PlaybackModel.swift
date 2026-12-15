import AVFoundation
import AVKit
import BlazixCore
import ImageIO
import MediaPlayer
import Network
import SwiftUI
import UIKit
import VideoToolbox

/// The one player for the whole app: the engine finds the streams, AVPlayer
/// plays them, and the screens draw their own controls from what is published
/// here. Opening a video anywhere stops the one before it.
///
/// It also keeps what it found for a while and can find the next video ahead
/// of time, plays downloads from the phone, fills the lock screen's controls,
/// and hands the picture to picture-in-picture when the app is left.
@MainActor
final class PlaybackModel: NSObject, ObservableObject {
    /// The player playing now. A second one may stand by with the next short video ready,
    /// and the two change places when it is played.
    @Published private(set) var player = AVPlayer()
    private let engine: Engine
    private var finding: Task<Void, Never>?
    /// While a downloaded video plays from the phone, its streams found online, when there is a connection,
    /// so every quality is offered: picking another one goes on from the same moment by streaming it.
    private var online: ResolutionPlayable?
    private var findingOnline: Task<Void, Never>?
    private var asked: (id: String, start: Double, loop: Bool)?
    private var loop = false
    /// For a download, where it truly ends: the length kept with it, with a moment's room for rounding. iOS
    /// can read the service's files as far longer than they are, and would then hold the last picture and
    /// keep counting; playing and the time shown both stop here.
    private var localEnd: Double?
    private var resolving = false
    private var nowPlaying: ResolutionPlayable?
    private var found: [String: (ResolutionPlayable, Date)] = [:]
    private var searches: [String: Task<(any Resolution)?, Never>] = [:]
    private var timeWatcher: Any?
    private var endWatcher: NSObjectProtocol?
    private var resignWatcher: NSObjectProtocol?
    private var stallWatcher: NSObjectProtocol?
    private var interruptWatcher: NSObjectProtocol?
    private var resetWatcher: NSObjectProtocol?
    /// Told the moment the player stops or goes on, or fails: the time watcher is told only while the time moves.
    private var stateWatchers: [NSKeyValueObservation] = []
    private var lookingAtPlayer: Task<Void, Never>?
    private let network = NWPathMonitor()
    private var expensive = false
    /// Low Data Mode is on for the network in use.
    private var constrained = false
    private var pip: AVPictureInPictureController?

    var downloads: Downloads?
    var preferences: PreferencesStore?
    /// The library, where the place of the video open in the player is kept as it plays.
    var library: LibraryStore?
    /// The video open in the player's page, whose place is kept in the history; a short or a preview in a
    /// feed isn't, nor anything once the player is closed.
    var keepsPlaceOf: String?
    /// Whether the video open in the player is a song, which auto speed leaves alone.
    var openIsSong = false
    /// Whether the video open in the player is a Short, which skip silence leaves alone.
    var openIsShort = false
    /// While a hold on the picture plays it at its own speed, which skip silence leaves alone.
    var speedHeld = false
    /// Whether skip silence has the player going at twice the speed through a pause now.
    private var silenceHurried = false
    /// The channel of the video open in the player, whose marked parts may be left to play.
    var openChannel: String?
    /// The place last kept, so it is kept every few seconds rather than at every reading.
    private var kept: (id: String, seconds: Int64) = ("", -1)

    @Published private(set) var id: String? {
        didSet { if (id == nil) != (oldValue == nil) { lookWhileOpen() } }
    }
    @Published private(set) var title: String?
    @Published private(set) var channelName: String?
    @Published private(set) var playing = false
    /// The picture a paused video stood on, kept as a still: after time in another app the system may have let the
    /// video's own picture go, and it would show black until it plays again; the still shows in its place meanwhile.
    @Published private(set) var still: PausedStill?
    @Published private(set) var loading = false
    /// Seconds. As it moves on, four times a second, it ticks `PlaybackClock` rather than the player
    /// itself, so only what shows where the video is gets drawn again.
    private(set) var position: Double = 0 {
        didSet { if position != oldValue { PlaybackClock.shared.moved() } }
    }
    @Published private(set) var duration: Double = 0
    /// How far it has loaded from where it plays, in seconds, for the seek bar; it ticks the clock too.
    private(set) var buffered: Double = 0 {
        didSet { if buffered != oldValue { PlaybackClock.shared.moved() } }
    }
    @Published private(set) var problem: String?
    @Published private(set) var ended = false
    @Published private(set) var speed: Float = 1
    @Published private(set) var muted = false
    /// The heights this video can play at here, best first.
    @Published private(set) var qualities: [Int] = []
    /// For a video kept on the phone, the height of its downloaded copy, which the quality menu goes back to.
    @Published private(set) var downloadedHeight: Int?
    /// Words beside a quality in the menu, such as one this iPhone may not keep up with, by height.
    @Published private(set) var qualityNotes: [Int: String] = [:]
    /// The menu's names for the qualities that play in HDR here, by height, such as "2160p60 HDR"; the rest
    /// go by their height.
    @Published private(set) var qualityLabels: [Int: String] = [:]
    /// The stream of one address's master list for the video playing, its variants read: the way to the
    /// qualities its files don't come in, 1440p and 4K among them.
    private var stream: (id: String, url: URL, userAgent: String, text: String, variants: [HLSVariant])?
    private var readingStream: Task<Void, Never>?
    /// What hands the player a variant picked alone, kept for as long as that plays.
    private var pick: HLSPick?
    @Published private(set) var quality: Int?
    @Published private(set) var qualityPicked = false
    /// The different sound tracks the video comes with, when there is more than one: a dubbed video's languages.
    @Published private(set) var audioTracks: [AudioTrackInfo] = []
    /// The id of the sound track playing.
    @Published private(set) var audioTrack: String?
    /// The sound track picked for the video playing, kept when the quality changes; a new video starts without one.
    private var audioPicked: String?
    /// True for a broadcast that is live now, which has no end to show or seek to.
    @Published private(set) var live = false
    /// For a broadcast that can be rewound, how far back it reaches, in seconds, from `liveStart` on the
    /// player's clock; 0 when it can only be watched at its live edge.
    @Published private(set) var liveWindow: Double = 0
    private(set) var liveStart: Double = 0
    /// How far behind the live edge a rewound broadcast plays, in seconds; as it moves, it ticks the clock.
    private(set) var behindLive: Double = 0 {
        didSet { if behindLive != oldValue { PlaybackClock.shared.moved() } }
    }
    /// True while the app is in the background with the picture hidden, so only the sound plays.
    @Published private(set) var backgrounded = false
    /// True while on-the-go mode plays only the sound: no picture is decoded or drawn, coming back to the app included.
    @Published private(set) var soundOnly = false
    /// True while the system's floating window shows the picture, which always shows it whole.
    @Published private(set) var inPictureInPicture = false
    /// Whether it was playing, or about to, as the app stopped being in front, before the system had a
    /// chance to pause it: what leaving the app carries on.
    private var playingWhenLeft = false
    /// Goes up each time the app is left or comes back, so a look taken a moment after leaving is dropped
    /// once the app is back.
    private var leavings = 0
    /// Every picture showing a player, so leaving the app lets go of them all at once, without waiting
    /// for the screens to be drawn again, which they aren't in the background.
    private var pictures: [WeakPicture] = []

    private struct WeakPicture {
        weak var layer: AVPlayerLayer?
        /// The player it showed as the app was left, and whether that was the one playing, to show again on the way back.
        weak var held: AVPlayer?
        var showedPlaying = false
    }

    // AVPlayer decodes H.264 video and AAC audio everywhere; the other codecs
    // the service offers come as WebM, which it cannot open.
    private let baseWish = PlaybackWish(
        maxHeight: nil,
        videoCodecs: [VideoCodec.h264],
        audioCodecs: [AudioCodec.aac],
        allowHdr: false,
        preferDrc: false,
        audioTrackId: nil,
        originalAudio: true,
        decodeLimits: [:],
        hdrCodecs: []
    )

    /// Whether HDR pictures are wanted and can show: the setting on, on a screen and chip that play HDR.
    /// The files play no HDR on the iPhone; HDR comes as variants of the stream of one address.
    private var hdrWanted: Bool {
        (preferences?.current.hdrVideo ?? true) && AVPlayer.eligibleForHDRPlayback
    }

    /// Whether the person turned HDR off on an iPhone that plays it, so the stream of one address must be
    /// handed over without its HDR variants, or the player would pick them itself.
    private var hdrRefused: Bool {
        !(preferences?.current.hdrVideo ?? true) && AVPlayer.eligibleForHDRPlayback
    }

    init(engine: Engine) {
        self.engine = engine
        super.init()
        // The battery's level and charging are read for saving battery when low.
        UIDevice.current.isBatteryMonitoringEnabled = true
        takeSound()
        watch(player)
        // As the app stops being in front, before the system may pause what plays as its picture goes from
        // the screen, as when the phone is locked: what was playing is what carries on.
        // Read there and then, on the main thread it is told on, not a moment later.
        resignWatcher = NotificationCenter.default.addObserver(forName: UIApplication.willResignActiveNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.playingWhenLeft = self.player.rate != 0 || self.playing
            }
        }
        endWatcher = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.reachedEnd() }
        }
        // A wait for data partway through, for the problem report when it is long enough to notice.
        stallWatcher = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemPlaybackStalled,
            object: nil,
            queue: .main
        ) { [weak self] note in
            let item = note.object as? AVPlayerItem
            Task { @MainActor in self?.stalled(item) }
        }
        // A call or another app took the sound, and has let it go.
        interruptWatcher = NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            let began = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt) == AVAudioSession.InterruptionType.began.rawValue
            MainActor.assumeIsolated {
                guard let self else { return }
                if began { self.soundLost = true } else { self.takeSound() }
            }
        }
        // The system restarted its media services, as it may while the app is away: every player made before is dead.
        resetWatcher = NotificationCenter.default.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                Diagnostics.shared.warn(area: "playback", text: "the system restarted its media services")
                self.reopen(play: self.player.rate != 0 || self.playingWhenLeft, why: "the system restarted its media services")
            }
        }
        network.pathUpdateHandler = { [weak self] path in
            let costly = path.isExpensive
            let saving = path.isConstrained
            Task { @MainActor in
                self?.expensive = costly
                self?.constrained = saving
            }
        }
        network.start(queue: DispatchQueue(label: "network"))
        setUpRemoteControls()
    }

    /// True on a network that may cost money, such as mobile data, or with Low Data Mode on: previews and what is
    /// fetched ahead of time hold back as on mobile data. The quality asked for and the data counted follow mobile data alone.
    var meteredNetwork: Bool { expensive || constrained }

    /// Reads where `watched` has got to, four times a second, while it is the one playing.
    private func watch(_ watched: AVPlayer) {
        // A video's sound goes on in the background, as the phone locks too; the app pauses it itself
        // when leaving it is set to pause, or kept to headphones with none connected.
        watched.audiovisualBackgroundPlaybackPolicy = .continuesIfPossible
        timeWatcher = watched.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.25, preferredTimescale: 600),
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.readPlayer() }
        }
        // The time watcher above says nothing once the time stands still, so a wait for data partway through
        // looked like a frozen picture, with no spinner, until the video went on by itself.
        stateWatchers = [
            watched.observe(\.timeControlStatus) { [weak self] _, _ in
                Task { @MainActor in self?.readPlayer() }
            },
            watched.observe(\.status) { [weak self] _, _ in
                Task { @MainActor in self?.lookAtPlayer() }
            },
        ]
    }

    private func unwatch(_ watched: AVPlayer) {
        if let timeWatcher { watched.removeTimeObserver(timeWatcher) }
        timeWatcher = nil
        stateWatchers = []
    }

    /// The quality the settings ask for on the network in use now.
    private func wishNow() -> PlaybackWish {
        guard let prefs = preferences?.current else { return baseWish }
        // Auto plays as sharp as this screen shows, no sharper.
        let screen = UIScreen.main.nativeBounds
        var cap = (expensive ? prefs.qualityOnMobile : prefs.qualityOnWifi).maxHeight?.int32Value
            ?? FormatChoiceKt.qualityForScreen(pixels: Int32(min(screen.width, screen.height)))
        // Low on battery, a smaller picture costs less to fetch and to decode; and on mobile data, the
        // picture shrinks as the month's data budget runs out.
        if prefs.saveBattery && Self.savingBattery() { cap = min(cap, Self.batterySavingHeight) }
        if expensive, let budget = DataBudgetKt.budgetHeight(usedBytes: Services.dataUsage.thisMonth, budgetMb: prefs.dataBudgetMb) {
            cap = min(cap, budget.int32Value)
        }
        return baseWish.capped(height: cap).preferringOriginal(on: prefs.originalAudio)
    }

    /// True while Low Power Mode is on and the phone isn't charging. A low battery alone doesn't count: the
    /// picture dropping for it every day, on good Wi-Fi, read as Auto being stuck low.
    private static func savingBattery() -> Bool {
        let device = UIDevice.current
        guard device.batteryState != .charging, device.batteryState != .full else { return false }
        return ProcessInfo.processInfo.isLowPowerModeEnabled
    }

    /// In Low Power Mode, videos play at this at most.
    private static let batterySavingHeight: Int32 = 720

    // MARK: Mobile data

    /// The item whose fetched bytes were last counted, and how many it showed then. What it loaded can
    /// shrink, as after a jump, so each count adds only what grew since the one before.
    private var counted: (item: ObjectIdentifier, bytes: Int64)?

    /// Adds what the video playing fetched since the last count to the month's mobile data, when the
    /// phone is on mobile data. Downloads played from the phone fetch nothing.
    private func countData() {
        guard let item = player.currentItem, nowPlaying != nil || live else {
            counted = nil
            return
        }
        let key = ObjectIdentifier(item)
        let before = counted.flatMap { $0.item == key ? $0.bytes : nil } ?? 0
        let total = fetchedBytes(item)
        counted = (key, total)
        if expensive && total > before { Services.dataUsage.add(bytes: total - before) }
    }

    /// The bytes `item` has fetched: from the player's own log where it keeps one, else worked out
    /// from how much it has loaded and the bitrates of the streams playing.
    private func fetchedBytes(_ item: AVPlayerItem) -> Int64 {
        let logged = (item.accessLog()?.events ?? []).reduce(Int64(0)) { $0 + max($1.numberOfBytesTransferred, 0) }
        if logged > 0 { return logged }
        let loaded = item.loadedTimeRanges.map(\.timeRangeValue).reduce(0.0) { $0 + max($1.duration.seconds, 0) }
        return loaded.isFinite ? Int64(loaded * Double(streamingBitrate) / 8) : 0
    }

    /// The bits a second of the streams playing, picture and sound together; 0 when not known.
    private var streamingBitrate: Int {
        guard let choice = streaming else { return 0 }
        let separate = choice as? FormatChoiceSeparate
        let parts = [separate?.video, separate?.audio, (choice as? FormatChoiceCombined)?.stream, (choice as? FormatChoiceAudioOnly)?.audio]
        return parts.compactMap { $0?.bitrate?.intValue }.reduce(0, +)
    }

    /// The volume for a video this loud: lower for one mastered louder than the rest, when the setting asks.
    private func gain(_ loudnessDb: KotlinDouble?) -> Float {
        (preferences?.current.evenVolume ?? true) ? LoudnessKt.levelledVolume(loudnessDb: loudnessDb) : 1
    }

    /// The video's own volume, from how loud it is, and how far the sleep timer has faded the sound.
    private var loudness: Float = 1
    private var fade: Float = 1

    /// Plays the video playing at `volume`, faded as far as the sleep timer has it.
    private func level(_ volume: Float) {
        loudness = volume
        player.volume = volume * fade
    }

    /// Plays the sound at `level` of its usual loudness, 1 for all of it: the sleep timer fades out with it.
    /// Never quite silent, which would read as muted.
    func setFade(_ level: Float) {
        fade = min(max(level, 0.02), 1)
        player.volume = loudness * fade
    }

    /// Finds the streams for `id` once, sharing a search already under way and keeping the answer half an hour.
    private func find(_ id: String) -> Task<(any Resolution)?, Never> {
        if let (playable, at) = found[id], Date().timeIntervalSince(at) < 1800 {
            return Task { playable }
        }
        if let search = searches[id] { return search }
        let wish = wishNow()
        let search = Task { @MainActor [engine] () -> (any Resolution)? in
            // The iPhone plays the single stream a door gives, so a door with one is taken without checking its
            // files' links, which on a slow connection could hold a video up for a minute.
            let resolution = try? await engine.resolveStreaming(link: id, wish: wish)
            self.searches[id] = nil
            if let playable = resolution as? ResolutionPlayable { self.found[id] = (playable, Date()) }
            return resolution ?? nil
        }
        searches[id] = search
        return search
    }

    /// Finds `id`'s streams ahead of time, so it starts at once when it is played.
    func prefetch(_ id: String) {
        if self.id != id { _ = find(id) }
    }

    /// Items made ahead for what plays next, the newest last: the streams found and opened,
    /// so a swipe to the next short video starts from an item that is already prepared; with when each was made.
    private var prepared: [(id: String, item: AVPlayerItem, at: Date)] = []

    /// The item made ahead for `id`, taken out of those kept. One made too long ago is let go instead: its
    /// connections are likely closed, and a short started from it could wait for ever, as the first short of a
    /// Shorts tab got ready while the app opened and visited much later did.
    private func takePrepared(_ id: String) -> AVPlayerItem? {
        prepared.removeAll { Date().timeIntervalSince($0.at) > Self.preparedKeptSeconds }
        return prepared.firstIndex { $0.id == id }.map { prepared.remove(at: $0).item }
    }

    /// How long an item made ahead is kept to start from.
    private static let preparedKeptSeconds: TimeInterval = 600

    /// Finds `id`'s streams and prepares its item ahead of time, for the next short videos
    /// and what autoplay starts next.
    func preload(_ id: String) {
        prepared.removeAll { Date().timeIntervalSince($0.at) > Self.preparedKeptSeconds }
        guard self.id != id, !prepared.contains(where: { $0.id == id }) else { return }
        let search = find(id)
        Task { @MainActor in
            guard let playable = await search.value as? ResolutionPlayable,
                  !prepared.contains(where: { $0.id == id }),
                  let item = try? await Self.item(for: playable.choice, userAgent: playable.userAgent, hls: hlsFor(playable), sdrOnly: hdrRefused)
            else { return }
            prepared.append((id, item, Date()))
            if prepared.count > 3 { prepared.removeFirst() }
        }
    }

    // MARK: The next short video, ready ahead

    /// A short video got ready in the second player, its first picture drawn, with what was found for it.
    struct Standby {
        let id: String
        let player: AVPlayer
        let playable: ResolutionPlayable
    }

    @Published private(set) var standby: Standby?
    private var spare: AVPlayer?
    private var wanted: String?
    private var readying: Task<Void, Never>?

    /// Gets `id` ready in a second player while one plays, its first picture drawn, so that playing it
    /// starts the moment it is asked for: the next short video. Nil lets it go.
    func ready(_ id: String?) {
        guard id != wanted else { return }
        readying?.cancel()
        wanted = id
        if let gone = standby {
            gone.player.pause()
            gone.player.replaceCurrentItem(with: nil)
            standby = nil
        }
        guard let id, id != self.id else { return }
        let search = find(id)
        readying = Task { @MainActor in
            guard let playable = await search.value as? ResolutionPlayable, !Task.isCancelled, wanted == id else { return }
            // An item made ahead for it is used; otherwise one is made now. (Swift can't wait inside `??`.)
            var made = takePrepared(id)
            if made == nil { made = try? await Self.item(for: playable.choice, userAgent: playable.userAgent, hls: hlsFor(playable), sdrOnly: hdrRefused) }
            guard let item = made, !Task.isCancelled, wanted == id else { return }
            let next = spare ?? AVPlayer()
            spare = next
            next.replaceCurrentItem(with: item)
            // Paused, its picture still shows the first moment once the item can play.
            next.pause()
            standby = Standby(id: id, player: next, playable: playable)
        }
    }

    /// The player holding `id`, playing or standing by ready, for its own picture on a short video's page.
    func holder(of id: String) -> AVPlayer? {
        if self.id == id { return player }
        if let standby, standby.id == id { return standby.player }
        return nil
    }

    /// Plays the short video standing by: the two players change places, the one that played left to stand by next.
    private func swapIn(_ ready: Standby, loop: Bool) {
        finding?.cancel()
        readying?.cancel()
        wanted = nil
        askedAt = Date()
        startedNoted = false
        stalledAt = nil
        forgetWait()
        let gone = player
        gone.pause()
        countData()
        gone.replaceCurrentItem(with: nil)
        unwatch(gone)
        spare = gone
        standby = nil
        player = ready.player
        watch(ready.player)
        let playable = ready.playable
        asked = (ready.id, 0, loop)
        id = ready.id
        nowPlaying = playable
        online = nil
        findingOnline?.cancel()
        forgetStream()
        streaming = playable.choice
        title = playable.info.title
        channelName = playable.info.channelName
        duration = Double(playable.info.lengthSeconds)
        qualities = FormatChoiceKt.qualitiesFor(streams: playable.info.streams, wish: baseWish).map { $0.intValue }
        quality = Self.height(of: playable.choice)
        qualityPicked = false
        audioTracks = Self.tracks(of: playable.info)
        audioTrack = Self.track(of: playable.choice)
        audioPicked = nil
        live = false
        forgetLiveWindow()
        problem = nil
        ended = false
        position = 0
        resolving = false
        level(gain(playable.info.loudnessDb))
        player.isMuted = muted
        player.play()
        player.rate = speed
        readPlayer()
        updateNowPlaying()
    }

    /// Plays `id` from `start` seconds; or, when `paused`, leaves it ready there, as when a TV hands
    /// the video back. Loading the video already loaded keeps it playing.
    func load(_ id: String, start: Double = 0, loop: Bool = false, paused: Bool = false) {
        self.loop = loop
        // Loaded to be watched, a preview opened among them: from now on the lock screen shows it.
        let wasPreview = previewing
        previewing = false
        if self.id == id && problem == nil {
            if paused {
                seek(to: start)
                pause()
            } else {
                // Opened again after it played to its end, it starts again from the top rather than ending at once.
                if ended || (duration > 0 && position >= duration - 0.5) {
                    player.seek(to: .zero)
                    ended = false
                }
                player.play()
            }
            if wasPreview { updateNowPlaying() }
            return
        }
        if let ready = standby, ready.id == id, start == 0, !paused {
            swapIn(ready, loop: loop)
            return
        }
        // Played before it was ready: it is found and started here instead, the usual way.
        if wanted == id {
            readying?.cancel()
            wanted = nil
        }
        asked = (id, start, loop)
        askedAt = Date()
        startedNoted = false
        stalledAt = nil
        forgetWait()
        wantsPaused = paused
        playAsked = false
        pauseAsked = false
        finding?.cancel()
        if player.status == .failed { replacePlayer() }
        if soundLost { takeSound() }
        countData()
        player.replaceCurrentItem(with: nil)
        self.id = id
        title = nil
        channelName = nil
        problem = nil
        loading = true
        resolving = true
        playing = false
        ended = false
        position = 0
        duration = 0
        localEnd = nil
        qualities = []
        downloadedHeight = nil
        quality = nil
        qualityPicked = false
        audioTracks = []
        audioTrack = nil
        audioPicked = nil
        live = false
        forgetLiveWindow()
        nowPlaying = nil
        streaming = nil
        online = nil
        findingOnline?.cancel()
        forgetStream()

        // Downloaded videos play from the phone, with no connection.
        if let local = downloads?.local(id: id) {
            playLocal(id, local, start: Self.startAt(start, length: Double(downloads?.state(id: id)?.lengthSeconds ?? 0)), paused: paused)
            findOnline(id)
            return
        }

        let search = find(id)
        mark("opened")
        finding = Task { @MainActor in
            let resolution = await search.value
            guard !Task.isCancelled, self.id == id else { return }
            let tried = resolution?.attempts.map { "\($0.door): \($0.outcome)" }.joined(separator: "; ") ?? ""
            if let playable = resolution as? ResolutionPlayable {
                mark("found through \(playable.door.key)\(playable.wholeFile ? "" : ", links stop partway")\(tried.isEmpty ? "" : " after \(tried)")")
                nowPlaying = playable
                title = playable.info.title
                channelName = playable.info.channelName
                duration = Double(playable.info.lengthSeconds)
                qualities = FormatChoiceKt.qualitiesFor(streams: playable.info.streams, wish: baseWish).map { $0.intValue }
                quality = Self.height(of: playable.choice)
                audioTracks = Self.tracks(of: playable.info)
                audioTrack = Self.track(of: playable.choice)
                readStream(playable)
                await self.start(playable, playable.choice, at: Self.startAt(start, length: Double(playable.info.lengthSeconds)), play: !paused)
                // Found afresh with a quality picked, it goes back to that quality.
                if let height = pickAgain {
                    pickAgain = nil
                    await readingStream?.value
                    if self.id == id { setQuality(height, going: !paused) }
                }
            } else if let broadcast = resolution as? ResolutionLive {
                startLive(broadcast)
            } else if let refused = resolution as? ResolutionRefused {
                mark("refused: \(refused.reason); \(tried)")
                fail(refused.reason)
            } else {
                mark("nothing worked: \(tried.isEmpty ? "no answer" : tried)")
                // Often the first ask after time away, on a connection the system closed: asked once more before giving up.
                if kicks == 0 {
                    kicks = 1
                    restartFresh(play: !paused)
                } else {
                    fail("This video can't be played right now.")
                }
            }
        }
    }

    /// `start`, or the very start when that falls in the video's last seconds, where it would end as soon as it
    /// started and move on to the next.
    private static func startAt(_ start: Double, length: Double) -> Double {
        start > 0 && length > 0 && start >= length - nearEndSeconds ? 0 : start
    }

    /// Asked to start this close to its end, a video starts from the top instead.
    private static let nearEndSeconds: Double = 10

    /// Plays `choice` of what was found from `seconds`; or, when `play` is false, leaves it paused there.
    /// With `exact`, it lands on that very moment, for a video opened again from where it was; with `lowStart`, it
    /// starts low and climbs, for one that couldn't keep up.
    private func start(_ playable: ResolutionPlayable, _ choice: FormatChoice, at seconds: Double, play: Bool = true, exact: Bool = false, lowStart: Bool = false) async {
        let wanted = "\(playable.info.id)"
        // An item prepared ahead for this video starts at once; otherwise one is made now.
        var made = lowStart ? nil : takePrepared(wanted)
        if made == nil { made = try? await Self.item(for: choice, userAgent: playable.userAgent, hls: hlsFor(playable), sdrOnly: hdrRefused, startAt: lowStart ? Self.lowStartHeight : nil) }
        guard !Task.isCancelled else { return }
        guard let item = made else {
            mark("no item could be made from its files")
            return fail("This video can't be played right now.")
        }
        mark("\(Self.isStream(item) ? "streaming" : "playing files") at \(Self.height(of: choice).map { "\($0)p" } ?? "sound only")")
        watch(item, playable, choice, from: seconds, play: play)
        guard "\(playable.info.id)" == id else { return }
        resolving = false
        countData()
        streaming = choice
        goingTo = seconds > 0 ? seconds : nil
        player.replaceCurrentItem(with: item)
        level(gain(playable.info.loudnessDb))
        readPlayer()
        if seconds > 0 {
            let moment = CMTime(seconds: seconds, preferredTimescale: 600)
            _ = exact ? await player.seek(to: moment, toleranceBefore: .zero, toleranceAfter: .zero) : await player.seek(to: moment)
            guard player.currentItem === item else { return }
            goingTo = nil
        }
        player.isMuted = muted
        // Paused meanwhile, from anywhere, it stays paused.
        if (play && !pauseAsked) || playAsked {
            // Play sets the rate to normal, so the speed is set after it.
            player.play()
            player.rate = speed
        } else {
            player.pause()
        }
        playAsked = false
        pauseAsked = false
        readPlayer()
        updateNowPlaying()
    }

    /// A broadcast that is live now, joined at its live edge; the system picks the quality as the network allows.
    private func startLive(_ broadcast: ResolutionLive) {
        guard let url = URL(string: broadcast.manifest) else { return fail("This broadcast can't be played right now.") }
        title = broadcast.info.title
        channelName = broadcast.info.channelName
        live = true
        resolving = false
        let asset = AVURLAsset(url: url, options: [AVURLAssetHTTPUserAgentKey: broadcast.userAgent])
        countData()
        player.replaceCurrentItem(with: AVPlayerItem(asset: asset))
        level(gain(broadcast.info.loudnessDb))
        player.isMuted = muted
        player.play()
        updateNowPlaying()
    }

    private func playLocal(_ id: String, _ local: LocalMedia, start: Double, paused: Bool = false) {
        let item = downloads?.state(id: id)
        title = item?.title
        channelName = item?.channelName
        duration = Double(item?.lengthSeconds ?? 0)
        localEnd = duration > 0 ? duration + Self.lengthRounding : nil
        if let height = item?.height, height > 0 {
            // Gone back to from streaming, the menu keeps the qualities found online beside the downloaded one.
            let streamed = online.map { FormatChoiceKt.qualitiesFor(streams: $0.info.streams, wish: baseWish).map { $0.intValue } } ?? []
            qualities = Array(Set(streamed + [Int(height)])).sorted(by: >)
            quality = Int(height)
            downloadedHeight = Int(height)
        }
        qualityPicked = true
        finding = Task { @MainActor in
            let audio = AVURLAsset(url: URL(fileURLWithPath: local.audioFile))
            let made: AVPlayerItem?
            if local.audioFile.hasSuffix(".movpkg") {
                // A stream package, kept whole by the iPhone's own downloader: it plays as it is.
                made = AVPlayerItem(asset: audio)
            } else if let video = local.videoFile {
                made = try? await Self.combine(video: AVURLAsset(url: URL(fileURLWithPath: video)), audio: audio)
            } else {
                made = AVPlayerItem(asset: audio)
            }
            guard let made, self.id == id else { return fail("This download can't be played.") }
            if let end = localEnd { made.forwardPlaybackEndTime = CMTime(seconds: end, preferredTimescale: 600) }
            resolving = false
            player.replaceCurrentItem(with: made)
            level(1)
            if start > 0 { _ = await player.seek(to: CMTime(seconds: start, preferredTimescale: 600)) }
            player.isMuted = muted
            if paused {
                player.pause()
                readPlayer()
            } else {
                player.play()
                player.rate = speed
            }
            updateNowPlaying()
        }
    }

    func toggle() {
        if player.timeControlStatus == .playing {
            player.pause()
            askedToPause()
            defer { keepStill() }
        } else {
            if reopenToPlay() { return }
            if ended || (duration > 0 && position >= duration - 0.5) { player.seek(to: .zero) }
            ended = false
            if soundLost { takeSound() }
            player.play()
            player.rate = speed
            askedToPlay()
        }
        readPlayer()
        updateNowPlaying()
    }

    func play() {
        if reopenToPlay() { return }
        if soundLost { takeSound() }
        player.play()
        player.rate = speed
        askedToPlay()
        readPlayer()
    }

    func pause() {
        player.pause()
        askedToPause()
        readPlayer()
        updateNowPlaying()
        keepStill()
    }

    /// Keeps the picture the paused video stands on, for showing in its place should the player's own go black.
    private func keepStill() {
        guard let video = id, !soundOnly, !live, CastModel.shared.live == nil else { return }
        if let kept = still, kept.id == video, abs(kept.at - position) < 0.5 { return }
        let at = position
        Task { @MainActor in
            guard let frame = await self.currentFrame(), self.id == video, self.player.rate == 0, abs(self.position - at) < 0.5 else { return }
            self.still = PausedStill(id: video, at: at, image: UIImage(cgImage: frame))
        }
    }

    /// Play pressed while the video is being opened again paused, as on coming back to the app: it plays once it is.
    private func askedToPlay() {
        guard resolving || goingTo != nil else { return }
        playAsked = true
        pauseAsked = false
        wantsPaused = false
    }

    /// Pause pressed, in the app, on the lock screen or on headphones: while the video is being found or opened again
    /// it stays paused once it is, rather than playing as it was going to.
    private func askedToPause() {
        playAsked = false
        guard resolving || goingTo != nil else { return }
        pauseAsked = true
        wantsPaused = true
    }

    // MARK: Rewinding a broadcast

    /// Where the broadcast can be gone back over: the player's own seekable range, when it reaches back far enough.
    private func readLiveWindow() {
        guard let item = player.currentItem, let range = item.seekableTimeRanges.last?.timeRangeValue,
              range.duration.seconds.isFinite, range.duration.seconds >= Self.minLiveWindow else {
            forgetLiveWindow()
            return
        }
        let length = range.duration.seconds
        // Set only when it changes by a second or more: each set tells every screen observing the player.
        if abs(liveWindow - length) >= 1 { liveWindow = length }
        liveStart = range.start.seconds
        behindLive = max(0, range.end.seconds - Self.liveOffset(item) - position)
    }

    private func forgetLiveWindow() {
        if liveWindow != 0 { liveWindow = 0 }
        liveStart = 0
        behindLive = 0
    }

    /// How far behind the end of what has come out the player plays a broadcast when it keeps up with it.
    private static func liveOffset(_ item: AVPlayerItem) -> Double {
        let offset = item.recommendedTimeOffsetFromLive.seconds
        return offset.isFinite && offset > 0 ? offset : 0
    }

    /// Jumps a rewound broadcast back to its live edge.
    func goLive() {
        guard live, let item = player.currentItem, let range = item.seekableTimeRanges.last?.timeRangeValue else { return }
        let edge = max(range.start.seconds, range.end.seconds - Self.liveOffset(item))
        player.seek(to: CMTime(seconds: edge, preferredTimescale: 600))
        position = edge
        behindLive = 0
        updateNowPlaying()
    }

    /// A broadcast whose window reaches back less than this, in seconds, can only be watched at its live edge.
    private static let minLiveWindow: Double = 60

    func seek(to seconds: Double) {
        player.seek(to: CMTime(seconds: seconds, preferredTimescale: 600))
        // Moved elsewhere, the still is of the wrong moment; the seek draws the new one.
        if still != nil, seconds != position { still = nil }
        position = seconds
        ended = false
        updateNowPlaying()
    }

    func setSpeed(_ value: Float) {
        speed = value
        if player.timeControlStatus == .playing { player.rate = value }
    }

    /// An address another player can open for what plays now: a broadcast's, or the video's stream of one
    /// address when it has one, else its tallest file with picture and sound together; nil for a download.
    func outsideAddress() -> URL? {
        if live, let asset = player.currentItem?.asset as? AVURLAsset { return asset.url }
        guard let id, let playable = nowPlaying, "\(playable.info.id)" == id else { return nil }
        if let hls = playable.info.hlsManifestUrl, let url = URL(string: hls) { return url }
        let whole = playable.info.streams
            .filter { $0.kind == StreamKind.videoWithAudio }
            .max { ($0.height?.intValue ?? 0) < ($1.height?.intValue ?? 0) }
        return whole.flatMap { Self.url(of: $0.link) }
    }

    /// Frame by frame, while paused: exactly one frame back or on, the time read again at once.
    func step(_ frames: Int) {
        guard let item = player.currentItem, player.rate == 0 else { return }
        if frames < 0 ? item.canStepBackward : item.canStepForward { item.step(byCount: frames) }
        readPlayer()
        Task { @MainActor in
            // The step lands a moment later; the time follows it.
            try? await Task.sleep(for: .milliseconds(120))
            self.readPlayer()
        }
    }

    /// Plays `id` silently from its start as a preview in a feed. Unlike a video watched, it never shows on the lock
    /// screen or in Control Center; loading the same video, as opening the preview does, makes it one watched.
    func preview(_ id: String) {
        load(id)
        previewing = true
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        setMuted(true)
    }

    /// True while what plays is a silent preview in a feed, which the lock screen never shows.
    private(set) var previewing = false

    func setMuted(_ value: Bool) {
        muted = value
        player.isMuted = value
    }

    func setLooping(_ value: Bool) { loop = value }

    /// Online, a downloaded video's streams are found as well, quietly, for its other qualities: the list
    /// becomes the service's qualities and the downloaded one, while it plays on from the phone.
    /// Playing a downloaded copy whose other qualities weren't found when it opened, as with no connection then,
    /// they are looked for now: for the quality menu, and when the connection comes back.
    func lookOnline() {
        guard let id, nowPlaying == nil, online == nil, downloads?.local(id: id) != nil else { return }
        if let finding = findingOnline, !finding.isCancelled { return }
        findOnline(id)
    }

    private func findOnline(_ id: String) {
        guard NetworkState.shared.online else { return }
        let search = find(id)
        findingOnline = Task { @MainActor in
            defer { findingOnline = nil }
            guard let found = await search.value as? ResolutionPlayable, !Task.isCancelled, self.id == id, nowPlaying == nil else { return }
            online = found
            readStream(found)
            let kept = Int(downloads?.state(id: id)?.height ?? 0)
            let all = FormatChoiceKt.qualitiesFor(streams: found.info.streams, wish: baseWish).map { $0.intValue } + (kept > 0 ? [kept] : [])
            qualities = Array(Set(all)).sorted(by: >)
            mark("other qualities found online: \(qualities.map { "\($0)p" }.joined(separator: ", "))")
        }
    }

    /// Plays at `height` from now on, keeping its place and the sound track picked; nil goes back to what the settings say.
    /// Playing a download, its own quality stays on the phone's copy; any other streams it from where it is.
    /// With `going`, it plays on or stays paused as told, for a player just made, which isn't playing yet either way.
    /// False when nothing was started.
    @discardableResult
    func setQuality(_ height: Int?, going: Bool? = nil) -> Bool {
        let kept = id.flatMap { downloads?.state(id: $0)?.height }.map { Int($0) }.flatMap { $0 > 0 ? $0 : nil }
        // Streaming a video that is also downloaded, its downloaded quality goes back to the copy on the phone,
        // from the same moment, playing or paused as it was.
        if let playable = nowPlaying, let height, height == kept, let id, let local = downloads?.local(id: id) {
            mark("back to the downloaded copy at \(height)p")
            let at = position
            let paused = !playing
            online = playable
            nowPlaying = nil
            streaming = nil
            forgetStream()
            playLocal(id, local, start: at, paused: paused)
            return true
        }
        if nowPlaying == nil {
            guard let height, height != kept, let found = online else { return false }
            mark("streaming \(height)p in place of the downloaded copy")
            nowPlaying = found
            online = nil
            duration = Double(found.info.lengthSeconds)
            audioTracks = Self.tracks(of: found.info)
        }
        guard let playable = nowPlaying else { return false }
        let wish = wishNow().preferringTrack(audioPicked)
        guard let choice = FormatChoiceKt.chooseFormats(streams: playable.info.streams, wish: height.map { wish.capped(height: Int32($0)) } ?? wish, audioOnly: false) else { return false }
        // A quality picked plays the stream's own variant of that height, alone, where there is one: given the
        // others with it, the player was free to drop below the quality picked, and after a slow moment it went
        // down to a very low one. Taller than the files come in, or in HDR, it is the only way to have it at all.
        // With a sound track picked, which the stream doesn't carry, the files play it, whose quality holds anyway.
        if let height, let stream, stream.id == "\(playable.info.id)",
           let variant = HLSMaster.variant(for: height, in: stream.variants, hdr: hdrWanted),
           audioPicked == nil || (Self.height(of: choice) ?? 0) < height || (variant.isHDR && hdrWanted),
           playVariant(variant, playable, fallback: choice, going: going) {
            return true
        }
        pick = nil
        quality = Self.height(of: choice)
        qualityPicked = height != nil
        audioTrack = Self.track(of: choice)
        rechoose(playable, choice, going: going)
        return true
    }

    /// Reads the variants of the video's stream of one address, for the qualities its files don't come in:
    /// they join the menu, each this iPhone may not keep up with marked so.
    private func readStream(_ playable: ResolutionPlayable) {
        let video = "\(playable.info.id)"
        guard let address = playable.info.hlsManifestUrl, let url = URL(string: address) else { return }
        readingStream?.cancel()
        readingStream = Task { @MainActor in
            guard let found = await HLSMaster.load(url, userAgent: playable.userAgent), !Task.isCancelled, self.id == video else { return }
            stream = (video, url, playable.userAgent, found.text, found.variants)
            let heights = HLSMaster.heights(found.variants)
            let all = Array(Set(qualities + heights)).sorted(by: >)
            if all != qualities { qualities = all }
            var notes: [Int: String] = [:]
            var labels: [Int: String] = [:]
            let hdr = hdrWanted
            for height in heights {
                guard let variant = HLSMaster.variant(for: height, in: found.variants, hdr: hdr) else { continue }
                if HLSMaster.mayStutter(variant) { notes[height] = "May not play smoothly on this phone" }
                // Named past its height when it says more: HDR, or a frame rate past 30, as "1080p60".
                let fps = Int32(variant.frameRate.rounded())
                if (hdr && variant.isHDR) || fps > 30 {
                    labels[height] = FormatChoiceKt.qualityLabel(height: Int32(height), fps: fps, hdr: hdr && variant.isHDR)
                }
            }
            qualityNotes = notes
            qualityLabels = labels
            let hdrNote = !found.variants.contains { $0.isHDR } ? "" : hdr ? ", HDR among them" : ", HDR among them, not played here"
            mark("its stream comes in \(heights.map { "\($0)p" }.joined(separator: ", "))\(hdrNote)")
        }
    }

    private func forgetStream() {
        readingStream?.cancel()
        stream = nil
        pick = nil
        if !qualityNotes.isEmpty { qualityNotes = [:] }
        if !qualityLabels.isEmpty { qualityLabels = [:] }
    }

    /// Plays `variant` of the stream alone, from where the video is: the player can't climb or drop to
    /// another. Should this iPhone not play it, the files go on at `fallback`, and the menu says so.
    /// False when it couldn't be made, and nothing changed.
    @discardableResult
    private func playVariant(_ variant: HLSVariant, _ playable: ResolutionPlayable, fallback: FormatChoice, going given: Bool? = nil) -> Bool {
        guard let stream, let (asset, picked) = HLSPick.asset(variant, of: stream.text, url: stream.url, userAgent: stream.userAgent) else { return false }
        pick = picked
        let item = AVPlayerItem(asset: asset)
        item.preferredMaximumResolution = variant.size
        item.preferredForwardBufferDuration = Self.startBufferSeconds
        let at = position
        let going = given ?? (player.rate != 0)
        let video = "\(playable.info.id)"
        quality = variant.shortSide
        qualityPicked = true
        streaming = nil
        prepared.removeAll { $0.id == video }
        countData()
        goingTo = at > 0 ? at : nil
        resolving = false
        player.replaceCurrentItem(with: item)
        starting = item
        level(gain(playable.info.loudnessDb))
        Diagnostics.shared.info(area: "player", text: "\(video): playing \(variant.shortSide)p\(variant.isHDR ? " HDR" : "") from \(variant.pictureCodec) HLS")
        Task { @MainActor in
            defer { if starting === item { starting = nil } }
            if at > 0 {
                _ = await player.seek(to: CMTime(seconds: at, preferredTimescale: 600))
                guard player.currentItem === item else { return }
                goingTo = nil
            }
            player.isMuted = muted
            if (going && !pauseAsked) || playAsked {
                player.play()
                player.rate = speed
            }
            playAsked = false
            pauseAsked = false
            for _ in 0..<120 {
                if item.status != .unknown { break }
                try? await Task.sleep(for: .milliseconds(250))
            }
            guard player.currentItem === item, id == video else { return }
            if item.status == .readyToPlay {
                let shown = item.presentationSize
                mark("the \(variant.shortSide)p variant is ready\(shown.width > 0 ? ", \(Int(shown.width))×\(Int(shown.height))" : "")")
                return
            }
            // Not played here: the files go on, and a quality they don't come in is marked for next time.
            noteFailure(item)
            Diagnostics.shared.warn(area: "player", text: "\(video): the \(variant.shortSide)p \(variant.pictureCodec) variant didn't play here, so the files go on")
            if (Self.height(of: fallback) ?? 0) < variant.shortSide {
                qualityNotes[variant.shortSide] = "Doesn't play on this phone"
                qualityLabels[variant.shortSide] = nil
            }
            pick = nil
            quality = Self.height(of: fallback)
            audioTrack = Self.track(of: fallback)
            await start(playable, fallback, at: position > 0 ? position : at, play: going || player.rate != 0)
        }
        return true
    }

    /// Plays the video's sound in the track `id` from now on, keeping its place and the quality picked:
    /// a dubbed video in another language.
    func setAudioTrack(_ id: String?) {
        guard let playable = nowPlaying else { return }
        audioPicked = id
        guard let choice = FormatChoiceKt.chooseFormats(streams: playable.info.streams, wish: wishHere(), audioOnly: false) else { return }
        quality = Self.height(of: choice)
        audioTrack = Self.track(of: choice)
        rechoose(playable, choice)
    }

    /// Plays other streams of the video playing, from where it is, playing on or staying paused as it was.
    private func rechoose(_ playable: ResolutionPlayable, _ choice: FormatChoice, going given: Bool? = nil) {
        let at = position
        let going = given ?? (player.rate != 0)
        // An item made ahead for this video holds the streams first chosen, not these.
        let video = "\(playable.info.id)"
        prepared.removeAll { $0.id == video }
        Task { @MainActor in await start(playable, choice, at: at, play: going) }
    }

    /// What to play the video playing at: the settings, with the quality and sound track picked for it.
    private func wishHere() -> PlaybackWish {
        let wish = wishNow().preferringTrack(audioPicked)
        if qualityPicked, let quality { return wish.capped(height: Int32(quality)) }
        return wish
    }

    /// The different sound tracks among the video's streams, when there is more than one.
    private static func tracks(of info: VideoInfo) -> [AudioTrackInfo] {
        var seen = Set<String>()
        let all = info.streams.compactMap { $0.audioTrack }.filter { track in track.id.map { seen.insert($0).inserted } ?? false }
        return all.count > 1 ? all : []
    }

    /// The id of the sound track `choice` plays.
    private static func track(of choice: FormatChoice) -> String? {
        let heard = (choice as? FormatChoiceSeparate)?.audio ?? (choice as? FormatChoiceAudioOnly)?.audio ?? (choice as? FormatChoiceCombined)?.stream
        return heard?.audioTrack?.id
    }

    // MARK: What happened, for Report a problem

    /// When the video playing was asked for, to time its steps from.
    private var askedAt = Date()
    private var startedNoted = false
    /// When playing stopped to wait for data partway through.
    private var stalledAt: Date?

    /// Notes a step of starting the video playing, with how long after it was asked for.
    private func mark(_ what: String) {
        let ms = Int(Date().timeIntervalSince(askedAt) * 1000)
        Diagnostics.shared.info(area: "playback", text: "\(id ?? "-"): \(what) (+\(ms) ms)")
    }

    /// The video playing stopped to wait for data, after it had started.
    private func stalled(_ item: AVPlayerItem?) {
        guard item === player.currentItem, startedNoted, stalledAt == nil else { return }
        stalledAt = Date()
    }

    /// Notes why the item playing failed: the error's domain, code and words, where it was, and the last
    /// error the player logged, with the server's name only, never the whole address.
    private func noteFailure(_ item: AVPlayerItem) {
        var words = "\(id ?? "-"): \(Self.isStream(item) ? "stream" : "files") failed at \(Int(position)) s"
        if let error = item.error as NSError? {
            words += ": \(error.domain) \(error.code), \(error.localizedDescription)"
        }
        if let last = item.errorLog()?.events.last {
            let host = last.uri.flatMap { URL(string: $0)?.host } ?? "?"
            words += "; last logged: \(last.errorDomain) \(last.errorStatusCode) from \(host)"
        }
        Diagnostics.shared.problem(area: "playback", text: words)
    }

    /// A start slower than this, or a wait for data longer than that, is noted as a warning.
    private static let slowStartMs = 5000
    private static let stallNotedMs = 1000

    /// Videos whose stream of one address didn't play this time: they play from their files instead.
    private var streamRefused = Set<String>()

    /// The stream of one address for what was found, unless a sound track was picked, which only the files
    /// carry, or the stream already failed for this video.
    private func hlsFor(_ playable: ResolutionPlayable) -> String? {
        guard audioPicked == nil, !streamRefused.contains("\(playable.info.id)") else { return nil }
        return playable.info.hlsManifestUrl
    }

    /// Watches the item just started: if the stream of one address can't be played, the video goes on from
    /// its files; if the files can't either, the person is told, instead of waiting on a spinner for ever.
    private func watch(_ item: AVPlayerItem, _ playable: ResolutionPlayable, _ choice: FormatChoice, from seconds: Double, play: Bool) {
        let video = "\(playable.info.id)"
        starting = item
        Task { @MainActor in
            defer { if starting === item { starting = nil } }
            for _ in 0..<240 {
                if item.status != .unknown { break }
                try? await Task.sleep(for: .milliseconds(250))
            }
            guard player.currentItem === item, id == video else { return }
            if item.status == .readyToPlay { mark("ready") }
            if item.status == .unknown { mark("still not ready after a minute") }
            guard item.status == .failed else { return }
            noteFailure(item)
            if Self.isStream(item) {
                streamRefused.insert(video)
                prepared.removeAll { $0.id == video }
                let at = position > 0 ? position : seconds
                await start(playable, choice, at: at, play: play)
            } else {
                // Before saying only that it can't play, the service is asked once more, so a video taken down,
                // made private or kept from this country says so, as it would have on opening.
                let why = await refusal(video)
                guard id == video else { return }
                fail(why ?? "This video can't be played right now.")
            }
        }
    }

    /// What the service says when it won't give `id` now, such as that it is private, or nil when it isn't refused.
    private func refusal(_ id: String) async -> String? {
        found[id] = nil
        return (await find(id).value as? ResolutionRefused)?.reason
    }

    func retry() {
        guard let again = asked else { return }
        replacePlayer()
        takeSound()
        let at = position > 0 ? position : again.start
        found[again.id] = nil
        searches[again.id] = nil
        id = nil
        load(again.id, start: at, loop: again.loop)
    }

    /// When the app last went to the background, to tell on its return how long it was away.
    private var leftAt: Date?

    /// The app went to the background.
    func leftApp() {
        leftAt = Date()
    }

    /// Back in front. The sound is taken back first: a call or another app may have had it meanwhile, and
    /// without it every video after would wait for ever. After a while away, what was made ready ahead is let
    /// go, its connections likely closed while the iPhone held the app still, and the player is made anew, as
    /// closing and opening the app did: a video paused or waiting is opened again from where it was, so Play
    /// goes on at once rather than to a black picture and a spinner; one that played on in the background is left.
    /// However short the time away, a paused video whose item failed meanwhile, that lost its item, or whose links
    /// are too old to count on is opened again the same way, at the same moment and quality and still paused; one
    /// that is fine has its picture drawn again, which the iPhone can leave black after the app was away.
    func cameBack() {
        takeSound()
        forgetWait()
        let left = leftAt
        leftAt = nil
        let away = left.map { Date().timeIntervalSince($0) } ?? 0
        let long = away >= Self.longAwaySeconds
        if long {
            mark("back after \(Int(away)) s away")
            prepared.removeAll()
        }
        if inPictureInPicture || player.timeControlStatus == .playing {
            guard long else { return }
            let next = wanted
            ready(nil)
            ready(next)
            return
        }
        guard let video = id, asked?.id == video, problem == nil, !ended else {
            // Play on a video that ended opens it again from the start, should this player have no item left.
            if long { replacePlayer() }
            return
        }
        let item = player.currentItem
        let failed = player.status == .failed || item?.status == .failed
        let missing = item == nil && !resolving
        let stale = !resolving && linksAreStale
        guard long || failed || missing || stale else {
            if left != nil { redrawPicture() }
            return
        }
        let why = failed ? "its item failed while away" : missing ? "it had no item left" : stale ? "its links are too old to count on" : "back after \(Int(away)) s away"
        reopen(play: resolving ? !wantsPaused : player.rate != 0, fresh: failed || stale, why: why)
    }

    /// Whether the links the video playing was found with are too old to count on: a video paused for hours
    /// is found afresh before it goes on, rather than failing as it starts to fetch again.
    private var linksAreStale: Bool {
        guard let video = id, let playable = nowPlaying, "\(playable.info.id)" == video, let since = found[video]?.1 else { return false }
        return LinkAgeKt.linksStale(validForSeconds: playable.info.linksValidForSeconds, ageSeconds: Int64(Date().timeIntervalSince(since)))
    }

    /// Draws the paused picture again where it stands, as a seek to the very moment does.
    private func redrawPicture() {
        guard let item = player.currentItem, item.status == .readyToPlay, player.rate == 0, goingTo == nil, !soundOnly else { return }
        player.seek(to: item.currentTime(), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    /// Play on a video that can't go on as it is: its player or item failed, it has no item any more, or its links
    /// are too old to count on after a long pause. It is opened again from where it stands, at its quality, and plays.
    /// False when it can go on as it is.
    private func reopenToPlay() -> Bool {
        guard let video = id, asked?.id == video, !resolving, problem == nil, !live else { return false }
        let item = player.currentItem
        let failed = player.status == .failed || item?.status == .failed
        let stale = linksAreStale
        guard failed || item == nil || stale else { return false }
        if ended || (item == nil && duration > 0 && position >= duration - 0.5) {
            // An ended video starts again from the beginning.
            ended = false
            position = 0
            asked?.start = 0
        }
        reopen(play: true, fresh: failed || stale, why: failed ? "Play on a failed item" : item == nil ? "Play with no item" : "Play on links too old to count on")
        return true
    }

    /// Finds the video asked for afresh and plays it on from where it was, or leaves it paused there, on new links
    /// and a new connection; `picked` is the quality to go back to once it is found.
    private func restartFresh(play: Bool = true, picked: Int? = nil) {
        guard let again = asked else { return }
        let at = position > 0 ? position : again.start
        let tries = kicks
        found[again.id] = nil
        searches[again.id] = nil
        id = nil
        pickAgain = picked
        load(again.id, start: at, loop: again.loop, paused: !play)
        kicks = tries
    }

    /// Away at least this long, what was made ready ahead and the player itself are made again on the way back.
    private static let longAwaySeconds: TimeInterval = 30

    // MARK: A video that isn't getting anywhere

    /// The quality to go back to once a video is found afresh.
    private var pickAgain: Int?
    /// Whether the video being found is to stay paused once it is.
    private var wantsPaused = false
    /// Play was pressed while the video was being opened again paused: it plays once it is.
    private var playAsked = false
    /// Pause was pressed while the video was being found or opened again playing: it stays paused once it is.
    private var pauseAsked = false
    /// The item just started, whose start looks after its failing; any other item failing is the once-a-second look's.
    private weak var starting: AVPlayerItem?
    /// Whether the player was going, playing or waiting to, at its last reading before its item failed.
    private var lastGoing = false
    /// Where the item just made is being taken: until it gets there that is where the video is, not the 0 a new item reads.
    private var goingTo: Double?
    /// The sound was taken away, or couldn't be had, and is to be asked for again before anything plays.
    private var soundLost = false
    /// How many times this video has been opened again without playing on since.
    private var kicks = 0
    /// Where the video last stood and what it had fetched, and since when.
    private var wait: Wait?
    /// Since when the video has been moving, to tell it has truly got going again.
    private var movingSince: Date?

    private struct Wait {
        var time: Double
        var timeAt: Date
        var fetched: Double
        var fetchedAt: Date
        var pushedAt: Date?
    }

    private func forgetWait() {
        wait = nil
        movingSince = nil
        kicks = 0
        goingTo = nil
    }

    /// Asks for the sound, which a video waits on for ever without it.
    private func takeSound() {
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
            try AVAudioSession.sharedInstance().setActive(true)
            soundLost = false
        } catch {
            soundLost = true
            let error = error as NSError
            Diagnostics.shared.problem(area: "playback", text: "the sound couldn't be had: \(error.domain) \(error.code), \(error.localizedDescription)")
        }
    }

    /// Lets go of the player and makes a new one. The system can leave a player unable to play anything again, as
    /// after the app has been held still a while, and nothing says so but every video after it waiting for ever.
    private func replacePlayer() {
        let next = wanted
        ready(nil)
        spare = nil
        let gone = player
        gone.pause()
        countData()
        gone.replaceCurrentItem(with: nil)
        unwatch(gone)
        let made = AVPlayer()
        made.isMuted = muted
        player = made
        watch(made)
        ready(next)
    }

    /// Opens what plays now again from where it is, playing or paused as told, on a new player and new connections.
    /// With `fresh`, or links too old to count on, the video is found afresh first.
    private func reopen(play: Bool, fresh: Bool = false, lowStart: Bool = false, why: String) {
        guard let video = asked?.id, id == video else { return replacePlayer() }
        mark("opened again at \(Int(position)) s, \(play ? "playing" : "paused"): \(why)")
        replacePlayer()
        takeSound()
        prepared.removeAll { $0.id == video }
        finding?.cancel()
        wait = nil
        askedAt = Date()
        startedNoted = false
        let picked = qualityPicked ? quality : nil
        let linksAge = found[video].map { Date().timeIntervalSince($0.1) } ?? .infinity
        guard !fresh, linksAge < Self.linksCountedOnSeconds, let playable = nowPlaying, "\(playable.info.id)" == video else {
            wantsPaused = !play
            return restartFresh(play: play, picked: picked)
        }
        // A quality picked stays picked, rather than starting low: from there the player could stay down at the bottom.
        if let picked {
            resolving = true
            wantsPaused = !play
            readPlayer()
            if setQuality(picked, going: play) { return }
        }
        let choice = streaming ?? playable.choice
        let at = position
        resolving = true
        wantsPaused = !play
        readPlayer()
        finding = Task { @MainActor in await start(playable, choice, at: at, play: play, exact: true, lowStart: lowStart) }
    }

    /// Tried in turn: the same links on a new player, starting low unless a quality was picked; then links found afresh;
    /// then the person is told.
    private func kick(_ why: String, going: Bool) {
        kicks += 1
        wait = nil
        Diagnostics.shared.warn(area: "playback", text: "\(id ?? "-"): \(why)")
        switch kicks {
        case 1: reopen(play: going, lowStart: true, why: why)
        case 2: reopen(play: going, fresh: true, why: why)
        default: fail("This video isn't loading. Check your connection and try again.")
        }
    }

    /// Looked at once a second. The player waits for as long as it likes, for a connection closed while the app was
    /// away for ever, so here a video that wants to play and isn't getting anywhere is opened again rather than
    /// spinning until the app is closed. Nothing is done with no connection, or while what it fetches keeps coming.
    private func lookAtPlayer() {
        guard id != nil else { return }
        if player.status == .failed {
            let error = player.error as NSError?
            // Opened again playing only if it was going, or, while being found, was to: a video paused stays paused.
            return kick("the player itself failed: \(error?.domain ?? "?") \(error?.code ?? 0)", going: resolving ? !wantsPaused : (player.rate != 0 || lastGoing))
        }
        guard problem == nil, !ended else {
            wait = nil
            return
        }
        let now = Date()
        let online = NetworkState.shared.online
        if resolving {
            wait = nil
            if online && now.timeIntervalSince(askedAt) >= Self.findingLimitSeconds {
                kick("still not found after \(Int(now.timeIntervalSince(askedAt))) s", going: !wantsPaused || playAsked)
            }
            return
        }
        // An item that failed once it had started, as one paused while the app was away can when its connection is
        // closed: the player says nothing more and holds its last picture, or black, for ever, paused or not. It is
        // opened again from the same moment, playing on or staying paused as it was.
        if let item = player.currentItem, item.status == .failed, item !== starting {
            wait = nil
            guard online else { return }
            noteFailure(item)
            return kick("its item failed at \(Int(position)) s", going: lastGoing)
        }
        guard let item = player.currentItem, player.rate != 0 || player.timeControlStatus != .paused || goingTo != nil else {
            wait = nil
            movingSince = nil
            return
        }
        let time = player.currentTime().seconds
        let fetched = Double(fetchedBytes(item)) + (item.loadedTimeRanges.map { $0.timeRangeValue.end.seconds }.max() ?? 0)
        guard var seen = wait else {
            wait = Wait(time: time, timeAt: now, fetched: fetched, fetchedAt: now)
            return
        }
        if abs(time - seen.time) > Self.movedSeconds {
            wait = Wait(time: time, timeAt: now, fetched: fetched, fetchedAt: now)
            let since = movingSince ?? now
            movingSince = since
            if now.timeIntervalSince(since) >= Self.goingAgainSeconds { kicks = 0 }
            return
        }
        movingSince = nil
        // The time watcher says nothing while the time stands still: the spinner and what has loaded follow from here.
        readPlayer()
        if fetched != seen.fetched {
            seen.fetched = fetched
            seen.fetchedAt = now
        }
        let ahead = (item.loadedTimeRanges.map(\.timeRangeValue).first { $0.start.seconds <= time + 0.5 && $0.end.seconds >= time }?.end.seconds ?? time) - time
        // Enough has come: the player can wait far longer than it needs to, judging how the connection will do.
        if player.timeControlStatus == .waitingToPlayAtSpecifiedRate, goingTo == nil, item.status == .readyToPlay, ahead >= Self.enoughAheadSeconds,
           seen.pushedAt.map({ now.timeIntervalSince($0) >= Self.pushEverySeconds }) ?? true {
            seen.pushedAt = now
            player.playImmediately(atRate: speed)
        }
        wait = seen
        guard online else { return }
        let standing = now.timeIntervalSince(seen.timeAt)
        let silent = now.timeIntervalSince(seen.fetchedAt)
        if silent >= Self.stuckSeconds || (ahead >= Self.enoughAheadSeconds && standing >= Self.stuckWithDataSeconds) {
            let reason = player.reasonForWaitingToPlay?.rawValue ?? "no reason given"
            kick("stuck \(Int(standing)) s at \(Int(position)) s, \(Int(silent)) s with nothing coming, \(Int(ahead)) s ahead, status \(player.timeControlStatus.rawValue), item \(item.status.rawValue), \(reason)", going: player.rate != 0 || !wantsPaused)
        }
    }

    private static let lookEverySeconds: Double = 1

    /// The look once a second runs only while a video is open in the player: with none, it has nothing to look
    /// at, and waking the app every second for nothing costs battery.
    private func lookWhileOpen() {
        guard id != nil else {
            lookingAtPlayer?.cancel()
            lookingAtPlayer = nil
            return
        }
        guard lookingAtPlayer == nil else { return }
        lookingAtPlayer = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(Self.lookEverySeconds))
                guard let self, !Task.isCancelled else { return }
                self.lookAtPlayer()
            }
        }
    }
    /// Past this with nothing fetched, or with plenty fetched and the time still standing, a video is taken as stuck.
    private static let stuckSeconds: TimeInterval = 8
    private static let stuckWithDataSeconds: TimeInterval = 6
    /// With this much ready ahead, a video waiting is told to go on.
    private static let enoughAheadSeconds: Double = 4
    private static let pushEverySeconds: TimeInterval = 3
    /// The time has to move by more than this to count, and for this long before the video counts as going again.
    private static let movedSeconds: Double = 0.05
    private static let goingAgainSeconds: TimeInterval = 15
    /// How long finding a video's streams may take before it is tried again.
    private static let findingLimitSeconds: TimeInterval = 30
    /// How old a video's links may be and still be used to open it again; found afresh after that.
    private static let linksCountedOnSeconds: TimeInterval = 1800
    /// Opened again after it couldn't keep up, a video starts at this and climbs.
    private static let lowStartHeight = 480

    /// Stops and lets go of the video, as when the player is closed.
    func stop() {
        previewing = false
        finding?.cancel()
        findingOnline?.cancel()
        online = nil
        player.pause()
        countData()
        player.replaceCurrentItem(with: nil)
        id = nil
        title = nil
        nowPlaying = nil
        streaming = nil
        audioTracks = []
        audioTrack = nil
        audioPicked = nil
        asked = nil
        forgetWait()
        playing = false
        loading = false
        problem = nil
        artwork = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    // MARK: Leaving the app

    /// The picture the system's floating window takes over when the app is left.
    func attach(_ layer: AVPlayerLayer) {
        guard AVPictureInPictureController.isPictureInPictureSupported() else { return }
        if pip?.playerLayer !== layer {
            pip = AVPictureInPictureController(playerLayer: layer)
            pip?.delegate = self
        }
        let leave = preferences?.current.onLeave
        pip?.canStartPictureInPictureAutomaticallyFromInline = leave == LeaveAction.pictureinpicture || leave == LeaveAction.popup
    }

    /// Told when the person taps the system's floating window to come back to the app: the player opens.
    var onRestore: (() -> Void)?

    /// The picture the video shows now, from the player's own output, with nothing over it; nil when none is drawn.
    func currentFrame() async -> CGImage? {
        guard let item = player.currentItem else { return nil }
        let output = AVPlayerItemVideoOutput(pixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
        item.add(output)
        defer { item.remove(output) }
        // Paused, the player draws no new picture by itself: a seek to where it is draws this one again.
        if player.timeControlStatus != .playing {
            _ = await player.seek(to: item.currentTime(), toleranceBefore: .zero, toleranceAfter: .zero)
        }
        for _ in 0..<40 {
            let now = item.currentTime()
            if output.hasNewPixelBuffer(forItemTime: now), let buffer = output.copyPixelBuffer(forItemTime: now, itemTimeForDisplay: nil) {
                var image: CGImage?
                _ = VTCreateCGImageFromCVPixelBuffer(buffer, options: nil, imageOut: &image)
                return image
            }
            try? await Task.sleep(for: .milliseconds(50))
        }
        return nil
    }

    /// Ends picture in picture, as when the app is opened again while it shows: the picture comes back into the app.
    func endPictureInPicture() {
        if pip?.isPictureInPictureActive == true { pip?.stopPictureInPicture() }
    }

    /// The app went to the background or came back: the sound carries on, or it pauses, as the settings say.
    /// Only leaving set to pause, or kept to headphones with none connected, pauses it; the floating window
    /// carries it when it opens, and when it doesn't, as when the phone is locked, the sound carries on.
    func leftApp(_ left: Bool) {
        leavings &+= 1
        let leave = preferences?.current.onLeave
        guard left else {
            backgrounded = false
            // Back in the app, the picture comes back, unless on-the-go mode or Sound only plays the sound only.
            pictureOff(soundOnly)
            showPicturesAgain()
            return
        }
        let wanted = playingWhenLeft || playing || player.rate != 0
        // Left paused: its picture is kept as a still, should the system let the player's own go while away.
        if !wanted, id != nil { keepStill() }
        guard wanted, id != nil else { return }
        if leave == LeaveAction.pause {
            pause()
            Diagnostics.shared.info(area: "player", text: "paused on leaving: leaving the app is set to pause")
            return
        }
        if leave == LeaveAction.background, preferences?.current.backgroundOnlyWithHeadphones == true, !Self.listeningPrivately() {
            // Kept to headphones, a car or a speaker: with none connected, the sound never plays out loud by surprise.
            pause()
            Diagnostics.shared.info(area: "player", text: "paused on leaving: no headphones or speaker connected")
            return
        }
        guard leave == LeaveAction.pictureinpicture || leave == LeaveAction.popup else { return keepSound() }
        // The floating window opens as the app is left for the home screen, but not as the phone locks: a
        // moment later, without it, the sound carries on alone.
        if pip?.isPictureInPicturePossible != true {
            Diagnostics.shared.warn(area: "playback", text: "picture-in-picture wasn't possible when the app was left")
        }
        let leaving = leavings
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(600))
            guard self.leavings == leaving, !self.inPictureInPicture, self.pip?.isPictureInPictureActive != true else { return }
            self.keepSound()
        }
    }

    /// In the background without the floating window: every picture lets go of the player, which is what lets
    /// the sound go on, and the picture's track is switched off, saving battery; what played plays on, at its speed.
    private func keepSound() {
        backgrounded = true
        letGoOfPictures()
        pictureOff(true)
        if player.rate == 0 {
            player.play()
            player.rate = speed
        }
        Diagnostics.shared.info(area: "player", text: "sound carries on in the background")
        // The system may pause it once more as the picture goes; it plays on again.
        let leaving = leavings
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(300))
            guard self.leavings == leaving, self.backgrounded, self.player.rate == 0 else { return }
            self.player.play()
            self.player.rate = self.speed
        }
    }

    /// The floating window was closed while the app stays in the background and the sound plays on: the picture is
    /// switched off, as leaving without the window does, so the video's picture isn't fetched and decoded for no one.
    /// Back in the app, it comes back as it does after any time away.
    private func windowClosedAway() {
        let leaving = leavings
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(600))
            guard self.leavings == leaving, !self.inPictureInPicture, !self.backgrounded, self.player.rate != 0,
                  UIApplication.shared.applicationState == .background else { return }
            self.backgrounded = true
            self.letGoOfPictures()
            self.pictureOff(true)
            Diagnostics.shared.info(area: "player", text: "the floating window closed in the background: only the sound plays on")
        }
    }

    /// Takes the player out of every picture now; the screens put it back when the app is in front again.
    private func letGoOfPictures() {
        pictures.removeAll { $0.layer == nil }
        for index in pictures.indices {
            guard let layer = pictures[index].layer, let shown = layer.player else { continue }
            pictures[index].held = shown
            pictures[index].showedPlaying = shown === player
            layer.player = nil
        }
    }

    /// Back in the app, every picture let go of on leaving it shows its player again at once, the one that showed
    /// the video playing showing the player playing now, made anew meanwhile or not. Left to the screens, a picture
    /// not drawn again, such as one under the player, stayed black until something else changed.
    private func showPicturesAgain() {
        pictures.removeAll { $0.layer == nil }
        for index in pictures.indices {
            let picture = pictures[index]
            pictures[index].held = nil
            pictures[index].showedPlaying = false
            guard !soundOnly, let layer = picture.layer, layer.player == nil else { continue }
            if picture.showedPlaying { layer.player = player } else if let held = picture.held { layer.player = held }
        }
    }

    /// Keeps track of a picture that shows a player, for letting go of them all on leaving the app.
    func shows(_ layer: AVPlayerLayer) {
        guard !pictures.contains(where: { $0.layer === layer }) else { return }
        pictures.removeAll { $0.layer == nil }
        pictures.append(WeakPicture(layer: layer))
    }

    /// Plays only the sound, for on-the-go mode or Sound only, the way leaving the app does: the picture's
    /// track is switched off and the picture lets go of the player; or brings the picture back. Coming back
    /// to the app keeps it off while either is on.
    func setSoundOnly(_ on: Bool) {
        guard soundOnly != on else { return }
        soundOnly = on
        pictureOff(on || backgrounded)
        Diagnostics.shared.info(area: "player", text: on ? "sound only: the picture is off" : "the picture is back")
    }

    /// Pitch follows speed: the sound is played faster or slower as a record is, higher or lower with it;
    /// otherwise the pitch stays put whatever the speed. Each new video's sound is set as it is read.
    private func followPitch() {
        guard let item = player.currentItem else { return }
        let wanted: AVAudioTimePitchAlgorithm = preferences?.current.pitchFollowsSpeed == true ? .varispeed : .timeDomain
        if item.audioTimePitchAlgorithm != wanted { item.audioTimePitchAlgorithm = wanted }
    }

    /// Plays at twice the speed picked through a pause, or back at that speed once it is over, leaving the
    /// speed picked as it is, so the menus show it and a hold or a pause comes back to it.
    private func hurrySilence(_ on: Bool) {
        let was = silenceHurried
        silenceHurried = on
        // Paused, the player has no rate to change; playing on, it comes back to the speed picked by itself.
        guard player.rate != 0 else { return }
        if on {
            let hurried = min(speed * 2, Self.mostSilenceRate)
            if player.rate != hurried { player.rate = hurried }
        } else if was, player.rate != speed {
            player.rate = speed
        }
    }

    private static let mostSilenceRate: Float = 4

    /// Keeps where the video open in the player is, every few seconds, while history is kept.
    private func keepPlace() {
        guard let id, id == keepsPlaceOf, !live, duration > 0, let library, preferences?.current.keepsHistory == true else { return }
        let whole = Int64(position)
        guard kept.id != id || abs(whole - kept.seconds) >= Self.keepEverySeconds else { return }
        kept = (id, whole)
        let length = Int64(duration)
        LibraryWrites.run { library.progress(id: id, positionSeconds: whole, lengthSeconds: length) }
    }

    private static let keepEverySeconds: Int64 = 5

    /// Whether the sound goes to headphones, a car, a speaker or a screen, rather than the phone's own speaker.
    static func listeningPrivately() -> Bool {
        let away: Set<AVAudioSession.Port> = [.headphones, .bluetoothA2DP, .bluetoothLE, .bluetoothHFP, .carAudio, .airPlay, .usbAudio, .lineOut, .HDMI]
        return AVAudioSession.sharedInstance().currentRoute.outputs.contains { away.contains($0.portType) }
    }

    /// Switches the picture of what plays off, so only the sound plays, or back on. Kept up as videos
    /// change while the app is away, since each new one starts with its picture on.
    private func pictureOff(_ off: Bool) {
        for track in player.currentItem?.tracks ?? [] where track.assetTrack?.mediaType == .video && track.isEnabled == off {
            track.isEnabled = !off
        }
    }

    // MARK: Reading the player

    private func fail(_ reason: String) {
        resolving = false
        problem = reason
        loading = false
        playing = false
    }

    private func readPlayer() {
        // A video that starts after all, after it was said it couldn't, plays without the old message over it.
        if problem != nil, id != nil, player.currentItem != nil, player.timeControlStatus == .playing {
            problem = nil
            resolving = false
        }
        guard id != nil, problem == nil else { return }
        if !startedNoted && player.timeControlStatus == .playing {
            startedNoted = true
            mark("playing")
            // How long the video took to show, the way Android notes its first picture.
            let ms = Int(Date().timeIntervalSince(askedAt) * 1000)
            let words = "\(id ?? "-"): first picture after \(ms) ms"
            if ms > Self.slowStartMs { Diagnostics.shared.warn(area: "playback", text: words) } else { Diagnostics.shared.info(area: "playback", text: words) }
        }
        if let since = stalledAt, player.timeControlStatus == .playing {
            stalledAt = nil
            let ms = Int(Date().timeIntervalSince(since) * 1000)
            if ms > Self.stallNotedMs {
                Diagnostics.shared.warn(area: "playback", text: "\(id ?? "-"): stopped to load for \(ms) ms at \(Int(position)) s")
            }
        }
        let status = player.timeControlStatus
        if player.currentItem?.status != .failed { lastGoing = player.rate != 0 }
        // Set only when they change: each set tells every screen observing the player, four times a second.
        let nowPlaying = status == .playing
        // Stopped however it stopped (a call, another app's sound, headphones taken out, the system), the
        // moment it stands on is kept as a still too, not only after Pause was pressed.
        if playing && !nowPlaying && status == .paused { keepStill() }
        if playing != nowPlaying { playing = nowPlaying }
        // Started: the player keeps as much ahead as it judges best from here on.
        if playing, let item = player.currentItem, item.preferredForwardBufferDuration != 0 { item.preferredForwardBufferDuration = 0 }
        let nowLoading = resolving || status == .waitingToPlayAtSpecifiedRate || goingTo != nil
        if loading != nowLoading { loading = nowLoading }
        let now = player.currentTime().seconds
        if let goingTo {
            position = goingTo
        } else if now.isFinite {
            position = now
        }
        if live { readLiveWindow() }
        // Where the person is, kept every few seconds from here too, so the history follows in the background.
        keepPlace()
        // The marked parts are skipped from here, where the readings go on with the sound in the background.
        if let id, !live {
            SponsorSkip.shared.moved(id: id, positionMs: Int64(position * 1000), preferences: preferences?.current, channel: id == keepsPlaceOf ? openChannel : nil) { [weak self] in
                self?.seek(to: $0)
            }
        }
        // Auto speed follows the talking from here too, for the video open in the player and not a song.
        if let id, !live {
            AutoSpeedRunner.shared.moved(id: id, open: id == keepsPlaceOf && !openIsSong, positionMs: Int64(position * 1000), speed: speed, preferences: preferences?.current) { setSpeed($0) }
        }
        // Skip silence hurries through the pauses between caption lines of the video open in the player.
        let hurry = id.map { id in
            !live && SkipSilenceRunner.shared.hurry(id: id, open: id == keepsPlaceOf && !openIsSong && !openIsShort, held: speedHeld, positionMs: Int64(position * 1000), preferences: preferences?.current)
        } ?? false
        hurrySilence(hurry)
        let loaded = player.currentItem?.loadedTimeRanges.map(\.timeRangeValue).first { $0.start.seconds <= position + 0.5 && $0.end.seconds >= position }
        buffered = loaded.map { max($0.end.seconds, position) } ?? position
        if let read = player.currentItem?.duration.seconds, read.isFinite, read > 0, min(read, localEnd ?? read) != duration {
            duration = min(read, localEnd ?? read)
        }
        pictureOff(backgrounded || soundOnly)
        followPitch()
        // The data used is counted each second, not at every reading: the player's log is copied to count it.
        reads &+= 1
        if reads % 4 == 0 { countData() }
    }

    /// Readings of the player so far, for counting the data used every fourth one.
    private var reads = 0

    private func reachedEnd() {
        if loop {
            player.seek(to: .zero)
            player.play()
        } else {
            ended = true
            readPlayer()
        }
    }

    // MARK: Lock screen

    private func setUpRemoteControls() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.play() }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.pause() }
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.toggle() }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let seconds = event.positionTime
            Task { @MainActor in self?.seek(to: seconds) }
            return .success
        }
        // Next and Previous go where the player's own buttons go; off until the player says there is somewhere to go.
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipNext?() }
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipPrevious?() }
            return .success
        }
        center.nextTrackCommand.isEnabled = false
        center.previousTrackCommand.isEnabled = false
        // With "Headphone buttons jump", the buttons outside the app jump instead: headphones, a watch or the car,
        // and the lock screen's own, which can't be told apart on the iPhone.
        center.skipForwardCommand.addTarget { [weak self] event in
            let seconds = (event as? MPSkipIntervalCommandEvent)?.interval ?? 10
            Task { @MainActor in self?.jump(by: seconds) }
            return .success
        }
        center.skipBackwardCommand.addTarget { [weak self] event in
            let seconds = (event as? MPSkipIntervalCommandEvent)?.interval ?? 10
            Task { @MainActor in self?.jump(by: -seconds) }
            return .success
        }
        center.skipForwardCommand.isEnabled = false
        center.skipBackwardCommand.isEnabled = false
    }

    /// Jumps on or back by `seconds`, kept inside the video.
    private func jump(by seconds: Double) {
        guard id != nil, !live else { return }
        seek(to: min(max(position + seconds, 0), duration > 0 ? duration : position + max(seconds, 0)))
    }

    /// Puts the buttons outside the app as the settings say: Next and Previous changing video, or, with
    /// "Headphone buttons jump", jumps of the double-tap jump in their place. Called as the settings change.
    func applyButtons(_ given: Preferences? = nil) {
        let prefs = given ?? preferences?.current
        let jumps = prefs?.buttonsJump ?? false
        let seconds = [NSNumber(value: Int(prefs?.seekSeconds ?? 10))]
        let center = MPRemoteCommandCenter.shared()
        center.skipForwardCommand.preferredIntervals = seconds
        center.skipBackwardCommand.preferredIntervals = seconds
        center.skipForwardCommand.isEnabled = jumps
        center.skipBackwardCommand.isEnabled = jumps
        center.nextTrackCommand.isEnabled = !jumps && skipNext != nil
        center.previousTrackCommand.isEnabled = !jumps && skipPrevious != nil
    }

    /// What Next and Previous do outside the app: on the lock screen, in Control Center and on headphones.
    private var skipNext: (() -> Void)?
    private var skipPrevious: (() -> Void)?

    /// Sets what Next and Previous do outside the app, as the player on screen does; nil turns one off there.
    func setSkips(next: (() -> Void)?, previous: (() -> Void)?) {
        skipNext = next
        skipPrevious = previous
        applyButtons()
    }

    private func updateNowPlaying() {
        if previewing {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            return
        }
        guard let title else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: title,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position,
            MPNowPlayingInfoPropertyPlaybackRate: player.timeControlStatus == .playing ? Double(speed) : 0,
        ]
        if let channelName { info[MPMediaItemPropertyArtist] = channelName }
        if let id {
            if artwork?.id != id { fetchArtwork(id) }
            if let picture = artwork?.picture { info[MPMediaItemPropertyArtwork] = picture }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    /// The picture on the lock screen, and the video it is for: fetched once per video.
    private var artwork: (id: String, picture: MPMediaItemArtwork?)?

    /// Fetches the lock screen's picture for `id` once, made small enough to keep, and shows it when it comes.
    private func fetchArtwork(_ id: String) {
        artwork = (id, nil)
        guard let address = artworkAddress(id) else { return }
        Task { @MainActor in
            let fetched: Data? = address.isFileURL
                ? await Task.detached(priority: .utility) { try? Data(contentsOf: address) }.value
                : (try? await URLSession.shared.data(from: address))?.0
            guard let data = fetched else { return }
            let decoded = await Task.detached(priority: .utility) { Self.decodeArtwork(data) }.value
            guard let image = decoded, artwork?.id == id else { return }
            artwork = (id, Self.artwork(of: image))
            if self.id == id { updateNowPlaying() }
        }
    }

    /// Where the lock screen's picture for `id` is: the largest of the video's own pictures,
    /// a download's picture, or else the service's usual picture for the video.
    private func artworkAddress(_ id: String) -> URL? {
        let pictures = nowPlaying.flatMap { "\($0.info.id)" == id ? $0.info.thumbnails : nil } ?? []
        let largest = pictures.max { ($0.width?.intValue ?? 0) * ($0.height?.intValue ?? 0) < ($1.width?.intValue ?? 0) * ($1.height?.intValue ?? 0) }
        if let url = largest?.url { return URL(string: url) }
        // A download's picture kept on the phone shows with no connection.
        if let kept = downloads?.state(id: id)?.pictureFile {
            let file = URL(fileURLWithPath: kept)
            let here = FileManager.default.fileExists(atPath: file.path) ? file : Services.downloadsFolder.appendingPathComponent(file.lastPathComponent)
            if FileManager.default.fileExists(atPath: here.path) { return here }
        }
        return URL(string: downloads?.state(id: id)?.picture ?? "https://i.ytimg.com/vi/\(id)/hqdefault.jpg")
    }

    /// The lock screen's picture. The system asks for it from a thread of its own, so it is made away
    /// from the main thread's rules.
    nonisolated private static func artwork(of image: UIImage) -> MPMediaItemArtwork {
        MPMediaItemArtwork(boundsSize: image.size) { _ in image }
    }

    /// Decodes the lock screen's picture at no more than 600 pixels across.
    nonisolated private static func decodeArtwork(_ data: Data) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 600,
        ]
        guard let picture = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: picture)
    }

    // MARK: Stats for nerds

    /// The streams playing now, for Stats for nerds: nil for a download or a broadcast.
    private var streaming: FormatChoice?

    /// How the video playing is played, for the curious, as named lines: shown under Stats for nerds.
    /// Empty when nothing is playing.
    func stats() -> [(name: String, value: String)] {
        guard let id else { return [] }
        var lines: [(name: String, value: String)] = [("Video", id)]
        let playable = nowPlaying.flatMap { "\($0.info.id)" == id ? $0 : nil }
        if let playable {
            lines.append(("Found through", playable.door.key + (playable.wholeFile ? "" : ", links that stop partway")))
        } else if downloads?.local(id: id) != nil {
            lines.append(("Playing from", "This device"))
        }
        let choice = playable == nil ? nil : streaming
        let item = player.currentItem
        let picture = (choice as? FormatChoiceSeparate)?.video ?? (choice as? FormatChoiceCombined)?.stream
        let size = item?.presentationSize ?? .zero
        if size.width > 0 || picture != nil {
            let shown: String? = size.width > 0
                ? "\(Int(size.width))×\(Int(size.height))"
                : Self.positive(picture?.width).flatMap { wide in Self.positive(picture?.height).map { "\(wide)×\($0)" } }
            let parts: [String?] = [
                shown,
                Self.positive(picture?.fps).map { "\($0) fps" },
                picture?.codecs.first,
                Self.positive(picture?.bitrate).map { Self.rateText(Int64($0)) },
                picture.map { "itag \($0.itag)" },
            ]
            lines.append(("Picture", parts.compactMap { $0 }.joined(separator: " · ")))
        }
        // A file with the picture and sound in one names the sound's codec second.
        let sound = (choice as? FormatChoiceSeparate)?.audio ?? (choice as? FormatChoiceAudioOnly)?.audio
        if let heard = sound ?? (choice as? FormatChoiceCombined)?.stream {
            let parts: [String?] = [
                sound == nil ? heard.codecs.dropFirst().first : heard.codecs.first,
                Self.positive(heard.audioSampleRate).map { "\(Float($0) / 1000) kHz" },
                Self.positive(heard.audioChannels).map { $0 == 1 ? "mono" : $0 == 2 ? "stereo" : "\($0) channels" },
                Self.positive(sound?.bitrate).map { Self.rateText(Int64($0)) },
                sound.map { "itag \($0.itag)" },
                sound?.audioTrack?.name,
            ]
            lines.append(("Sound", parts.compactMap { $0 }.joined(separator: " · ")))
        }
        let now = player.currentTime().seconds
        let ahead = now.isFinite
            ? (item?.loadedTimeRanges ?? []).map(\.timeRangeValue)
                .first { $0.start.seconds <= now + 0.5 && $0.end.seconds >= now }
                .map { $0.end.seconds - now } ?? 0
            : 0
        lines.append(("Buffered ahead", String(format: "%.1f s", max(ahead, 0))))
        // The player's own log of what it fetched, which it may not keep for a picture and sound
        // joined here: these two show when it has them.
        let events = item?.accessLog()?.events ?? []
        if !events.isEmpty {
            lines.append(("Dropped frames", "\(events.reduce(0) { $0 + max($1.numberOfDroppedVideoFrames, 0) })"))
        }
        if let observed = events.last?.observedBitrate, observed > 0 {
            lines.append(("Connection", Self.rateText(Int64(observed))))
        }
        if preferences?.current.evenVolume ?? true {
            lines.append(("Even volume", "\(Int((loudness * 100).rounded()))%"))
        }
        if let budget = preferences?.current.dataBudgetMb, budget > 0 {
            lines.append(("Mobile data", "\(Services.dataUsage.thisMonth / (1024 * 1024)) MB of \(budget) MB this month"))
        }
        return lines
    }

    /// A number the service may leave out or give as 0, when it is there.
    private static func positive(_ number: KotlinInt?) -> Int? {
        guard let value = number?.intValue, value > 0 else { return nil }
        return value
    }

    /// 2400000 bits a second as "2.4 Mbps".
    private static func rateText(_ bitsPerSecond: Int64) -> String {
        bitsPerSecond >= 1_000_000 ? String(format: "%.1f Mbps", Double(bitsPerSecond) / 1_000_000) : "\(bitsPerSecond / 1000) kbps"
    }

    // MARK: Making player items

    /// How sharp `choice` plays, by the picture's shorter side, the way qualities are named.
    private static func height(of choice: FormatChoice) -> Int? {
        let stream = (choice as? FormatChoiceSeparate)?.video ?? (choice as? FormatChoiceCombined)?.stream
        guard let stream, let tall = stream.height?.intValue else { return nil }
        if let wide = stream.width?.intValue { return min(wide, tall) }
        return tall
    }

    /// The service sends video and audio as separate files, so they are laid
    /// side by side in one composition and played as one.
    private static func item(for choice: FormatChoice, userAgent: String, hls: String? = nil, sdrOnly: Bool = false, startAt: Int? = nil) async throws -> AVPlayerItem? {
        let made: AVPlayerItem?
        if let hls, let url = URL(string: hls), !(choice is FormatChoiceAudioOnly) {
            // The stream the service's own iPhone app plays: one address, played as it arrives, picking its
            // sharpness as it goes, so it starts in a moment instead of after two files are opened and joined.
            var asset = AVURLAsset(url: url, options: [AVURLAssetHTTPUserAgentKey: userAgent])
            // It starts at the quality wanted rather than the list's first, a 240p one; on a screen that shows HDR
            // the player picks HDR variants itself, and with HDR turned off it is handed the list without them.
            // Should the list not come, the stream plays as it is.
            let full = size(of: choice).map { Int(min($0.width, $0.height)) } ?? Self.startHeight
            let wanted = min(full, startAt ?? full)
            var reordered = false
            if let found = await HLSMaster.load(url, userAgent: userAgent),
               let list = HLSMaster.startingAt(wanted, found.text, base: url, dropHDR: sdrOnly),
               let held = HLSPick.heldAsset(master: list, named: "start-\(UUID().uuidString)", userAgent: userAgent) {
                asset = held
                reordered = true
            }
            let item = AVPlayerItem(asset: asset)
            if reordered { item.startsOnFirstEligibleVariant = true }
            if let size = size(of: choice) { item.preferredMaximumResolution = size }
            made = item
        } else {
            made = try await streamItem(for: choice, userAgent: userAgent)
        }
        guard let item = made else { return nil }
        // It starts once a couple of seconds are in, as the Android player starts after one, instead of
        // waiting for the player's own larger margin; once playing, the player sets the margin itself.
        item.preferredForwardBufferDuration = Self.startBufferSeconds
        return item
    }

    /// The picture size `choice` plays at, as the most the stream may climb to.
    private static func size(of choice: FormatChoice) -> CGSize? {
        let stream = (choice as? FormatChoiceSeparate)?.video ?? (choice as? FormatChoiceCombined)?.stream
        guard let wide = stream?.width?.intValue, let tall = stream?.height?.intValue, wide > 0, tall > 0 else { return nil }
        return CGSize(width: wide, height: tall)
    }

    /// Whether `item` plays the stream of one address rather than files.
    private static func isStream(_ item: AVPlayerItem) -> Bool {
        guard let url = (item.asset as? AVURLAsset)?.url else { return false }
        return url.absoluteString.contains("/manifest/") || url.scheme == HLSPick.scheme
    }

    /// How much is fetched ahead before a video starts.
    private static let startBufferSeconds: TimeInterval = 2
    /// The quality a stream starts at when what was chosen doesn't say its size.
    private static let startHeight = 720

    private static func streamItem(for choice: FormatChoice, userAgent: String) async throws -> AVPlayerItem? {
        let options: [String: Any] = [AVURLAssetHTTPUserAgentKey: userAgent]
        if let separate = choice as? FormatChoiceSeparate,
           let video = url(of: separate.video.link),
           let audio = url(of: separate.audio.link) {
            // The length the service gives: a separate sound file often says nothing exact of its own, and a
            // guess from its size can be twice too long, which left black time after the video ended.
            let known = [separate.video.durationMs?.int64Value, separate.audio.durationMs?.int64Value].compactMap { $0 }.filter { $0 > 0 }.min()
            return try await combine(video: AVURLAsset(url: video, options: options), audio: AVURLAsset(url: audio, options: options), knownMs: known)
        }
        if let combined = choice as? FormatChoiceCombined, let link = url(of: combined.stream.link) {
            return AVPlayerItem(asset: AVURLAsset(url: link, options: options))
        }
        if let audioOnly = choice as? FormatChoiceAudioOnly, let link = url(of: audioOnly.audio.link) {
            return AVPlayerItem(asset: AVURLAsset(url: link, options: options))
        }
        return nil
    }

    /// A download's kept length is in whole seconds; its last part of a second is let play.
    private static let lengthRounding = 0.9

    private static func combine(video: AVURLAsset, audio: AVURLAsset, knownMs: Int64? = nil) async throws -> AVPlayerItem {
        let composition = AVMutableComposition()
        // Both files are opened at once rather than one after the other, so the video starts sooner.
        async let pictureTracks = video.loadTracks(withMediaType: .video)
        async let soundTracks = audio.loadTracks(withMediaType: .audio)
        let picture = try await pictureTracks.first
        let sound = try await soundTracks.first
        // The shorter of the two files, or the length the service gave, so nothing plays on past the video.
        let length: CMTime
        if let knownMs {
            length = CMTime(value: knownMs, timescale: 1000)
        } else {
            async let pictureLength = video.load(.duration)
            async let soundLength = audio.load(.duration)
            let both = try await [pictureLength, soundLength].filter { $0.isNumeric && $0.seconds > 0 }
            length = both.min(by: { $0.seconds < $1.seconds }) ?? .zero
        }
        let range = CMTimeRange(start: .zero, duration: length)
        for (source, type) in [(picture, AVMediaType.video), (sound, AVMediaType.audio)] {
            guard let source, let target = composition.addMutableTrack(withMediaType: type, preferredTrackID: kCMPersistentTrackID_Invalid) else { continue }
            try target.insertTimeRange(range, of: source, at: .zero)
        }
        return AVPlayerItem(asset: composition)
    }

    private static func url(of link: StreamLink) -> URL? {
        (link as? StreamLinkPlain).flatMap { URL(string: $0.url) }
    }
}

extension PlaybackWish {
    /// This wish preferring the sound track `id`; nil leaves the usual track.
    func preferringTrack(_ id: String?) -> PlaybackWish {
        doCopy(
            maxHeight: maxHeight,
            videoCodecs: videoCodecs,
            audioCodecs: audioCodecs,
            allowHdr: allowHdr,
            preferDrc: preferDrc,
            audioTrackId: id,
            originalAudio: originalAudio,
            decodeLimits: decodeLimits,
            hdrCodecs: hdrCodecs
        )
    }
}

/// The picture a paused video stood on, at `at` seconds into the video `id`.
struct PausedStill {
    let id: String
    let at: Double
    let image: UIImage
}

/// The moving picture of what the player has loaded. The main one also hands
/// its picture to picture-in-picture for when the app is left.
struct VideoSurface: UIViewRepresentable {
    @EnvironmentObject private var playback: PlaybackModel
    let player: AVPlayer
    var fill = false
    var main = false

    func makeUIView(context: Context) -> PictureView {
        let view = PictureView()
        view.backgroundColor = .clear
        // The picture takes no touches of its own, so every tap and swipe on it reaches the player's gestures.
        view.isUserInteractionEnabled = false
        update(view)
        return view
    }

    func updateUIView(_ view: PictureView, context: Context) { update(view) }

    private func update(_ view: PictureView) {
        // In the background with the sound only, the picture lets go of the player.
        view.picture.player = playback.backgrounded || playback.soundOnly ? nil : player
        playback.shows(view.picture)
        view.picture.videoGravity = fill ? .resizeAspectFill : .resizeAspect
        if main { playback.attach(view.picture) }
    }

    final class PictureView: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var picture: AVPlayerLayer { layer as! AVPlayerLayer }
    }
}

extension PlaybackModel: AVPictureInPictureControllerDelegate {
    nonisolated func pictureInPictureControllerWillStartPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in self.inPictureInPicture = true }
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in
            self.inPictureInPicture = false
            self.windowClosedAway()
        }
    }

    nonisolated func pictureInPictureController(_ pictureInPictureController: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) {
        let error = error as NSError
        Diagnostics.shared.problem(area: "playback", text: "picture-in-picture couldn't start: \(error.domain) \(error.code) \(error.localizedDescription)")
    }

    /// Back from the system's floating window, the player opens full, as the window showed it.
    nonisolated func pictureInPictureController(_ pictureInPictureController: AVPictureInPictureController, restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void) {
        Task { @MainActor in
            self.onRestore?()
            completionHandler(true)
        }
    }
}

/// Ticks as the video playing moves on, about four times a second. Only what shows where the video is,
/// such as seek bars, captions and the small player's line, observes it; everything else observes the
/// player, which changes only when something more than the time does, so screens and their lists
/// aren't drawn again four times a second while a video plays.
@MainActor
final class PlaybackClock: ObservableObject {
    static let shared = PlaybackClock()
    /// A clock that never ticks, for what shows none of the time but is sometimes handed one.
    static let still = PlaybackClock()

    func moved() { objectWillChange.send() }
}
