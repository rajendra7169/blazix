import BackgroundTasks
import BlazixCore
import Network
import SwiftUI

/// Offline picks on the iPhone: when the app opens, when the switch turns on, and in the turns the
/// iPhone gives the app in the background, the picks watched or grown old are let go and new ones
/// picked for the person are downloaded in their place, so something is always ready to watch with
/// no connection. Picks wait for Wi-Fi when the person wants that. The downloads themselves run
/// while the app runs: in the front, or in the background turns the iPhone allows.
@MainActor
enum OfflinePicksWork {
    /// The system's name for the background turn, also listed in the app's Info.plist.
    nonisolated static let task = "com.blazify.video.offline-picks"

    /// One refresh at a time: turning picks on starts one, and the app opening may start another.
    private static var refreshing = false

    /// As the app opens: the gate learns the setting, and with picks on, the next background turn
    /// is asked for and, a moment after the app has settled, the picks are refreshed.
    static func start() {
        let prefs = PreferencesStore().current
        PickGate.shared.set(wifiOnly: prefs.offlinePicksWifiOnly)
        _ = NetworkState.shared
        guard prefs.anyOfflinePicks else { return }
        schedule()
        Task {
            // The first video of the session goes first.
            try? await Task.sleep(for: .seconds(5))
            await refresh()
        }
    }

    /// Starts Offline picks keeping themselves fresh, starting with a refresh now, or stops them.
    static func turn(on: Bool) {
        guard on else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: task)
            return
        }
        PickGate.shared.set(wifiOnly: PreferencesStore().current.offlinePicksWifiOnly)
        schedule()
        Task { await refresh() }
    }

    /// Lets go of picks that are done with and picks new ones to fill their place; gives back how many were added.
    @discardableResult
    static func refresh() async -> Int {
        guard !refreshing else { return 0 }
        refreshing = true
        defer { refreshing = false }
        let prefs = PreferencesStore().current
        guard prefs.anyOfflinePicks else { return 0 }
        PickGate.shared.set(wifiOnly: prefs.offlinePicksWifiOnly)
        let downloads = Services.downloads
        let library = LibraryStore().current
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        for pick in OfflinePicks.shared.stale(picks: downloads.picks, library: library, now: now, maxAgeMs: maxAgeMs) {
            downloads.remove(id: pick.id)
        }
        // Picks still on their way come at the quality set now, as ones picked before it was changed.
        downloads.retargetPicks(maxHeight: prefs.offlinePicksHeight)
        // A pick that couldn't download, such as a video the service only hands out in pieces, is let
        // go and never picked again, and another takes its place.
        let failed = downloads.picks.filter { $0.state == DownloadState.failed }
        var skipped = UserDefaults.standard.stringArray(forKey: skippedKey) ?? []
        if !failed.isEmpty {
            for item in failed where !skipped.contains(item.id) { skipped.append(item.id) }
            skipped = Array(skipped.suffix(skippedKept))
            UserDefaults.standard.set(skipped, forKey: skippedKey)
            for item in failed { downloads.remove(id: item.id) }
        }
        // More picks than wanted, as after the count is lowered: the ones not downloaded yet go first, then the oldest.
        func trim(_ picks: [DownloadItem], to count: Int) {
            let extra = picks.count - count
            guard extra > 0 else { return }
            let order = picks.sorted { ($0.isDone ? 1 : 0, $0.at) < ($1.isDone ? 1 : 0, $1.at) }
            for item in order.prefix(extra) { downloads.remove(id: item.id) }
        }
        // Picks the person deleted are never picked again.
        func kept() -> Set<String> { Set(downloads.current.map(\.id)).union(skipped).union(downloads.droppedPicks) }
        var added = 0
        if prefs.offlinePicks {
            let count = Int(prefs.offlinePicksCount)
            trim(downloads.videoPicks, to: count)
            let room = count - downloads.videoPicks.count
            if room > 0 {
                let candidates = (try? await Services.engine.offlineCandidates(library: library)) ?? []
                let chosen = OfflinePicks.shared.choose(candidates: candidates, library: library, rules: prefs.feedRules(), kept: kept(), room: Int32(room))
                for video in chosen { downloads.addPick(video: video, maxHeight: prefs.offlinePicksHeight) }
                added += chosen.count
            }
        }
        // Shorts the same way, counted apart, at the same quality.
        if prefs.offlineShortPicks {
            let count = Int(prefs.offlineShortPicksCount)
            trim(downloads.shortPicks, to: count)
            let room = count - downloads.shortPicks.count
            if room > 0 {
                let candidates = (try? await Services.engine.offlineShortCandidates(library: library)) ?? []
                let chosen = OfflinePicks.shared.chooseShorts(candidates: candidates, library: library, rules: prefs.feedRules(), kept: kept(), room: Int32(room))
                for video in chosen { downloads.addPick(video: video, maxHeight: prefs.offlinePicksHeight) }
                added += chosen.count
            }
        }
        return added
    }

    // MARK: Turns in the background

    /// Registers the background turn for refreshing picks; done as the app starts, as the iPhone asks.
    nonisolated static func register() {
        _ = BGTaskScheduler.shared.register(forTaskWithIdentifier: task, using: nil) { granted in
            guard let processing = granted as? BGProcessingTask else {
                granted.setTaskCompleted(success: false)
                return
            }
            Task { @MainActor in await OfflinePicksWork.run(processing) }
        }
    }

    /// Asks the iPhone for the next turn, six hours from now at the soonest, with a connection. The
    /// iPhone picks the moment, often while the phone is idle, and may wait much longer.
    static func schedule() {
        let request = BGProcessingTaskRequest(identifier: task)
        request.requiresNetworkConnectivity = true
        request.requiresExternalPower = false
        request.earliestBeginDate = Date(timeIntervalSinceNow: 6 * 60 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }

    /// The iPhone's turn: the picks are refreshed and downloaded for as long as it allows, up to a few
    /// minutes, and the next turn is asked for.
    private static func run(_ granted: BGProcessingTask) async {
        schedule()
        let work = Task { @MainActor in
            await refresh()
            // The downloads run in the app; the turn keeps it going while they do.
            let until = Date().addingTimeInterval(stayFor)
            while Date() < until, pending(), !Task.isCancelled {
                try? await Task.sleep(for: .seconds(5))
            }
        }
        let done = Once()
        granted.expirationHandler = {
            Diagnostics.shared.warn(area: "app", text: "background time ran out while downloading offline picks")
            work.cancel()
            if done.claim() { granted.setTaskCompleted(success: false) }
        }
        await work.value
        if done.claim() { granted.setTaskCompleted(success: true) }
    }

    /// Whether picks are still waiting to download and may now.
    private static func pending() -> Bool {
        PickGate.shared.mayFetch(picked: true) && Services.downloads.current.contains { item in
            item.picked && (item.state == DownloadState.queued || item.state == DownloadState.downloading)
        }
    }

    private static let skippedKey = "offlinePicks.skipped"
    private static let skippedKept = 200
    /// A pick nobody started is let go after a week, as the engine counts it.
    private static let maxAgeMs: Int64 = 7 * 24 * 60 * 60 * 1000
    /// How long a background turn stays for the downloads at most.
    private static let stayFor: TimeInterval = 9 * 60
}

