import BlazixCore
import Foundation
import UIKit
import UserNotifications

/// Fetches downloads' files in a background session, so they keep coming when the app is left, the screen
/// locks or the system closes the app: the iPhone fetches them itself and wakes the app as they arrive.
///
/// The shared downloader still finds each video, chooses its streams and keeps the list; it hands every
/// file here. A file comes in bounded pieces, each its own task, as the service sends those at full speed
/// where one long request is paced. Finished pieces wait beside the file, named after it and where they
/// start, and are joined onto it in order; a download paused, cut off or closed with the app picks up
/// from the pieces already here and the tasks still running. Everything is noted under "downloads".
final class BackgroundFetcher: NSObject, StreamFetcher, URLSessionDownloadDelegate, @unchecked Sendable {
    static let shared = BackgroundFetcher()
    static let identifier = "com.blazify.video.downloads"

    /// All the state below is touched on this queue only, which the session's own events run on too.
    private let queue = DispatchQueue(label: "com.blazify.video.downloads")

    private lazy var session: URLSession = {
        let settings = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        // The app is woken, or started, when pieces arrive while it isn't running.
        settings.sessionSendsLaunchEvents = true
        // Asked for by the person: fetched now, not when the iPhone finds it convenient.
        settings.isDiscretionary = false
        settings.httpMaximumConnectionsPerHost = Self.atOnce
        let events = OperationQueue()
        events.maxConcurrentOperationCount = 1
        events.underlyingQueue = queue
        return URLSession(configuration: settings, delegate: self, delegateQueue: events)
    }()

    /// What the app delegate was handed when the system woke the app for the session, called once its news is in.
    private var wokenFor: (() -> Void)?

    /// One file being fetched: its pieces still to join, in order, and how the downloader is told.
    private final class Job {
        let id: String
        let url: String
        let userAgent: String
        let file: String
        var pieces: [Piece]
        let moved: (KotlinLong) -> Void
        let done: (KotlinBoolean, String?) -> Void
        /// Bytes so far of the pieces under way, by where each starts.
        var received: [Int64: Int64] = [:]
        var tries: [Int64: Int] = [:]
        var linkExpired = false
        var toldAt = Date.distantPast

        init(id: String, url: String, userAgent: String, file: String, pieces: [Piece], moved: @escaping (KotlinLong) -> Void, done: @escaping (KotlinBoolean, String?) -> Void) {
            self.id = id
            self.url = url
            self.userAgent = userAgent
            self.file = file
            self.pieces = pieces
            self.moved = moved
            self.done = done
        }
    }

    /// One bounded part of a file: from `start` to `end`, both included; `end` is -1 to its end, when its size isn't known.
    private struct Piece: Codable, Equatable {
        let id: String
        let file: String
        let start: Int64
        let end: Int64
    }

    /// The files being fetched, by file.
    private var jobs: [String: Job] = [:]

    // MARK: Asked by the downloader

    func fetch(id: String, url: String, userAgent: String, file: String, from: Int64, size: Int64, moved: @escaping (KotlinLong) -> Void, done: @escaping (KotlinBoolean, String?) -> Void) {
        queue.async { [self] in
            var pieces: [Piece] = []
            if size > 0 {
                var start = from
                while start < size {
                    pieces.append(Piece(id: id, file: file, start: start, end: min(start + Self.pieceBytes, size) - 1))
                    start += Self.pieceBytes
                }
            } else {
                pieces = [Piece(id: id, file: file, start: from, end: -1)]
            }
            let job = Job(id: id, url: url, userAgent: userAgent, file: file, pieces: pieces, moved: moved, done: done)
            jobs[file] = job
            Diagnostics.shared.info(area: "downloads", text: "\(id): fetching \(pieces.count) piece\(pieces.count == 1 ? "" : "s") in the background, from \(from >> 20) MB")
            // Pieces fetched before, while the app was away or before a pause, are joined first.
            if joinReady(job) { return }
            session.getAllTasks { tasks in
                self.queue.async { self.startMissing(job, running: tasks) }
            }
        }
    }

