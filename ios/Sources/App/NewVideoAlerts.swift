import BackgroundTasks
import BlazixCore
import SwiftUI
import UserNotifications

/// New video alerts: with the switch on, whenever the iPhone gives the app a moment in the
/// background, about every hour at most, it looks at the news feeds of the channels followed on
/// this phone and shows a notification for each new video, which opens it. It starts from the
/// moment it is turned on, never looks while notifications aren't allowed, and never tells the
/// same video twice. Nothing is asked of the service but the channels' public news feeds, and
/// nothing leaves the phone.
@MainActor
final class NewVideoAlerts: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = NewVideoAlerts()

    /// The system's name for the look, also listed in the app's Info.plist.
    nonisolated static let task = "com.blazify.video.new-videos"

    /// A video whose notification was tapped, waiting to be opened in the player.
    @Published var tapped: VideoData?

    /// True where the phone lets the app look in the background.
    static var possible: Bool { UIApplication.shared.backgroundRefreshStatus == .available }

    /// Becomes the notifications' delegate, so a tap opens its video, and makes sure the next look
    /// is asked for when the switch is on. Called once as the app starts.
    func start() {
        UNUserNotificationCenter.current().delegate = self
        guard PreferencesStore().current.uploadAlerts else { return }
        if kept.double(forKey: Keys.onSince) == 0 { kept.set(Self.nowMs(), forKey: Keys.onSince) }
        schedule()
    }

    /// Starts looking from now, asking first to show notifications, or stops. Starting again later
    /// starts from then, so old videos are never news.
    func turn(on: Bool) {
        guard on else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.task)
            return
        }
        kept.set(Self.nowMs(), forKey: Keys.onSince)
        kept.removeObject(forKey: Keys.lookedAt)
        kept.removeObject(forKey: Keys.told)
        kept.removeObject(forKey: Keys.held)
        schedule()
        Task { _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) }
    }

    /// Asks the iPhone for the next look, an hour from now at the soonest; it picks the moment.
    func schedule() {
        let request = BGAppRefreshTaskRequest(identifier: Self.task)
        request.earliestBeginDate = Date(timeIntervalSinceNow: Self.lookEvery)
        try? BGTaskScheduler.shared.submit(request)
    }

    /// The iPhone's turn to look: the next look is asked for first, then this one looks.
    static func refresh() async {
        shared.schedule()
        await shared.look()
        // The iPhone ends the turn it gave by cancelling it.
        if Task.isCancelled { Diagnostics.shared.warn(area: "app", text: "background time ran out while looking for new videos") }
    }

    /// Looks once and tells the person about what is new.
    func look() async {
        let prefs = PreferencesStore().current
        guard prefs.uploadAlerts else { return }
        // Until notifications are allowed, as while the iPhone is still asking, nothing is looked at, so nothing is missed.
        let status = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        guard status == .authorized || status == .provisional || status == .ephemeral else { return }
        let channels = LibraryStore().current.subscriptions
        guard !channels.isEmpty else { return }
        let now = Self.nowMs()
        let onSince = kept.double(forKey: Keys.onSince)
        guard onSince > 0 else {
            kept.set(now, forKey: Keys.onSince)
            return
        }
        // A video can reach a channel's feed a while after the moment it says it came out, so each
        // look goes back a few hours, and what was already told is remembered instead.
        let lookedAt = kept.double(forKey: Keys.lookedAt)
        let since = max(onSince, (lookedAt > 0 ? lookedAt : onSince) - Self.lookBackMs)
        // Each video already told, as "id|when it came out", kept only while it is inside the window.
        var told: [String: Double] = [:]
        for entry in kept.stringArray(forKey: Keys.told) ?? [] {
            let parts = entry.split(separator: "|", omittingEmptySubsequences: false)
            if parts.count == 2, let at = Double(parts[1]) { told[String(parts[0])] = at }
        }
        guard let found = try? await Services.engine.subscriptionFeed.uploadsSince(channels: channels, since: Int64(since), shorts: prefs.shortsInFeeds) else { return }
        let fresh: [(video: ItemVideo, at: Double)] = found.compactMap { pair in
            guard let video = pair.first, let at = pair.second else { return nil }
            return told["\(video.id)"] == nil ? (video, Double(at.int64Value)) : nil
        }
        let news = fresh.map { Waiting(video: $0.video, at: $0.at) }
        let held = waiting()
        let quiet = QuietHours.shared.isQuiet(hour: Int32(Calendar.current.component(.hour, from: Date())), from: prefs.quietFrom, to: prefs.quietTo)
        var holding = held
        if quiet {
            // In quiet hours what is new waits, to come together once they end.
            holding = Array(Self.once(news + held).prefix(Self.mostWaiting))
        } else if !held.isEmpty {
            // Just after them: one alert for all that waited and anything new, or the usual one when there is only one.
            let all = Self.once(news + held)
            if all.count == 1 { await show(all[0]) } else { await showTogether(all) }
            holding = []
        } else {
            for video in news.prefix(Self.mostAtOnce).reversed() { await show(video) }
        }
        kept.set(holding.map(\.kept), forKey: Keys.held)
        for (video, at) in fresh { told["\(video.id)"] = at }
        kept.set(now, forKey: Keys.lookedAt)
        kept.set(told.filter { $0.value > since }.map { "\($0.key)|\(Int64($0.value))" }, forKey: Keys.told)
    }

    /// A new video, as kept while it waits through quiet hours and as its alert shows it.
    private struct Waiting {
        let id: String
        let title: String
        let channel: String?
        let channelId: String?
        let picture: String?
        let at: Double

        init(video: ItemVideo, at: Double) {
            id = "\(video.id)"
            title = video.title
            channel = video.channelName
            channelId = video.channelId
            picture = video.thumbnails.first?.url
            self.at = at
        }

        init?(kept: [String: String]) {
            guard let id = kept["id"] else { return nil }
            self.id = id
            title = kept["title"] ?? ""
            channel = kept["channel"].flatMap { $0.isEmpty ? nil : $0 }
            channelId = kept["channelId"].flatMap { $0.isEmpty ? nil : $0 }
            picture = kept["picture"].flatMap { $0.isEmpty ? nil : $0 }
            at = Double(kept["at"] ?? "") ?? 0
        }

        /// The alert as the bell's list keeps it.
        var alert: InboxAlert {
            InboxAlert(videoId: id, title: title, channelName: channel, channelId: channelId, picture: picture, atMs: Int64(at), read: false)
        }

        var kept: [String: String] {
            ["id": id, "title": title, "channel": channel ?? "", "channelId": channelId ?? "", "picture": picture ?? "", "at": "\(Int64(at))"]
        }
    }

    /// The videos waiting for quiet hours to end, newest first.
    private func waiting() -> [Waiting] {
        (kept.array(forKey: Keys.held) as? [[String: String]] ?? []).compactMap(Waiting.init(kept:))
    }

    /// `videos` with each video once, the first of each kept.
    private static func once(_ videos: [Waiting]) -> [Waiting] {
        var seen = Set<String>()
        return videos.filter { seen.insert($0.id).inserted }
    }

    /// One alert for `videos` that waited through quiet hours: how many, and from whom. A tap opens the app.
    private func showTogether(_ videos: [Waiting]) async {
        InboxModel.shared.keep(videos.map(\.alert))
        let content = UNMutableNotificationContent()
        content.title = QuietHours.shared.summary(count: Int32(videos.count))
        content.body = QuietHours.shared.fromChannels(names: videos.compactMap(\.channel))
        content.sound = .default
        content.threadIdentifier = "new-videos"
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "new-videos-together", content: content, trigger: nil))
    }

    /// One video's notification: the channel, the title and its picture; a tap opens it.
    private func show(_ video: Waiting) async {
        InboxModel.shared.keep([video.alert])
        let id = video.id
        let picture = video.picture
        let content = UNMutableNotificationContent()
        content.title = video.channel ?? "New video"
        content.body = video.title
        content.sound = .default
        content.threadIdentifier = "new-videos"
        content.userInfo = [
            "video": id,
            "title": video.title,
            "channel": video.channel ?? "",
            "channelId": video.channelId ?? "",
            "picture": picture ?? "",
        ]
        if let picture, let file = await Self.pictureFile(picture, id: id),
           let attachment = try? UNNotificationAttachment(identifier: "picture", url: file, options: nil) {
            content.attachments = [attachment]
        }
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "new-video-\(id)", content: content, trigger: nil))
    }

    /// The video's picture as a file for the notification, or nil when it doesn't come quickly.
    private static func pictureFile(_ address: String, id: String) async -> URL? {
        guard let url = URL(string: address) else { return nil }
        var request = URLRequest(url: url)
        request.timeoutInterval = pictureWait
        guard let (data, _) = try? await URLSession.shared.data(for: request), !data.isEmpty else { return nil }
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("new-video-\(id).jpg")
        guard (try? data.write(to: file, options: .atomic)) != nil else { return nil }
        return file
    }

    /// Opens the video of a tapped notification, as a video in the player.
    private func open(id: String, title: String, channel: String?, channelId: String?, picture: String?) {
        let saved = SavedVideo(id: id, title: title, channelName: channel, channelId: channelId, lengthSeconds: nil, picture: picture, isShort: false, positionSeconds: 0, at: 0)
        tapped = saved.toItem().map(VideoData.init)
            ?? VideoData(id: id, title: title, channel: channel, meta: "", picture: picture.flatMap { URL(string: $0) }, corner: nil, badge: nil)
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let info = response.notification.request.content.userInfo
        if let id = info["video"] as? String {
            let title = info["title"] as? String ?? ""
            let channel = (info["channel"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            let channelId = (info["channelId"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            let picture = (info["picture"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            Task { @MainActor in
                // A new video alert tapped is read, in the bell's list too.
                InboxModel.shared.store.markRead(videoId: id)
                NewVideoAlerts.shared.open(id: id, title: title, channel: channel, channelId: channelId, picture: picture)
            }
        }
        completionHandler()
    }

    /// With the app open, a new video still shows as a banner.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    private var kept: UserDefaults { .standard }

    private enum Keys {
        static let onSince = "newVideoAlerts.onSince"
        static let lookedAt = "newVideoAlerts.lookedAt"
        static let told = "newVideoAlerts.told"
        static let held = "newVideoAlerts.held"
    }

    private static func nowMs() -> Double { Date().timeIntervalSince1970 * 1000 }

    private static let mostAtOnce = 8
    private static let mostWaiting = 50
    private static let lookEvery: TimeInterval = 60 * 60
    private static let lookBackMs: Double = 6 * 60 * 60 * 1000
    private static let pictureWait: TimeInterval = 8
}
