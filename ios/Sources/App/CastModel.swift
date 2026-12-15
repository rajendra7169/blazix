import AVFoundation
import BlazixCore
import Combine
import Network
import Security
import SwiftUI
import UIKit

/// Playing to TVs and speakers: the engine's one casting for the whole app, the TVs and speakers
/// it can reach, and the connection to one of them, for the cast button, its list and the player.
@MainActor
final class CastModel: ObservableObject {
    static let shared = CastModel()

    let casting: Casting
    /// Where videos can play: TVs first, then speakers, then linked TVs that are off.
    @Published private(set) var targets: [CastTarget] = []
    /// The connection to where videos play now, or nil while they play on the phone.
    @Published private(set) var connection: CastConnection?
    /// Whether the list of TVs and speakers is open.
    @Published var chooserOpen = false
    /// Told of every change of the connection, with the one before and the one now.
    var onConnection: ((CastConnection?, CastConnection?) -> Void)?

    private let finder: CastFinder
    private var watching: KotlinAutoCloseable?

    private init() {
        casting = Services.engine.casting(remoteName: UIDevice.current.name, sockets: CastSocketOpener())
        finder = CastFinder(casting: casting)
        // In order, on the main thread, so a connection's steps are taken one after another.
        watching = casting.watch { [weak self] list, now in
            DispatchQueue.main.async {
                MainActor.assumeIsolated { self?.take(list, now) }
            }
        }
    }

    deinit { watching?.close() }

    private func take(_ list: [CastTarget], _ now: CastConnection?) {
        let before = connection
        targets = list
        connection = now
        onConnection?(before, now)
    }

    /// The connection while one is up or on its way, or nil while videos play on the phone.
    var live: CastConnection? {
        guard let now = connection, now.link != CastLink.gone else { return nil }
        return now
    }

    /// Opens the list of TVs and speakers, and from then on looks for them while the app is in front.
    func choose() {
        UserDefaults.standard.set(true, forKey: Self.lookedKey)
        finder.start()
        chooserOpen = true
    }

    /// Looks on the network again after nothing was found, starting afresh if the last look failed.
    func lookAgain() {
        finder.start()
    }

    /// The app came to the front or went away. TVs and speakers are looked for only while it is in
    /// front, and only once the person has opened the list, so the phone asks to look on the
    /// network when it is wanted, not at the first launch.
    func appActive(_ active: Bool) {
        if active {
            if UserDefaults.standard.bool(forKey: Self.lookedKey) { finder.start() }
        } else {
            finder.stop()
        }
    }

    private static let lookedKey = "castLooked"
}

/// Cast devices on the Wi-Fi, as they announce themselves over Bonjour: Chromecasts, TVs with one
/// built in, and speakers. TVs that only answer the DIAL way aren't found on the iPhone, which keeps
/// that kind of search to apps Apple allows; those TVs link by their code instead.
final class CastFinder {
    private let casting: Casting
    private var browser: NWBrowser?

    init(casting: Casting) {
        self.casting = casting
    }

    func start() {
        guard browser == nil else { return }
        let browser = NWBrowser(for: .bonjourWithTXTRecord(type: Self.service, domain: nil), using: NWParameters())
        browser.browseResultsChangedHandler = { [weak self] _, changes in
            guard let self else { return }
            for change in changes {
                switch change {
                case .added(let result): found(result)
                case .changed(old: _, new: let result, flags: _): found(result)
                case .removed(let result): lost(result)
                default: break
                }
            }
        }
        browser.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed(let error):
                Diagnostics.shared.warn(area: "cast", text: "looking for TVs and speakers failed: \(error)")
                // A browser that failed, as when the network changed, starts again the next time.
                DispatchQueue.main.async { self?.browser = nil }
            case .waiting(let error):
                // As when the iPhone wasn't allowed to look on the local network.
                Diagnostics.shared.warn(area: "cast", text: "looking for TVs and speakers is waiting: \(error)")
            default:
                break
            }
        }
        browser.start(queue: .main)
        self.browser = browser
    }

    func stop() {
        browser?.cancel()
        browser = nil
    }

    private func found(_ result: NWBrowser.Result) {
        guard case let .service(name, _, _, _) = result.endpoint else { return }
        var text: [String: String] = [:]
        if case let .bonjour(record) = result.metadata { text = record.dictionary }
        func value(_ key: String) -> String? { text[key].flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } }
        let capabilities = value("ca").flatMap { Int($0) } ?? Self.videoOut
        let model = value("md")
        // Speakers and speaker groups have no screen.
        let speaker = capabilities & Self.videoOut == 0 || model == "Google Cast Group"
        // Reached by its Bonjour name, which the system resolves when connecting: port 0 says so.
        casting.foundCastDevice(id: name, name: value("fn") ?? name, model: model, speaker: speaker, address: name, port: 0)
    }

    private func lost(_ result: NWBrowser.Result) {
        guard case let .service(name, _, _, _) = result.endpoint else { return }
        casting.lostCastDevice(id: name)
    }

    static let service = "_googlecast._tcp"
    private static let videoOut = 1
}

