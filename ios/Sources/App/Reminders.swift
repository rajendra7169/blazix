import BlazixCore
import SwiftUI
import UserNotifications

/// Premiere and live reminders, as on Android: the list is the shared engine's store, and each reminder
/// has a notification waiting at its start, which says the channel is live now, or that it is premiering
/// now, and opens it with a tap. Views redraw whenever the list changes.
@MainActor
final class RemindersModel: ObservableObject {
    static let shared = RemindersModel()

    let store = ReminderStore()
    @Published private(set) var reminders: [Reminder] = []
    private var watching: KotlinAutoCloseable?

    private init() {
        reminders = store.current
        watching = store.watch { [weak self] next in
            Task { @MainActor in
                guard let self else { return }
                self.reminders = next
                await self.sync(next)
            }
        }
    }

    func isSet(_ id: String) -> Bool { reminders.contains { $0.videoId == id } }

    /// Sets a reminder for `upcoming`, asking first to show notifications.
    func set(_ upcoming: Upcoming) {
        Task { _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) }
        store.set(reminder: upcoming.reminder())
    }

    func remove(_ id: String) {
        store.remove(videoId: id)
    }

    /// Moves the reminder for `upcoming` to its start, when the channel moved it.
    func follow(_ upcoming: Upcoming) {
        if reminders.contains(where: { $0.videoId == upcoming.videoId && $0.startsAtSeconds != upcoming.startsAtSeconds }) {
            store.moveTo(videoId: upcoming.videoId, startsAtSeconds: upcoming.startsAtSeconds)
        }
    }

    /// Looks again at when each reminder's video starts, as the app comes to the front, and moves the
    /// reminders whose start the channel put off, with their notifications.
    func refresh() async {
        let now = Int64(Date().timeIntervalSince1970)
        for reminder in reminders where reminder.startsAtSeconds > now && reminder.startsAtSeconds - now < Self.lookAhead {
            guard let found = (try? await Services.engine.upcoming.of(id: reminder.videoId)) ?? nil else { continue }
            follow(found)
        }
    }

    /// The notifications waiting match the list: one at each start still to come, those taken away gone.
    private func sync(_ reminders: [Reminder]) async {
        let center = UNUserNotificationCenter.current()
        let waiting = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(Self.prefix) }
        let wanted = Set(reminders.map { Self.prefix + $0.videoId })
        center.removePendingNotificationRequests(withIdentifiers: waiting.filter { !wanted.contains($0) })
        let now = Date().timeIntervalSince1970
        for reminder in reminders where Double(reminder.startsAtSeconds) > now {
            let content = UNMutableNotificationContent()
            content.title = reminder.alertTitle
            content.body = reminder.title
            content.sound = .default
            content.threadIdentifier = "reminders"
            // The same keys as new video alerts, whose tap opens the video.
            content.userInfo = [
                "video": reminder.videoId,
                "title": reminder.title,
                "channel": reminder.channelName ?? "",
                "channelId": reminder.channelId ?? "",
                "picture": reminder.picture ?? "",
            ]
            if let picture = reminder.picture, let file = await Self.pictureFile(picture, id: reminder.videoId),
               let attachment = try? UNNotificationAttachment(identifier: "picture", url: file, options: nil) {
                content.attachments = [attachment]
            }
            let at = Date(timeIntervalSince1970: Double(reminder.startsAtSeconds))
            let when = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: at)
            let request = UNNotificationRequest(identifier: Self.prefix + reminder.videoId, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: when, repeats: false))
            try? await center.add(request)
        }
    }

    /// The video's picture as a file for the notification, or nil when it doesn't come quickly.
    private static func pictureFile(_ address: String, id: String) async -> URL? {
        guard let url = URL(string: address) else { return nil }
        var request = URLRequest(url: url)
        request.timeoutInterval = 8
        guard let (data, _) = try? await URLSession.shared.data(for: request), !data.isEmpty else { return nil }
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("reminder-\(id).jpg")
        guard (try? data.write(to: file, options: .atomic)) != nil else { return nil }
        return file
    }

    private static let prefix = "reminder-"
    /// Reminders starting within two weeks are looked at again as the app comes to the front.
    private static let lookAhead: Int64 = 14 * 24 * 60 * 60

    deinit { watching?.close() }
}

/// How many minutes the person's own time is ahead of UTC at `seconds`, for saying when something starts.
func utcOffsetMinutes(at seconds: Int64) -> Int32 {
    Int32(TimeZone.current.secondsFromGMT(for: Date(timeIntervalSince1970: Double(seconds))) / 60)
}

/// Whether the iPhone shows the time on a twelve-hour clock, with AM and PM.
var twelveHourClock: Bool {
    (DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .current) ?? "").contains("a")
}