    func stop(id: String) {
        queue.async { [self] in
            for (file, job) in jobs where job.id == id { jobs[file] = nil }
            session.getAllTasks { tasks in
                for task in tasks where Self.piece(of: task)?.id == id { task.cancel() }
            }
            // Deleted rather than paused: nothing of it stays, the pieces waiting beside its files too.
            guard Services.downloads.state(id: id) == nil else {
                return Diagnostics.shared.info(area: "downloads", text: "\(id): stopped; the pieces fetched so far stay for later")
            }
            let folder = Services.downloadsFolder
            let names = (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []
            for name in names where name.hasPrefix("\(id).") && name.contains(".piece-") {
                try? FileManager.default.removeItem(at: folder.appendingPathComponent(name))
            }
            Diagnostics.shared.info(area: "downloads", text: "\(id): stopped and deleted")
        }
    }

    /// The system woke the app for the session: the session is made again to hear its news, and `handler`
    /// is called once it has all come in.
    func woken(_ handler: @escaping () -> Void) {
        queue.async { [self] in
            wokenFor = handler
            _ = session
            Diagnostics.shared.info(area: "downloads", text: "woken by the iPhone for pieces that arrived")
        }
    }

    // MARK: Pieces

    /// Starts a task for each piece not here yet and not already on its way.
    private func startMissing(_ job: Job, running: [URLSessionTask]) {
        guard jobs[job.file] === job else { return }
        let underWay = Set(running.compactMap { task -> Int64? in
            guard let piece = Self.piece(of: task), piece.file == job.file, task.state == .running || task.state == .suspended else { return nil }
            return piece.start
        })
        guard let address = URL(string: job.url) else { return finish(job, whole: false, problem: nil) }
        for piece in job.pieces where !underWay.contains(piece.start) && !FileManager.default.fileExists(atPath: staged(piece)) {
            start(piece, address, job)
        }
        tell(job, force: true)
    }

    private func start(_ piece: Piece, _ address: URL, _ job: Job) {
        var request = URLRequest(url: address)
        request.setValue(job.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(piece.end >= 0 ? "bytes=\(piece.start)-\(piece.end)" : "bytes=\(piece.start)-", forHTTPHeaderField: "Range")
        // Offline picks kept to Wi-Fi wait for a network that costs nothing.
        let picked = Services.downloads.state(id: job.id)?.picked ?? false
        request.allowsExpensiveNetworkAccess = !PickGate.shared.waitsForWifi(picked: picked)
        let task = session.downloadTask(with: request)
        task.taskDescription = (try? JSONEncoder().encode(piece)).flatMap { String(data: $0, encoding: .utf8) }
        task.resume()
    }

    /// Where a piece waits once fetched: beside its file, so deleting the download deletes it too.
    private func staged(_ piece: Piece) -> String { "\(piece.file).piece-\(piece.start)" }

    /// Joins the pieces here onto the file, in order, as far as they go; true when the file is whole and the
    /// downloader was told.
    @discardableResult
    private func joinReady(_ job: Job) -> Bool {
        while let next = job.pieces.first {
            let have = Self.size(of: job.file)
            if have > next.start {
                // Already joined, as by a run before this one.
                try? FileManager.default.removeItem(atPath: staged(next))
                job.pieces.removeFirst()
                continue
            }
            guard have == next.start, FileManager.default.fileExists(atPath: staged(next)) else { break }
            do {
                try Self.append(staged(next), to: job.file)
                try? FileManager.default.removeItem(atPath: staged(next))
                job.pieces.removeFirst()
                job.received[next.start] = nil
            } catch {
                finish(job, whole: false, problem: "couldn't join a piece: \(error.localizedDescription)")
                return true
            }
        }
        if job.pieces.isEmpty {
            finish(job, whole: true, problem: nil)
            return true
        }
        tell(job, force: false)
        return false
    }

    private func finish(_ job: Job, whole: Bool, problem: String?) {
        guard jobs[job.file] === job else { return }
        jobs[job.file] = nil
        if let problem {
            Diagnostics.shared.problem(area: "downloads", text: "\(job.id): \(problem)")
        } else if !whole {
            Diagnostics.shared.warn(area: "downloads", text: "\(job.id): its link stopped answering; it is found again")
        }
        job.moved(KotlinLong(value: Self.size(of: job.file)))
        job.done(KotlinBoolean(value: whole), problem)
    }

    /// Tells the downloader the bytes fetched for the file so far, a few times a second at most.
    private func tell(_ job: Job, force: Bool) {
        guard force || Date().timeIntervalSince(job.toldAt) >= 0.25 else { return }
        job.toldAt = Date()
        let waiting = job.pieces.reduce(Int64(0)) { sum, piece in
            let here = Self.size(of: staged(piece))
            return sum + (here > 0 ? here : job.received[piece.start] ?? 0)
        }
        job.moved(KotlinLong(value: Self.size(of: job.file) + waiting))
    }

    // MARK: The session's news

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let piece = Self.piece(of: downloadTask) else { return }
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 0
        if status == 403 || status == 410 {
            jobs[piece.file]?.linkExpired = true
            return
        }
        // A part asked for comes back as one; the whole file only when the whole was asked for.
        guard status == 206 || (status == 200 && piece.start == 0 && piece.end < 0) else {
            Diagnostics.shared.warn(area: "downloads", text: "\(piece.id): a piece came back with HTTP \(status)")
            return
        }
        // A piece of a download deleted while it was on its way is let go, so it doesn't take room for nothing.
        guard Services.downloads.state(id: piece.id) != nil else {
            Diagnostics.shared.info(area: "downloads", text: "\(piece.id): a piece arrived after its download was deleted; let go")
            return
        }
        // The file the system fetched to goes when this returns, so it is moved beside the download now,
        // even with no job to join it, as when the app was woken for it: the next run joins it.
        let target = staged(piece)
        try? FileManager.default.removeItem(atPath: target)
        do {
            try FileManager.default.moveItem(at: location, to: URL(fileURLWithPath: target))
        } catch {
            Diagnostics.shared.warn(area: "downloads", text: "\(piece.id): a fetched piece couldn't be kept: \(error.localizedDescription)")
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let piece = Self.piece(of: downloadTask), let job = jobs[piece.file] else { return }
        job.received[piece.start] = totalBytesWritten
        tell(job, force: false)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let piece = Self.piece(of: task) else { return }
        if let error = error as NSError?, error.domain == NSURLErrorDomain, error.code == NSURLErrorCancelled { return }
        guard let job = jobs[piece.file] else { return }
        if job.linkExpired { return expire(job) }
        if FileManager.default.fileExists(atPath: staged(piece)) {
            joinReady(job)
            return
        }
        // Not here: lost on the way, or refused. Tried again a few times before the download stops.
        let tries = (job.tries[piece.start] ?? 0) + 1
        job.tries[piece.start] = tries
        job.received[piece.start] = nil
        let why = error.map { "\(($0 as NSError).domain) \(($0 as NSError).code)" } ?? "HTTP \((task.response as? HTTPURLResponse)?.statusCode ?? 0)"
        guard tries <= Self.triesEach, let address = URL(string: job.url) else {
            return finish(job, whole: false, problem: "a piece kept failing (\(why))")
        }
        Diagnostics.shared.info(area: "downloads", text: "\(job.id): a piece failed (\(why)); trying it again")
        start(piece, address, job)
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        let handler = wokenFor
        wokenFor = nil
        DispatchQueue.main.async { handler?() }
    }

    /// The links stopped answering: the other pieces under way are stopped, and the downloader finds the video
    /// again and hands the file back with new links, keeping the pieces already here.
    private func expire(_ job: Job) {
        guard jobs[job.file] === job else { return }
        let file = job.file
        session.getAllTasks { tasks in
            for task in tasks where Self.piece(of: task)?.file == file { task.cancel() }
        }
        finish(job, whole: false, problem: nil)
    }

    // MARK: Files

    private static func piece(of task: URLSessionTask) -> Piece? {
        guard let words = task.taskDescription, let data = words.data(using: .utf8) else { return nil }
        return try? JSONDecoder().decode(Piece.self, from: data)
    }

    private static func size(of file: String) -> Int64 {
        ((try? FileManager.default.attributesOfItem(atPath: file))?[.size] as? NSNumber)?.int64Value ?? 0
    }

    /// Adds the bytes of `piece` to the end of `file`, a little at a time, making the file when it isn't there.
    private static func append(_ piece: String, to file: String) throws {
        if !FileManager.default.fileExists(atPath: file) {
            FileManager.default.createFile(atPath: file, contents: nil)
        }
        let reading = try FileHandle(forReadingFrom: URL(fileURLWithPath: piece))
        let writing = try FileHandle(forWritingTo: URL(fileURLWithPath: file))
        defer {
            try? reading.close()
            try? writing.close()
        }
        try writing.seekToEnd()
        while let chunk = try reading.read(upToCount: 1 << 20), !chunk.isEmpty {
            try writing.write(contentsOf: chunk)
        }
    }

    /// How big each piece is, within what the service sends at full speed, and how many come at once.
    private static let pieceBytes: Int64 = 8 * 1024 * 1024
    private static let atOnce = 4
    /// How many times a piece is tried before the download stops.
    private static let triesEach = 3
}

/// Tells the person when one of their downloads is done or has failed, with a notification, asking leave the
/// first time a download starts. Offline picks come and go on their own, so they aren't told.
final class DownloadNotices: @unchecked Sendable {
    static let shared = DownloadNotices()

    private var known: [String: DownloadState] = [:]
    private var watching: KotlinAutoCloseable?

    /// Starts following the downloads, at launch, even when the app was only woken for its downloads.
    func start() {
        guard watching == nil else { return }
        let downloads = Services.downloads
        for item in downloads.current { known[item.id] = item.state }
        watching = downloads.watch { [weak self] items in
            DispatchQueue.main.async { self?.changed(items) }
        }
    }

    private func changed(_ items: [DownloadItem]) {
        for item in items where !item.picked {
            let before = known[item.id]
            guard before != item.state else { continue }
            if item.state == DownloadState.downloading {
                askOnce()
            } else if item.state == DownloadState.done && before != nil {
                tell("Downloaded: \(item.title)", item)
                Diagnostics.shared.info(area: "downloads", text: "\(item.id): done, \(item.bytesTotal >> 20) MB")
            } else if item.state == DownloadState.failed && before != nil {
                tell("Download failed: \(item.title)", item)
            }
        }
        known = Dictionary(items.map { ($0.id, $0.state) }, uniquingKeysWith: { first, _ in first })
    }

    /// Asks leave to tell about downloads, the first time one starts.
    private func askOnce() {
        guard !UserDefaults.standard.bool(forKey: Self.askedKey) else { return }
        UserDefaults.standard.set(true, forKey: Self.askedKey)
        Task { _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) }
    }

    /// A notification that opens the video when tapped, as a new video's alert does.
    private func tell(_ words: String, _ item: DownloadItem) {
        let content = UNMutableNotificationContent()
        content.title = words
        content.sound = .default
        content.userInfo = ["video": item.id, "title": item.title, "channel": item.channelName ?? "", "channelId": item.channelId ?? "", "picture": item.picture ?? ""]
        let request = UNNotificationRequest(identifier: "download-\(item.id)-\(item.state.name)", content: content, trigger: nil)
        Task { try? await UNUserNotificationCenter.current().add(request) }
    }

    private static let askedKey = "downloads.askedNotifications"
}
