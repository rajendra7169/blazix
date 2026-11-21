import BlazixCore
import SwiftUI
import UIKit

/// The bell on Home's top bar, left of the account, as on Android: it opens Notifications, and carries how many
/// are new, the alerts not yet read and the account's notifications that came since they were last looked at.
struct BellButton: View {
    @ObservedObject private var inbox = InboxModel.shared
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    let action: () -> Void

    var body: some View {
        let count = inbox.count(signedIn: account.account != nil)
        IconButton(.bell, label: count > 0 ? "Notifications, \(count) new" : "Notifications", action: action)
            .overlay(alignment: .topTrailing) {
                if count > 0 {
                    Text(count > Self.mostCounted ? "\(Self.mostCounted)+" : "\(count)")
                        .font(Typeface.sans(10, weight: 700))
                        .foregroundStyle(colors.onAccent)
                        .lineLimit(1)
                        .padding(.horizontal, 4)
                        .frame(minWidth: 18, minHeight: 18)
                        .background(colors.accent, in: Capsule())
                        .overlay(Capsule().stroke(colors.ground, lineWidth: 2))
                        .padding(.top, 5)
                        .padding(.trailing, 4)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
    }

    /// The most the bell's count says before it shows a plus.
    private static let mostCounted = 99
}

/// The two lists of Notifications.
private enum BellList: String, CaseIterable, Hashable {
    case alerts = "Your alerts"
    case service = "YouTube"
}

/// Notifications, from the bell on Home, as on Android: the new video alerts this phone posted, kept to read
/// again, and, signed in, the account's own notifications on the service, fetched only when that list opens.
struct NotificationsView: View {
    @ObservedObject private var inbox = InboxModel.shared
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @State private var chosen: BellList = .alerts

    var body: some View {
        let list = account.account != nil ? chosen : .alerts
        VStack(spacing: 0) {
            ScreenHeader("Notifications") {
                if list == .alerts && inbox.unread > 0 {
                    HeaderTextButton("Mark all read") { inbox.store.markAllRead() }
                }
            }
            if account.account != nil {
                Segments(options: BellList.allCases, selected: list, label: { $0.rawValue }, onSelect: { chosen = $0 })
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 10)
            }
            switch list {
            case .alerts: AlertList()
            case .service: ServiceList()
            }
        }
        .background(colors.ground)
    }
}

/// The new video alerts, newest first: a tap opens the video, a swipe to the left takes it away, a hold offers both.
private struct AlertList: View {
    @ObservedObject private var inbox = InboxModel.shared
    @ObservedObject private var reminders = RemindersModel.shared
    @Environment(\.open) private var open
    @State private var menuFor: AlertMenu?

    var body: some View {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        // Those started over an hour ago are gone from the reminders' own list, so they don't bring the row either.
        let shownReminders = reminders.reminders.filter { $0.startsAtSeconds * 1000 >= now - Self.reminderShownMs }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                // The premieres and lives asked about are told of here too, so the bell leads to them.
                if !shownReminders.isEmpty {
                    let coming = shownReminders.filter { $0.startsAtSeconds * 1000 > now }.count
                    PlaceRow(
                        glyph: .calendar,
                        title: "Reminders",
                        detail: coming == 0 ? "Premieres and lives you asked to be told about" : coming == 1 ? "1 coming up" : "\(coming) coming up",
                        action: { open(.reminders) }
                    )
                    .padding(.horizontal, 6)
                }
                if inbox.alerts.isEmpty {
                    NoAlerts()
                } else {
                    ForEach(inbox.alerts, id: \.videoId) { alert in
                        AlertRow(
                            alert: alert,
                            now: now,
                            onOpen: {
                                inbox.store.markRead(videoId: alert.videoId)
                                if let item = alert.toItem() { open(item) }
                            },
                            onHold: { menuFor = AlertMenu(id: alert.videoId, read: alert.read) },
                            onRemove: { inbox.store.remove(videoId: alert.videoId) }
                        )
                    }
                }
            }
            .padding(.bottom, 32)
        }
        .sheet(item: $menuFor) { menu in AlertMenuSheet(menu: menu) }
    }

    /// Reminders stay in their list for an hour after their start.
    private static let reminderShownMs: Int64 = 60 * 60 * 1000
}

/// The alert a hold asked about.
private struct AlertMenu: Identifiable {
    let id: String
    let read: Bool
}

