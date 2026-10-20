import BlazixCore
import ImageIO
import SwiftUI
import UIKit

/// A broadcast's chat as it comes in, from its first key on the video's page, as on Android. Live, it
/// asks for more as often as the service says to; replayed, it follows the video, so each message shows
/// at the moment it was written and a jump in the video starts the replay again from there. It asks only
/// while `run` runs, which the chat does while it is open and the app is on screen.
@MainActor
final class ChatFeedModel: ObservableObject {
    let replay: Bool
    private var key: String
    private var log = ChatLog()
    private let began = Date()

    @Published private(set) var messages: [ChatMessage] = []
    @Published private(set) var modes: [ChatMode] = []
    /// The way the chat is read, by its title, once the person picked one.
    @Published private(set) var mode: String?
    /// True until the first answer has come.
    @Published private(set) var loading = true
    /// True after the service didn't answer twice in a row; it keeps trying.
    @Published private(set) var failing = false
    /// True once a live chat has ended.
    @Published private(set) var ended = false
    /// Whether the list stays at the newest message; false while the person reads further up.
    @Published var following = true
    /// Messages that came in while the person read further up.
    @Published var unseen = 0

    init(first: String, replay: Bool) {
        key = first
        self.replay = replay
    }

    /// Reads the chat another way, such as Live chat in place of Top chat.
    func choose(_ choice: ChatMode) {
        mode = choice.title
        key = choice.key
        log = ChatLog()
        messages = []
        loading = true
        ended = false
        unseen = 0
    }

    /// Asks and shows until the task is cancelled; `position` is where the video is, in seconds, for a replay.
    func run(position: @escaping @MainActor () -> Double) async {
        var askAt: Int64 = 0
        var failures: Int64 = 0
        while !Task.isCancelled {
            let now = Int64(Date().timeIntervalSince(began) * 1000)
            let current = log
            var came: Int32 = 0
            if replay {
                let at = Int64(position() * 1000)
                let need = current.replayNeed(positionMs: at, nowMs: now)
                let asking: String? = need == ReplayNeed.again ? (current.seekKey ?? key) : need == ReplayNeed.more ? current.next : nil
                if let asking, now >= askAt {
                    let page = (try? await Services.engine.chat.replay(key: asking, positionMs: at)) ?? nil
                    if Task.isCancelled { return }
                    if current !== log { continue }
                    if let page {
                        failures = 0
                        current.takeReplay(page: page, nowMs: now)
                    } else {
                        failures += 1
                        askAt = now + min(failures * Self.retryStepMs, Self.retryMostMs)
                    }
                }
                came = current.showUpTo(positionMs: Int64(position() * 1000))
            } else if now >= askAt && !ended {
                let page = (try? await Services.engine.chat.page(key: current.next ?? key)) ?? nil
                if Task.isCancelled { return }
                if current !== log { continue }
                if let page {
                    failures = 0
                    came = current.take(page: page, nowMs: now)
                    askAt = now + current.waitMs
                    ended = current.next == nil
                } else {
                    failures += 1
                    askAt = now + min(failures * Self.retryStepMs, Self.retryMostMs)
                }
            } else {
                came = current.letOut(nowMs: now)
            }
            failing = failures >= 2
            if current.started { loading = false }
            if came > 0 || messages.count != current.messages.count {
                messages = current.messages
                if !following { unseen += Int(came) }
            }
            if modes.isEmpty && !current.modes.isEmpty { modes = current.modes }
            try? await Task.sleep(nanoseconds: Self.tickNs)
        }
    }

    private static let tickNs: UInt64 = 400_000_000
    private static let retryStepMs: Int64 = 3_000
    private static let retryMostMs: Int64 = 30_000
}

/// Where the comments would be on a live video's page: the live chat, with a red dot while live, or
/// its chat replay for a past broadcast, opening the chat on a tap.
struct ChatTeaser: View {
    @Environment(\.colors) private var colors
    let replay: Bool
    let onOpen: () -> Void