/// Opens the encrypted connections the engine talks to cast devices over. Cast devices carry
/// certificates of their own making, so this connection, and only this one, takes any certificate.
final class CastSocketOpener: NSObject, CastSockets {
    func open(address: String, port: Int32, listener: CastSocketListener) -> CastSocket? {
        let endpoint: NWEndpoint
        if port == 0 {
            endpoint = .service(name: address, type: CastFinder.service, domain: "local.", interface: nil)
        } else {
            guard let number = NWEndpoint.Port(rawValue: UInt16(clamping: port)) else { return nil }
            endpoint = .hostPort(host: NWEndpoint.Host(address), port: number)
        }
        let tls = NWProtocolTLS.Options()
        sec_protocol_options_set_verify_block(tls.securityProtocolOptions, { _, _, complete in complete(true) }, CastConnectionSocket.queue)
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        let socket = CastConnectionSocket(NWConnection(to: endpoint, using: NWParameters(tls: tls, tcp: tcp)), listener: listener)
        // The engine asks from a background thread, so waiting here for the connection holds up nothing on screen.
        return socket.open() ? socket : nil
    }
}

/// One connection to a cast device, handing what it hears to the engine.
final class CastConnectionSocket: NSObject, CastSocket {
    static let queue = DispatchQueue(label: "cast-socket")

    private let connection: NWConnection
    private let listener: CastSocketListener
    /// Set once the connection has ended, so the engine hears of it only once; touched on `queue` only.
    private var ended = false

    init(_ connection: NWConnection, listener: CastSocketListener) {
        self.connection = connection
        self.listener = listener
    }

    /// Connects, waiting up to a few seconds; false when it couldn't.
    func open() -> Bool {
        let settled = DispatchSemaphore(value: 0)
        var made = false
        var waiting = true
        connection.stateUpdateHandler = { [weak self] state in
            switch state {
            case .ready:
                if waiting {
                    waiting = false
                    made = true
                    settled.signal()
                }
            case .failed, .cancelled:
                if waiting {
                    waiting = false
                    settled.signal()
                } else {
                    self?.end()
                }
            default:
                break
            }
        }
        connection.start(queue: Self.queue)
        if settled.wait(timeout: .now() + Self.openSeconds) == .timedOut {
            Self.queue.sync { waiting = false }
        }
        if !made {
            Self.queue.sync { ended = true }
            connection.cancel()
            Diagnostics.shared.warn(area: "cast", text: "a cast device didn't answer within \(Int(Self.openSeconds)) s")
            return false
        }
        receive()
        return true
    }

    func send(bytes: KotlinByteArray) {
        let count = Int(bytes.size)
        var data = Data(count: count)
        for index in 0..<count {
            data[index] = UInt8(bitPattern: bytes.get(index: Int32(index)))
        }
        connection.send(content: data, completion: .contentProcessed { [weak self] error in
            if error != nil { self?.end() }
        })
    }

    func close() {
        Self.queue.async { self.ended = true }
        connection.cancel()
    }

    private func receive() {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 64 * 1024) { [weak self] data, _, complete, error in
            guard let self else { return }
            if let data, !data.isEmpty {
                let bytes = KotlinByteArray(size: Int32(data.count))
                for (index, byte) in data.enumerated() {
                    bytes.set(index: Int32(index), value: Int8(bitPattern: byte))
                }
                if !ended { listener.received(bytes: bytes) }
            }
            if complete || error != nil {
                end()
            } else {
                receive()
            }
        }
    }

    /// The connection ended by itself: the engine hears of it once. Runs on `queue`.
    private func end() {
        guard !ended else { return }
        ended = true
        connection.cancel()
        listener.closed()
    }

    private static let openSeconds: Double = 8
}

/// The player the video's page uses: the phone's own, or, while a TV or speaker is connected, that
/// device. Play, pause, seeking and loudness then go there, and the state comes from what it says,
/// so every control in the app works the same either way. Connecting moves what plays on the phone
/// over, from where it was; letting go brings it back to the phone, from where the TV was, paused.
/// Previews in feeds and Shorts keep using the phone's player.
@MainActor
final class PagePlayer: ObservableObject {
    /// The phone's own player.
    let local: PlaybackModel
    let cast = CastModel.shared

