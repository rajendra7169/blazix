import AVFoundation
import BlazixCore
import Foundation
import UIKit

/// Downloads a picture taller than the files go, 1440p, 4K and above, through the iPhone's own downloader
/// for streams of one address: the variant of that height is kept whole as one package, which plays with no
/// connection. In a background session, so it goes on when the app is left. The shared downloader keeps it
/// in the list as its own; pausing, resuming and removing it there are followed here. A stream's address
/// lasts a few hours, so a download carried on later finds the video again first.
final class HLSDownloads: NSObject, AVAssetDownloadDelegate, @unchecked Sendable {
    static let shared = HLSDownloads()
    static let identifier = "com.blazify.video.stream-downloads"

    /// What each download asked for, kept between launches so it can be started again: by video id.
    private struct Plan: Codable {
        let height: Int
        let width: Int
        let tall: Int
        let bandwidth: Int
    }

    /// All the state below is touched on this queue only, which the session's own events run on too.
    private let queue = DispatchQueue(label: "com.blazify.video.stream-downloads")

    private lazy var session: AVAssetDownloadURLSession = {
        let settings = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        settings.sessionSendsLaunchEvents = true
        settings.isDiscretionary = false
        let events = OperationQueue()
        events.maxConcurrentOperationCount = 1
        events.underlyingQueue = queue
        return AVAssetDownloadURLSession(configuration: settings, assetDownloadDelegate: self, delegateQueue: events)
    }()

    private var tasks: [String: AVAssetDownloadTask] = [:]
    /// Where each finished package was put, until its task says it is done.
    private var finished: [String: String] = [:]
    private var toldAt: [String: Date] = [:]
    private var wokenFor: (() -> Void)?
    private var watching: KotlinAutoCloseable?
    /// The state each download had, to follow changes to it.
    private var known: [String: DownloadState] = [:]
    /// Downloads being started just now, which the list mustn't start a second time.
    private var starting = Set<String>()

    // MARK: Starting

    /// Picks up the downloads under way, at launch: the session hears its news, and the list is followed.
    func start() {
        // The tasks still running are known first, so the list doesn't start them a second time.
        queue.async { [self] in
            session.getAllTasks { tasks in
                self.queue.async {
                    for task in tasks {
                        guard let download = task as? AVAssetDownloadTask, let id = download.taskDescription else { continue }
                        self.tasks[id] = download
                    }
                    DispatchQueue.main.async { self.watch() }
                }
            }
        }
    }

    private func watch() {
        guard watching == nil else { return }
        watching = Services.downloads.watch { [weak self] items in
            self?.queue.async { self?.follow(items) }
        }
    }

    /// Downloads `variant` of the stream at `manifest` for `video`, about `seconds` long.
    func download(_ video: ItemVideo, variant: HLSVariant, manifest: URL, userAgent: String, seconds: Double) {
        let id = "\(video.id)"
        let bytes = Int64(Double(variant.bandwidth) * max(seconds, 1) / 8)
        queue.sync { _ = starting.insert(id) }
        Services.downloads.addOwn(video: video, height: Int32(variant.shortSide), bytesTotal: bytes)
        save(Plan(height: variant.shortSide, width: variant.width, tall: variant.height, bandwidth: variant.bandwidth), for: id)
        Diagnostics.shared.info(area: "downloads", text: "\(id): \(variant.shortSide)p \(variant.pictureCodec) as a stream package, about \(bytes >> 20) MB")
        queue.async { [self] in begin(id, manifest: manifest, userAgent: userAgent, title: video.title) }
    }

    private func begin(_ id: String, manifest: URL, userAgent: String, title: String) {
        starting.remove(id)
        guard let plan = plans()[id] else { return }
        let asset = AVURLAsset(url: manifest, options: [AVURLAssetHTTPUserAgentKey: userAgent])
        let options: [String: Any] = [
            AVAssetDownloadTaskMinimumRequiredPresentationSizeKey: NSValue(cgSize: CGSize(width: plan.width, height: plan.tall)),
            AVAssetDownloadTaskMinimumRequiredMediaBitrateKey: plan.bandwidth,
        ]
        guard let task = session.makeAssetDownloadTask(asset: asset, assetTitle: title, assetArtworkData: nil, options: options) else {
            Diagnostics.shared.problem(area: "downloads", text: "\(id): the stream package couldn't be started")
            return DispatchQueue.main.async { Services.downloads.ownFailed(id: id, why: "the stream package couldn't be started") }
        }
        task.taskDescription = id
        tasks[id] = task
        task.resume()
        DispatchQueue.main.async { Services.downloads.ownStarted(id: id) }
        Diagnostics.shared.info(area: "downloads", text: "\(id): fetching the \(plan.height)p stream package")
    }

    /// Carries on a download whose task is gone, as after its address ran out or the app was closed: the
    /// video is found again for a fresh address, and its package started anew.
    private func again(_ id: String) {
        Task {
            let found = (try? await Services.engine.resolveStreaming(link: id, wish: Services.downloadWish)) ?? nil
            guard let playable = found as? ResolutionPlayable, let address = playable.info.hlsManifestUrl, let manifest = URL(string: address) else {
                Diagnostics.shared.problem(area: "downloads", text: "\(id): no fresh stream address to carry on with")
                await MainActor.run { Services.downloads.ownFailed(id: id, why: "no fresh stream address to carry on with") }
                return
            }
            Diagnostics.shared.info(area: "downloads", text: "\(id): carrying on from a fresh stream address")
            queue.async { self.begin(id, manifest: manifest, userAgent: playable.userAgent, title: playable.info.title) }
        }
    }

    // MARK: Following the list