    var body: some View {
        Button(action: onOpen) {
            HStack(spacing: 10) {
                if !replay { Circle().fill(Color(hex: 0xE53935)).frame(width: 8, height: 8) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(replay ? "Chat replay" : "Live chat").font(TextStyle.title).foregroundStyle(colors.text)
                    Text(replay ? "What people said, in step with the video" : "What people are saying right now")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                }
                Spacer(minLength: 0)
                LineIcon(.comment, size: 20).foregroundStyle(colors.muted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }
}

/// The chat over a full-screen video, in a sheet from the bottom, as the comments open there.
struct LiveChatSheet: View {
    @Environment(\.colors) private var colors
    @ObservedObject var feed: ChatFeedModel

    var body: some View {
        LiveChatBody(feed: feed)
            .padding(.top, 20)
            .background(colors.surface)
            .presentationDetents([.medium, .large])
            .presentationBackground(colors.surface)
    }
}

/// The chat itself: its name, the ways it can be read, and the messages, the newest at the foot. The
/// list stays at the newest unless the person scrolls up to read, when a pill counts what came in since
/// and brings them back down. It is only read here: nothing is sent.
struct LiveChatBody: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var playback: PagePlayer
    @Environment(\.colors) private var colors
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject var feed: ChatFeedModel
    /// Puts the chat away; nil in a sheet, which is pulled down instead.
    var onClose: (() -> Void)? = nil

    var body: some View {
        let blocked = prefs.current.blockedWords
        let shown = feed.messages.filter { message in !blocked.contains { !$0.isEmpty && message.text.localizedCaseInsensitiveContains($0) } }
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                if !feed.replay { Circle().fill(Color(hex: 0xE53935)).frame(width: 8, height: 8) }
                Text(feed.replay ? "Chat replay" : "Live chat").font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
                if let onClose { IconButton(.close, label: "Close the chat", action: onClose) }
            }
            .padding(.leading, 20)
            .padding(.trailing, 8)
            .frame(minHeight: 44)
            if feed.modes.count > 1 {
                let picked = feed.mode ?? feed.modes.first(where: { $0.selected })?.title ?? feed.modes.first?.title
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(feed.modes, id: \.title) { each in
                            Chip(label: each.title, selected: each.title == picked) {
                                if each.title != picked { feed.choose(each) }
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .padding(.vertical, 10)
            }
            ScrollViewReader { scroller in
                ZStack(alignment: .bottom) {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 10) {
                            if feed.loading {
                                ChatSkeleton()
                            } else if shown.isEmpty {
                                Text(feed.replay ? "Messages show here as the video reaches them." : "No messages yet.")
                                    .font(TextStyle.caption)
                                    .foregroundStyle(colors.muted)
                                    .padding(.vertical, 8)
                            }
                            ForEach(shown, id: \.id) { message in ChatRowView(message: message) }
                            if feed.failing {
                                Text("Can't reach the chat. Trying again…").font(TextStyle.caption).foregroundStyle(colors.muted).padding(.vertical, 6)
                            }
                            if feed.ended && !feed.replay {
                                Text("The chat has ended.").font(TextStyle.caption).foregroundStyle(colors.muted).padding(.vertical, 6)
                            }
                            // At the foot of the list: seen, the list is at the newest again.
                            Color.clear.frame(height: 1).id(Self.foot)
                                .onAppear {
                                    feed.following = true
                                    feed.unseen = 0
                                }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                    }
                    // The person dragging the list down, to read what came before, stops it following.
                    .simultaneousGesture(DragGesture(minimumDistance: 8).onChanged { drag in
                        if drag.translation.height > 0 { feed.following = false }
                    })
                    .onChange(of: shown.last?.id) { _, _ in
                        if feed.following { scroller.scrollTo(Self.foot, anchor: .bottom) }
                    }
                    if !feed.following && feed.unseen > 0 {
                        Button {
                            feed.following = true
                            feed.unseen = 0
                            withAnimation(.easeOut(duration: 0.25)) { scroller.scrollTo(Self.foot, anchor: .bottom) }
                        } label: {
                            Text(feed.unseen == 1 ? "1 new message" : "\(feed.unseen) new messages")
                                .font(TextStyle.label)
                                .foregroundStyle(colors.onAccent)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(colors.accent, in: Capsule())
                        }
                        .buttonStyle(PressStyle())
                        .padding(.bottom, 14)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                    }
                }
                .animation(.easeOut(duration: 0.2), value: !feed.following && feed.unseen > 0)
            }
        }
        // It asks only while the chat is open and the app is on screen.
        .task(id: scenePhase == .active) {
            guard scenePhase == .active else { return }
            await feed.run { [playback] in playback.position }
        }
    }

    private static let foot = "chat-foot"
}

/// One message of the chat, drawn as its kind is: words, a Super Chat's coloured card, a sticker, or a member's small card.
struct ChatRowView: View {
    @Environment(\.colors) private var colors
    let message: ChatMessage