/// What a hold on an alert offers: to mark it read or unread, or to remove it.
private struct AlertMenuSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let menu: AlertMenu

    var body: some View {
        let store = InboxModel.shared.store
        VStack(alignment: .leading, spacing: 0) {
            MenuLine(.check, menu.read ? "Mark as unread" : "Mark as read") {
                if menu.read { store.markUnread(videoId: menu.id) } else { store.markRead(videoId: menu.id) }
                dismiss()
            }
            MenuLine(.trash, "Remove") {
                store.remove(videoId: menu.id)
                dismiss()
            }
        }
        .padding(.top, 24)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitsSheet(colors.surface)
    }
}

/// No alerts yet: what they are, and, with them off, the way to turn them on.
private struct NoAlerts: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.open) private var open

    var body: some View {
        if prefs.current.uploadAlerts {
            EmptyStateView(
                glyph: .bell,
                title: "No alerts yet",
                help: "When a channel you follow puts out a video, its alert is kept here too. New videos are looked for about every hour."
            )
        } else {
            EmptyStateView(
                glyph: .bell,
                title: "No alerts yet",
                help: "Turn on new video alerts to be told when a channel you follow puts out a video. Each alert is kept here too.",
                actionLabel: "Turn on in Settings",
                action: { open(.settingsPage("feeds")) }
            )
        }
    }
}

/// One alert: the video's picture, its title, the channel and how long ago, and a dot while it is unread.
/// Swiped to the left it is taken away, showing Remove under it as it moves.
private struct AlertRow: View {
    @Environment(\.colors) private var colors
    let alert: InboxAlert
    let now: Int64
    let onOpen: () -> Void
    let onHold: () -> Void
    let onRemove: () -> Void

    /// How far the row is swiped, and whether the finger moved sideways, once that is known.
    @State private var offset: CGFloat = 0
    @State private var sideways: Bool?
    @State private var width: CGFloat = 1

    var body: some View {
        ZStack {
            if offset != 0 {
                HStack(spacing: 10) {
                    Spacer(minLength: 0)
                    LineIcon(.trash, size: 20)
                    Text("Remove").font(TextStyle.label)
                }
                .foregroundStyle(colors.text)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(colors.raised)
            }
            content
                .background(colors.ground)
                .offset(x: offset)
        }
        .background(GeometryReader { box in
            Color.clear
                .onAppear { width = max(box.size.width, 1) }
                .onChange(of: box.size.width) { _, now in width = max(now, 1) }
        })
        .simultaneousGesture(
            DragGesture(minimumDistance: 14)
                .onChanged { value in
                    if sideways == nil { sideways = abs(value.translation.width) > abs(value.translation.height) }
                    guard sideways == true else { return }
                    offset = min(max(value.translation.width, -width), 0)
                }
                .onEnded { _ in
                    defer { sideways = nil }
                    guard sideways == true else { return }
                    if offset < -width * Self.share {
                        withAnimation(.easeOut(duration: 0.16)) { offset = -width }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                            onRemove()
                            offset = 0
                        }
                    } else {
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.86)) { offset = 0 }
                    }
                }
        )
        .accessibilityAction(named: "More", onHold)
        .accessibilityAction(named: "Remove", onRemove)
    }

    private var content: some View {
        HStack(spacing: 12) {
            Thumbnail(
                url: URL(string: alert.picture ?? "https://i.ytimg.com/vi/\(alert.videoId)/hqdefault.jpg"),
                radius: Corners.small,
                points: 112
            )
            .frame(width: 112, height: 63)
            VStack(alignment: .leading, spacing: 3) {
                Text(alert.title)
                    .font(Typeface.sans(14, weight: alert.read ? 400 : 600))
                    .foregroundStyle(alert.read ? colors.muted : colors.text)
                    .lineLimit(2)
                Text([alert.channelName, alert.agoText(nowMs: now)].compactMap { $0 }.joined(separator: " · "))
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .lineLimit(1)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            UnreadDot(unread: !alert.read)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 8)
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
        .onLongPressGesture(minimumDuration: 0.45) {
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            onHold()
        }
    }

    /// How far across a swipe goes, as a share of the row, before it takes the alert away.
    private static var share: CGFloat { 0.4 }
}

/// The accent dot of something not yet read, or the room it takes, so the rows line up.
private struct UnreadDot: View {
    @Environment(\.colors) private var colors
    let unread: Bool