    /// Pauses, carries on or lets go of the downloads that are its own, as the list says.
    private func follow(_ items: [DownloadItem]) {
        let own = items.filter(\.own)
        for item in own {
            let before = known[item.id]
            guard before != item.state else { continue }
            switch item.state {
            case DownloadState.paused:
                tasks[item.id]?.suspend()
                Diagnostics.shared.info(area: "downloads", text: "\(item.id): stream package paused")
            case DownloadState.queued:
                guard !starting.contains(item.id) else { break }
                if let task = tasks[item.id], task.state == .suspended || task.state == .running {
                    // Paused before, or still running in the background since the app was closed.
                    task.resume()
                    DispatchQueue.main.async { Services.downloads.ownStarted(id: item.id) }
                } else if tasks[item.id] == nil || tasks[item.id]?.state == .completed {
                    tasks[item.id] = nil
                    again(item.id)
                }
            case DownloadState.downloading:
                // Carried over from before the app was closed, with its task gone: started again.
                if before == nil, tasks[item.id] == nil, finished[item.id] == nil, !starting.contains(item.id) { again(item.id) }
            default:
                break
            }
        }
        // Removed from the list: its task stops and its package goes.
        let here = Set(own.map(\.id))
        for id in known.keys where !here.contains(id) && !items.contains(where: { $0.id == id }) {
            tasks[id]?.cancel()
            tasks[id] = nil
            try? FileManager.default.removeItem(at: Self.package(for: id))
            forget(id)
            Diagnostics.shared.info(area: "downloads", text: "\(id): stream package removed")
        }
        known = Dictionary(own.map { ($0.id, $0.state) }, uniquingKeysWith: { first, _ in first })
    }

    // MARK: The session's news

    func urlSession(_ session: URLSession, assetDownloadTask: AVAssetDownloadTask, didLoad timeRange: CMTimeRange, totalTimeRangesLoaded loadedTimeRanges: [NSValue], timeRangeExpectedToLoad: CMTimeRange) {
        guard let id = assetDownloadTask.taskDescription else { return }
        let whole = timeRangeExpectedToLoad.duration.seconds
        guard whole > 0, Date().timeIntervalSince(toldAt[id] ?? .distantPast) >= 0.5 else { return }
        toldAt[id] = Date()
        let loaded = loadedTimeRanges.reduce(0.0) { $0 + $1.timeRangeValue.duration.seconds }
        let total = Services.downloads.state(id: id)?.bytesTotal ?? 0
        let bytes = Int64(Double(total) * min(loaded / whole, 1))
        DispatchQueue.main.async { Services.downloads.ownMoved(id: id, bytes: bytes) }
    }

    func urlSession(_ session: URLSession, assetDownloadTask: AVAssetDownloadTask, didFinishDownloadingTo location: URL) {
        guard let id = assetDownloadTask.taskDescription else { return }
        // Where the system put it, relative to the app's home when it isn't a whole path.
        let source = FileManager.default.fileExists(atPath: location.path)
            ? location
            : URL(fileURLWithPath: NSHomeDirectory()).appendingPathComponent(location.relativePath)
        let target = Self.package(for: id)
        try? FileManager.default.removeItem(at: target)
        do {
            try FileManager.default.moveItem(at: source, to: target)
            finished[id] = target.path
        } catch {
            // Left where it is, it still plays.
            finished[id] = source.path
            Diagnostics.shared.warn(area: "downloads", text: "\(id): the stream package stays where the iPhone put it: \(error.localizedDescription)")
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let id = task.taskDescription else { return }
        if tasks[id] === task { tasks[id] = nil }
        if let error = error as NSError? {
            if error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled { return }
            let why = "\(error.domain) \(error.code): \(error.localizedDescription)"
            Diagnostics.shared.problem(area: "downloads", text: "\(id): the stream package stopped, \(why)")
            DispatchQueue.main.async { Services.downloads.ownFailed(id: id, why: why) }
            return
        }
        guard let file = finished.removeValue(forKey: id) else { return }
        let bytes = Self.bytes(in: URL(fileURLWithPath: file))
        Diagnostics.shared.info(area: "downloads", text: "\(id): stream package done, \(bytes >> 20) MB")
        forget(id)
        DispatchQueue.main.async { Services.downloads.ownDone(id: id, file: file, bytes: bytes) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        let handler = wokenFor
        wokenFor = nil
        DispatchQueue.main.async { handler?() }
    }

    /// The system woke the app for the session: the session is made again to hear its news.
    func woken(_ handler: @escaping () -> Void) {
        queue.async { [self] in
            wokenFor = handler
            _ = session
            Diagnostics.shared.info(area: "downloads", text: "woken by the iPhone for a stream package")
        }
    }

    // MARK: Kept between launches

    private static let plansKey = "streamDownloads.plans"

    private func plans() -> [String: Plan] {
        guard let data = UserDefaults.standard.data(forKey: Self.plansKey) else { return [:] }
        return (try? JSONDecoder().decode([String: Plan].self, from: data)) ?? [:]
    }

    private func save(_ plan: Plan, for id: String) {
        var all = plans()
        all[id] = plan
        if let data = try? JSONEncoder().encode(all) { UserDefaults.standard.set(data, forKey: Self.plansKey) }
    }

    private func forget(_ id: String) {
        var all = plans()
        all[id] = nil
        if let data = try? JSONEncoder().encode(all) { UserDefaults.standard.set(data, forKey: Self.plansKey) }
    }

    /// Where a video's package is kept, beside its other files, named as they are so it goes with them.
    static func package(for id: String) -> URL {
        Services.downloadsFolder.appendingPathComponent("\(id).hls.movpkg", isDirectory: true)
    }

    private static func bytes(in folder: URL) -> Int64 {
        guard let walk = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var total: Int64 = 0
        for case let file as URL in walk {
            total += Int64((try? file.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0)
        }
        return total
    }
}