    var body: some View {
        switch message.kind {
        case ChatKind.superchat, ChatKind.sticker: paidCard
        case ChatKind.membership, ChatKind.gift: memberCard
        case ChatKind.notice:
            Text(message.text)
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        default:
            HStack(alignment: .top, spacing: 10) {
                Avatarish(name: message.author, picture: message.authorPicture, size: 24)
                ChatWords(message: message, withName: true, ink: colors.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    /// A Super Chat or a paid sticker: a card in the colour the service gives it, the amount at the top.
    private var paidCard: some View {
        let body = message.colour.map { Color(argb: Int32(truncatingIfNeeded: $0.int64Value)) } ?? colors.accent
        let head = message.headerColour.map { Color(argb: Int32(truncatingIfNeeded: $0.int64Value)) } ?? body
        let ink = message.textColour.map { Color(argb: Int32(truncatingIfNeeded: $0.int64Value)) } ?? .black
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Avatarish(name: message.author, picture: message.authorPicture, size: 28)
                VStack(alignment: .leading, spacing: 0) {
                    Text(message.author).font(TextStyle.caption).foregroundStyle(ink.opacity(0.75)).lineLimit(1)
                    if let amount = message.amount { Text(amount).font(TextStyle.title).foregroundStyle(ink) }
                }
                Spacer(minLength: 0)
                if let sticker = message.sticker {
                    RemotePicture(url: URL(string: sticker), points: 56).frame(width: 56, height: 56)
                        .accessibilityLabel("Sticker")
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(head)
            if !message.pieces.isEmpty {
                ChatWords(message: message, withName: false, ink: ink)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .background(body)
        .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
    }

    /// A new member, a member's milestone, or gifted memberships: a small card in the members' green.
    private var memberCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Avatarish(name: message.author, picture: message.authorPicture, size: 24)
                VStack(alignment: .leading, spacing: 0) {
                    Text(message.author).font(TextStyle.caption).foregroundStyle(chatMemberGreen).lineLimit(1)
                    if let header = message.header { Text(header).font(TextStyle.label).foregroundStyle(colors.text) }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            if !message.pieces.isEmpty {
                ChatWords(message: message, withName: false, ink: colors.text)
                    .padding(.horizontal, 12)
                    .padding(.bottom, 8)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(chatMemberGreen.opacity(0.16), in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
    }
}

/// The author's name, tinted for the channel's owner, its moderators and members, with a member's badge
/// beside it, then the words, with the channel's own emoji drawn in place of their shortcuts once they
/// have come.
struct ChatWords: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var pictures = ChatPictures.shared
    let message: ChatMessage
    let withName: Bool
    let ink: Color

    var body: some View {
        var line = Text("")
        if withName {
            let tint: Color = message.isOwner ? colors.accent : message.isModerator ? chatModeratorBlue : message.isMember ? chatMemberGreen : colors.muted
            line = line + Text(message.author).foregroundColor(tint).fontWeight(message.isOwner || message.isModerator ? .semibold : nil)
            if message.isModerator { line = line + Text(" ⚒").foregroundColor(chatModeratorBlue) }
            if message.isVerified { line = line + Text(" ✓").foregroundColor(colors.muted) }
            if let badge = message.memberBadge, let picture = pictures.picture(badge, points: 15) {
                line = line + Text(" ") + Text(Image(uiImage: picture)).baselineOffset(-2)
            }
            line = line + Text("  ")
        }
        for piece in message.pieces {
            if let address = piece.emoji, let picture = pictures.picture(address, points: 20) {
                line = line + Text(Image(uiImage: picture)).baselineOffset(-4)
            } else {
                line = line + Text(piece.text).foregroundColor(ink)
            }
        }
        return line.font(TextStyle.body)
    }
}

/// The small pictures in chat messages, the channel's own emoji and members' badges: fetched once,
/// decoded at the size they are drawn, and kept, so a message shows its emoji as soon as they have come.
@MainActor
final class ChatPictures: ObservableObject {
    static let shared = ChatPictures()

    @Published private var ready: [String: UIImage] = [:]
    private var asked = Set<String>()

    /// The picture at `address`, `points` tall, or nil while it is on its way.
    func picture(_ address: String, points: CGFloat) -> UIImage? {
        let key = "\(address)|\(Int(points))"
        if let image = ready[key] { return image }
        if asked.insert(key).inserted, let url = URL(string: address) {
            Task {
                guard let (data, _) = try? await Pictures.session.data(for: Pictures.request(url)) else { return }
                let pixels = Int((points * UIScreen.main.scale).rounded())
                guard let image = await Task.detached(priority: .utility, operation: { Self.decode(data, pixels: pixels) }).value else { return }
                if ready.count > Self.most { ready.removeAll() }
                ready[key] = image
            }
        }
        return nil
    }

    nonisolated private static func decode(_ data: Data, pixels: Int) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: max(pixels, 1),
        ]
        guard let picture = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: picture, scale: UIScreen.main.scale, orientation: .up)
    }

    /// How many pictures are kept before starting over.
    private static let most = 400
}

private struct ChatSkeleton: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(0..<4, id: \.self) { row in
                HStack(spacing: 10) {
                    Shimmer().frame(width: 24, height: 24).clipShape(Circle())
                    Shimmer().frame(width: row % 2 == 0 ? 220 : 160, height: 14).clipShape(Capsule())
                }
            }
        }
    }
}

/// The tints the service gives moderators' and members' names.
let chatModeratorBlue = Color(hex: 0x5E84F1)
let chatMemberGreen = Color(hex: 0x2BA640)