    var body: some View {
        Circle()
            .fill(unread ? colors.accent : Color.clear)
            .frame(width: 8, height: 8)
            .accessibilityLabel(unread ? "Unread" : "")
    }
}

/// The account's notifications, fetched page by page as the list is scrolled, kept with the screen.
@MainActor
private final class ServicePages: ObservableObject {
    @Published private(set) var items: [ServiceNotification] = []
    @Published private(set) var loading = false
    @Published private(set) var failed = false
    @Published private(set) var started = false
    /// Those opened from here while the list shows, so they show as read at once.
    @Published var opened: Set<String> = []
    private var next: String?

    var hasMore: Bool { next != nil }

    func start() async {
        guard !started else { return }
        started = true
        await load { try await Services.engine.notifications.first() }
    }

    func more() async {
        guard let key = next, !loading, !failed else { return }
        await load { try await Services.engine.notifications.more(next: key) }
    }

    func retry() async {
        failed = false
        if items.isEmpty { await load { try await Services.engine.notifications.first() } } else { await more() }
    }

    private func load(_ fetch: () async throws -> NotificationPage?) async {
        loading = true
        failed = false
        defer { loading = false }
        guard let page = try? await fetch() else {
            failed = true
            return
        }
        let known = Set(items.map(\.id))
        items += page.items.filter { !known.contains($0.id) }
        next = page.next
    }
}

/// The account's own notifications on the service, newest first; a tap opens the video, its comments, or the channel.
private struct ServiceList: View {
    @StateObject private var pages = ServicePages()
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.open) private var open

    var body: some View {
        let store = InboxModel.shared.store
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(pages.items, id: \.id) { notification in
                    let read = notification.read || pages.opened.contains(notification.id) || store.openedOnService(id: notification.id)
                    ServiceRow(notification: notification, read: read) {
                        pages.opened.insert(notification.id)
                        store.markServiceOpened(id: notification.id)
                        go(notification)
                    }
                }
                Group {
                    if pages.failed {
                        ProblemView(message: "Your notifications didn't load. Check the connection and try again.") { Task { await pages.retry() } }
                    } else if pages.items.isEmpty && (pages.loading || !pages.started) {
                        RowsSkeleton(rows: 6).padding(.horizontal, 20)
                    } else if pages.loading || pages.hasMore {
                        Shimmer().frame(height: 6).clipShape(Capsule()).padding(.horizontal, 20).padding(.vertical, 12)
                    } else if pages.items.isEmpty {
                        EmptyStateView(glyph: .bell, title: "No notifications", help: "Your account's notifications show here, such as new videos and replies to your comments.")
                    }
                }
                .task(id: "\(pages.items.count)|\(pages.hasMore)") {
                    if pages.hasMore { await pages.more() }
                }
            }
            .padding(.bottom, 32)
        }
        // Opening the list is looking at them: the bell stops counting what the service had counted so far.
        .task {
            store.sawService()
            await pages.start()
            if pages.failed { Diagnostics.shared.info(area: "screen", text: "the account's notifications didn't load") }
        }
    }

    /// Opens where a notification leads: its video, with the comments open for a reply; or else its channel.
    private func go(_ notification: ServiceNotification) {
        if let video = notification.toVideo() {
            open(video)
            if notification.commentId != nil && !video.isShort { sheet.commentsOpen = true }
        } else if let channel = notification.channelId {
            open(.channel(id: channel, name: nil))
        }
    }
}

/// One of the account's notifications: who it is from, what it says and when, the video's picture, and a dot while unread.
private struct ServiceRow: View {
    @Environment(\.colors) private var colors
    let notification: ServiceNotification
    let read: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(alignment: .top, spacing: 12) {
                RemotePicture(url: notification.channelPicture.flatMap { URL(string: $0) }, points: 40, placeholder: colors.raised)
                    .frame(width: 40, height: 40)
                    .clipShape(Circle())
                VStack(alignment: .leading, spacing: 3) {
                    Text(notification.text)
                        .font(Typeface.sans(14, weight: read ? 400 : 600))
                        .foregroundStyle(read ? colors.muted : colors.text)
                        .lineLimit(3)
                    if let sent = notification.sentText {
                        Text(sent).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                if let picture = notification.videoPicture {
                    Thumbnail(url: URL(string: picture), radius: Corners.small, points: 96)
                        .frame(width: 96, height: 54)
                }
                UnreadDot(unread: !read).padding(.top, 16)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }
}