    private var about: [String: (title: String, channel: String?)] = [:]
    private var queue: [String] = []
    /// The last video the phone asked the TV to play, and when, so an older video the TV still reports isn't taken for it.
    private var asked: (id: String, at: Date)?
    private var watching: [AnyCancellable] = []
    /// The TV only says where it is when something changes, so the position counts on here between.
    private var ticking: Timer?

    init(local: PlaybackModel) {
        self.local = local
        watching.append(local.objectWillChange.sink { [weak self] _ in self?.objectWillChange.send() })
        watching.append(cast.objectWillChange.sink { [weak self] _ in self?.objectWillChange.send() })
        cast.onConnection = { [weak self] before, now in self?.changed(before, now) }
    }

    /// The connection while one is up or on its way, or nil while videos play on the phone.
    var onTv: CastConnection? { cast.live }

    /// The name of the TV or speaker videos play on now, or nil on the phone.
    var castTo: String? { onTv?.target.name }

    private func changed(_ before: CastConnection?, _ now: CastConnection?) {
        let wasUp = before.map { $0.link != CastLink.gone && $0.link != CastLink.connecting } ?? false
        let isUp = now.map { $0.link != CastLink.gone && $0.link != CastLink.connecting } ?? false
        tick(now.map { $0.link != CastLink.gone } ?? false)
        if !wasUp && isUp {
            // Just connected: what played on the phone goes on from where it was.
            cast.casting.setAutoplay(on: local.preferences?.current.autoplay ?? true)
            guard let id = local.id else { return }
            let at = local.position
            local.pause()
            send(id, start: Int64(at))
            local.stop()
        }
        if wasUp && !isUp, let there = before?.state {
            // Let go, or lost: the phone takes over from where the TV was, paused.
            guard let id = there.videoId else { return }
            local.load(id, start: Double(there.positionAt(nowMs: Self.nowMs())) / 1000, paused: true)
            if now?.link == CastLink.gone { cast.casting.disconnect(stopPlaying: false) }
        }
    }

    private func tick(_ on: Bool) {
        if !on {
            ticking?.invalidate()
            ticking = nil
            return
        }
        guard ticking == nil else { return }
        // Only the time moves on here, so only what shows the time is told.
        ticking = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { _ in
            MainActor.assumeIsolated { PlaybackClock.shared.moved() }
        }
    }

    /// The video the TV plays, or the one just asked for while the TV catches up.
    private func shown(_ tv: CastConnection) -> String? {
        if let asked, tv.state.videoId != asked.id, Date().timeIntervalSince(asked.at) < Self.askSettle { return asked.id }
        return tv.state.videoId
    }