/// Whether a picked download may fetch now, asked by the downloader from its own thread: picks wait
/// for Wi-Fi when the person wants that. Until the phone says which network it is on, they wait.
final class PickGate: @unchecked Sendable {
    static let shared = PickGate()
    private let lock = NSLock()
    private var wifiOnly = true
    private var expensive = true

    func set(wifiOnly: Bool) {
        lock.lock()
        self.wifiOnly = wifiOnly
        lock.unlock()
    }

    func set(expensive: Bool) {
        lock.lock()
        self.expensive = expensive
        lock.unlock()
    }

    func mayFetch(picked: Bool) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return !picked || !wifiOnly || !expensive
    }

    /// Whether a download waits for a network that costs nothing: a pick, while picks are kept to Wi-Fi.
    func waitsForWifi(picked: Bool) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return picked && wifiOnly
    }
}

/// Whether the phone can reach the internet now, and whether over a network that may cost money,
/// followed as networks come and go. A picked download waiting for Wi-Fi is nudged when that changes.
@MainActor
final class NetworkState: ObservableObject {
    static let shared = NetworkState()
    @Published private(set) var online = true
    @Published private(set) var expensive = false
    private let monitor = NWPathMonitor()
    /// Whether the first answer has come, so only later changes are noted.
    private var heard = false

    private init() {
        monitor.pathUpdateHandler = { path in
            let online = path.status == .satisfied
            let expensive = path.isExpensive
            PickGate.shared.set(expensive: expensive)
            Task { @MainActor in
                let state = NetworkState.shared
                // The connection coming and going goes in the problem report, so a failure can be read against it.
                if state.heard && online != state.online {
                    Diagnostics.shared.info(area: "network", text: online ? "connection back (\(expensive ? "mobile data or metered" : "Wi-Fi or unmetered"))" : "connection lost")
                }
                state.heard = true
                // Set only when they change: each set draws Home and the app's frame again, and the phone can say
                // the same thing over and over.
                if state.online != online { state.online = online }
                if state.expensive != expensive { state.expensive = expensive }
                // A pick that waited for Wi-Fi carries on once the phone is on it.
                Services.downloads.nudge()
            }
        }
        monitor.start(queue: DispatchQueue(label: "network-state"))
    }
}

/// True for the first caller only, from any thread.
private final class Once: @unchecked Sendable {
    private let lock = NSLock()
    private var claimed = false

    func claim() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if claimed { return false }
        claimed = true
        return true
    }
}