    private func send(_ id: String, start: Int64) {
        asked = (id, Date())
        let words = about[id]
        cast.casting.play(
            video: CastVideo(id: id, title: words?.title ?? "", channel: words?.channel, artwork: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"),
            startSeconds: start,
            queue: queue
        )
    }

    // MARK: What plays

    var id: String? {
        guard let tv = onTv else { return local.id }
        return shown(tv)
    }

    var title: String? {
        guard let tv = onTv else { return local.title }
        return shown(tv).flatMap { about[$0]?.title }
    }

    var channelName: String? {
        guard let tv = onTv else { return local.channelName }
        return shown(tv).flatMap { about[$0]?.channel }
    }

    var playing: Bool { onTv.map { $0.state.playing } ?? local.playing }
    var loading: Bool { onTv.map { $0.link != CastLink.connected || $0.state.loading } ?? local.loading }
    var position: Double { onTv.map { Double($0.state.positionAt(nowMs: Self.nowMs())) / 1000 } ?? local.position }
    var duration: Double { onTv.map { Double($0.state.durationMs) / 1000 } ?? local.duration }
    var buffered: Double { onTv.map { Double($0.state.bufferedMs) / 1000 } ?? local.buffered }
    var problem: String? {
        guard let tv = onTv else { return local.problem }
        return tv.problem
    }
    var ended: Bool { onTv.map { $0.state.ended } ?? local.ended }
    var speed: Float { onTv.map { $0.state.speed } ?? local.speed }
    var muted: Bool { onTv.map { $0.state.muted } ?? local.muted }
    var live: Bool { onTv == nil && local.live }
    /// For a broadcast that can be rewound, how far back it reaches, in seconds; 0 when it can't be.
    var liveWindow: Double { onTv == nil ? local.liveWindow : 0 }
    /// How far behind the live edge a rewound broadcast plays, in seconds.
    var behindLive: Double { onTv == nil ? local.behindLive : 0 }
    /// Where it plays, for the seek bar: in a rewindable broadcast, counted from the start of its window.
    var barPosition: Double { live && liveWindow > 0 ? local.position - local.liveStart : position }
    /// How far it has loaded, for the seek bar, counted the same way.
    var barBuffered: Double { live && liveWindow > 0 ? local.buffered - local.liveStart : buffered }

    // The phone's own, whatever plays where.
    var player: AVPlayer { local.player }
    var meteredNetwork: Bool { local.meteredNetwork }
    var qualities: [Int] { local.qualities }
    var downloadedHeight: Int? { local.downloadedHeight }
    func lookOnline() { local.lookOnline() }
    var quality: Int? { local.quality }
    var qualityPicked: Bool { local.qualityPicked }
    var qualityNotes: [Int: String] { local.qualityNotes }
    var qualityLabels: [Int: String] { local.qualityLabels }
    var audioTracks: [AudioTrackInfo] { local.audioTracks }
    var audioTrack: String? { local.audioTrack }

    // MARK: Controls

    /// Plays `id` from `start` seconds, here or where connected. The video a TV already plays, as
    /// when the phone follows the TV to it, carries on as it is.
    func load(_ id: String, start: Double = 0, loop: Bool = false) {
        guard let tv = onTv else { return local.load(id, start: start, loop: loop) }
        if tv.state.videoId == id { return }
        send(id, start: Int64(start))
        objectWillChange.send()
    }

    /// What a video is called and whose it is, for a TV to show.
    func about(_ id: String, title: String, channel: String?) {
        if !title.isEmpty { about[id] = (title, channel) }
    }

    /// The videos lined up after this one. A TV keeps its own queue, so it plays on with the phone
    /// locked or away; a video added to the end while a TV plays goes to the TV's queue too.
    func setQueue(_ ids: [String]) {
        let before = queue
        queue = ids
        if onTv != nil, !before.isEmpty, Array(ids.prefix(before.count)) == before {
            for added in ids where !before.contains(added) { cast.casting.addToQueue(videoId: added) }
        }
    }

    func toggle() {
        guard onTv != nil else { return local.toggle() }
        if playing { pause() } else { play() }
    }

    func play() {
        if onTv != nil { cast.casting.resume() } else { local.play() }
    }

    func pause() {
        if onTv != nil { cast.casting.pause() } else { local.pause() }
    }

    func seek(to seconds: Double) {
        guard onTv != nil else { return local.seek(to: seconds) }
        cast.casting.seekTo(positionMs: Int64(seconds * 1000))
        objectWillChange.send()
    }

    /// Plays from `seconds` along the seek bar: into a video, or into a rewindable broadcast's window,
    /// a place at or past its live edge going back to the edge itself.
    func seekWithin(_ seconds: Double) {
        guard live else { return seek(to: duration > 0 ? min(max(seconds, 0), duration) : max(seconds, 0)) }
        guard liveWindow > 0 else { return }
        if seconds >= barPosition + behindLive - Self.liveEdgeSnap {
            goLive()
        } else {
            local.seek(to: local.liveStart + max(seconds, 0))
        }
    }

    /// Jumps a rewound broadcast back to its live edge.
    func goLive() {
        if onTv == nil { local.goLive() }
    }

    /// A place this close to a broadcast's live edge, in seconds, is taken as the edge.
    private static let liveEdgeSnap: Double = 3

    func setSpeed(_ value: Float) {
        if onTv != nil { cast.casting.setSpeed(speed: value) } else { local.setSpeed(value) }
    }

    /// Frame by frame, on the phone only.
    func step(_ frames: Int) {
        if onTv == nil { local.step(frames) }
    }

    func setMuted(_ value: Bool) {
        if onTv != nil { cast.casting.setMuted(muted: value) } else { local.setMuted(value) }
    }

    /// Only the sound on the phone, as on-the-go mode asks; a TV shows what it shows.
    func setSoundOnly(_ on: Bool) { local.setSoundOnly(on) }

    func retry() {
        guard let tv = onTv else { return local.retry() }
        if let id = tv.state.videoId { send(id, start: tv.state.positionMs / 1000) }
    }

    /// Stops the video, here or where connected, staying connected.
    func stop() {
        if onTv != nil { cast.casting.stopVideo() } else { local.stop() }
    }

    func stats() -> [(name: String, value: String)] { onTv == nil ? local.stats() : [] }
    func setFade(_ level: Float) { local.setFade(level) }
    func setLooping(_ value: Bool) { local.setLooping(value) }
    func setQuality(_ height: Int?) { local.setQuality(height) }
    func setAudioTrack(_ id: String?) { local.setAudioTrack(id) }
    func setSkips(next: (() -> Void)?, previous: (() -> Void)?) { local.setSkips(next: next, previous: previous) }
    func prefetch(_ id: String) { local.prefetch(id) }
    func preload(_ id: String) { local.preload(id) }
    func leftApp(_ left: Bool) { local.leftApp(left) }

    private static func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    /// How long a video asked of a TV is taken as playing there, while the TV still says the one before.
    private static let askSettle: TimeInterval = 8
}
