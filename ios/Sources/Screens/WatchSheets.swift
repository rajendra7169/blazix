import BlazixCore
import SwiftUI
import UIKit

/// Comments loaded page by page from a first key: a video's comments, or one comment's replies.
@MainActor
final class CommentListModel: ObservableObject {
    @Published private(set) var items: [Comment] = []
    @Published private(set) var countText: String?
    @Published private(set) var orders: [CommentOrder] = []
    /// Loading until the first page has come, so the view that starts it always shows something.
    @Published private(set) var loading = true
    @Published private(set) var failed = false
    /// The key to write a comment here, when the person is signed in.
    @Published private(set) var writeKey: String?
    private var first: String
    private var next: String?
    private var started = false

    var hasMore: Bool { next != nil }

    init(first: String) {
        self.first = first
    }

    func start() async {
        guard !started else { return }
        started = true
        await load(first)
    }

    func more() async {
        guard let key = next, !loading else { return }
        await load(key)
    }

    /// Starts again in another order, such as Newest.
    func reorder(_ order: CommentOrder) async {
        items = []
        next = nil
        first = order.key
        await load(order.key)
    }

    func retry() async { await load(next ?? first) }

    /// Shows what the person just wrote at the top, as the service's app does.
    func addMine(_ comment: Comment) {
        items = [comment] + items
    }

    private func load(_ key: String) async {
        loading = true
        failed = false
        defer { loading = false }
        guard let page = (try? await Services.engine.comments.page(key: key)) ?? nil else {
            failed = true
            return
        }
        if let count = page.countText { countText = count }
        if !page.orders.isEmpty { orders = page.orders }
        if let key = page.writeKey { writeKey = key }
        let known = Set(items.map { $0.id })
        items += page.comments.filter { !known.contains($0.id) }
        next = page.next
    }
}

/// The comments, folded: how many, and the first one, opening the whole list on a tap.
struct CommentsTeaser: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @ObservedObject var list: CommentListModel
    let onOpen: () -> Void

    var body: some View {
        Button(action: onOpen) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Text("Comments").font(TextStyle.title).foregroundStyle(colors.text)
                    if let count = list.countText {
                        Text(count.components(separatedBy: " ").first ?? count).font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                }
                // The first comment with no blocked word in it.
                if let first = list.items.first(where: { !$0.hasBlockedWord(prefs.current.blockedWords) }) {
                    HStack(spacing: 10) {
                        Avatarish(name: first.author, picture: first.authorPicture, size: 24)
                        Text(first.text).font(TextStyle.caption).foregroundStyle(colors.text).lineLimit(2).multilineTextAlignment(.leading)
                    }
                } else if list.loading {
                    Shimmer().frame(height: 24).clipShape(Capsule())
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }
}

/// A round picture of a person, with their first letter while it loads.
struct Avatarish: View {
    let name: String
    let picture: String?
    let size: CGFloat

    var body: some View {
        ZStack {
            Initial(name: name.hasPrefix("@") ? String(name.dropFirst()) : name)
            RemotePicture(url: picture.flatMap { URL(string: $0) }, points: size)
                .clipShape(Circle())
        }
        .frame(width: size, height: size)
    }
}

/// A video's comments in a sheet: their count, an order to pick, and replies that open in place.
struct CommentsSheet: View {
    @Environment(\.colors) private var colors
    @ObservedObject var list: CommentListModel

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        CommentsBody(list: list)
            .environment(\.closeComments, { dismiss() })
            .padding(.top, 20)
            .background(colors.surface)
            .presentationDetents([.medium, .large])
            .presentationBackground(colors.surface)
    }
}

/// A short's comments, as the service's app shows them: a panel over the lower two thirds with nothing
/// dimmed behind it, so the short goes on playing, shrunk into the room above; a tap on the short or the
/// cross puts them away.
struct ShortCommentsSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var list: CommentListModel
    /// The panel's height, the share of the screen in `shortCommentsShare`.
    let height: CGFloat

    var body: some View {
        CommentsBody(list: list, onClose: { dismiss() })
            .environment(\.closeComments, { dismiss() })
            .padding(.top, 14)
            .background(colors.surface)
            .presentationDetents([.height(height)])
            .presentationBackgroundInteraction(.enabled(upThrough: .height(height)))
            .presentationDragIndicator(.visible)
            .presentationBackground(colors.surface)
    }
}

/// How much of the screen a short's comments take, as on Android.
let shortCommentsShare: CGFloat = 0.66

/// The key window's height, for laying a short out above its comments.
@MainActor func windowHeight() -> CGFloat {
    UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.bounds.height ?? 0
}

/// The key window's width, or 0 before there is one.
@MainActor func windowWidth() -> CGFloat {
    UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.bounds.width ?? 0
}

/// The comments themselves: their count, the orders the service offers (Top and Newest), a field to
/// find comments by their words, a box to write one when signed in, and the list, read page after page as it scrolls. In a sheet over
/// short videos; on a video's page, in the page under the video, with a cross that puts them away.
struct CommentsBody: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @ObservedObject var list: CommentListModel
    /// Puts the comments away; nil in a sheet, which is pulled down instead.
    var onClose: (() -> Void)? = nil
    @State private var order: String?
    @State private var finding = ""

    var body: some View {
        let words = finding.trimmingCharacters(in: .whitespaces)
        // Comments with a blocked word are left out, as videos with one are from feeds.
        let shown = list.items
            .filter { !$0.hasBlockedWord(prefs.current.blockedWords) }
            .filter { words.isEmpty || $0.text.localizedCaseInsensitiveContains(words) || $0.author.localizedCaseInsensitiveContains(words) }
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
                if let onClose { IconButton(.close, label: "Close the comments", action: onClose) }
            }
            .padding(.leading, 20)
            .padding(.trailing, 8)
            .frame(minHeight: 44)
            if !list.orders.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(list.orders, id: \.title) { each in
                            Chip(label: each.title, selected: (order ?? list.orders.first?.title) == each.title) {
                                order = each.title
                                Task { await list.reorder(each) }
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .padding(.vertical, 10)
            }
            // Finding comments by their words, among those read so far.
            HStack(spacing: 8) {
                LineIcon(.search, size: 16).foregroundStyle(colors.muted)
                TextField("", text: $finding, prompt: Text("Find in comments").foregroundStyle(colors.faint))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            }
            .padding(.horizontal, 14)
            .frame(height: 40)
            .background(colors.raised, in: Capsule())
            .padding(.horizontal, 20)
            WriteBox(list: list)
                .padding(.horizontal, 20)
                .padding(.top, 10)
            // The first comments come in above the loading row, which the list would keep in place, opening
            // part way down; once they are in, and on a new order, it starts from the very top.
            ScrollViewReader { scroller in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    Color.clear.frame(height: 0).id(Self.top)
                    ForEach(shown, id: \.id) { comment in CommentRowView(comment: comment) }
                    Group {
                        if list.failed {
                            ProblemView { Task { await list.retry() } }
                        } else if list.loading || list.hasMore {
                            CommentSkeleton()
                        } else if list.items.isEmpty {
                            Text("No comments yet.").font(TextStyle.caption).foregroundStyle(colors.muted)
                        } else if shown.isEmpty {
                            Text("No comment read so far has those words.").font(TextStyle.caption).foregroundStyle(colors.muted)
                        }
                    }
                    .task(id: list.items.count) { if list.hasMore && !list.failed { await list.more() } }
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .defaultScrollAnchor(.top)
            .scrollDismissesKeyboard(.immediately)
            .onChange(of: "\(list.items.isEmpty)|\(order ?? "")") { _, _ in
                guard !list.items.isEmpty else { return }
                scroller.scrollTo(Self.top, anchor: .top)
            }
            }
        }
        .task { await list.start() }
    }

    /// "5,205 Comments" once the count is in, as the service's page heads them.
    private var title: String {
        guard let count = list.countText?.components(separatedBy: " ").first, !count.isEmpty else { return "Comments" }
        return count == "1" ? "1 Comment" : "\(count) Comments"
    }

    private static let top = "comments-top"
}

/// One comment, laid out as on the service's own page: the round picture on the left and, beside it, who
/// pinned it, who wrote it and when, the words, and a row of its thumbs and, signed in, Reply to answer
/// it. Under that, a toggle for its replies, joined to the picture by a thread line, and the replies
/// themselves, which open in place.
struct CommentRowView: View {
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    let comment: Comment
    /// A reply in a thread, with a smaller picture.
    var isReply = false
    @State private var open = false
    @State private var replying = false
    /// Replies the person posted here, shown under the comment before the service lists them.
    @State private var sentReplies: [Comment] = []
    @State private var whole = false
    @State private var replies: CommentListModel?
    /// True for a moment after the words were copied, while "Copied" shows under them.
    @State private var copied = false
    /// Someone not signed in tapped the thumb: the way to sign in shows under the comment.
    @State private var askingSignIn = false
    /// Why a like didn't go through, said under the comment for a moment.
    @State private var likeProblem: String?

    /// The picture's size: smaller for a reply, as in the service's threads.
    private var pictureSize: CGFloat { isReply ? 24 : 32 }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Avatarish(name: comment.author, picture: comment.authorPicture, size: pictureSize)
            VStack(alignment: .leading, spacing: 8) {
                // The channel pinned it to the top, as the service says so.
                if let pinned = comment.pinned {
                    HStack(spacing: 4) {
                        LineIcon(.pin, size: 12)
                        Text(pinned).font(TextStyle.caption).lineLimit(1)
                    }
                    .foregroundStyle(colors.muted)
                }
                byline
                // A tap shows all of it; holding it copies its words.
                Text(linked(comment.text, accent: colors.accent))
                    .font(TextStyle.body)
                    .lineSpacing(2)
                    .foregroundStyle(colors.text)
                    .lineLimit(whole ? nil : 5)
                    .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { whole.toggle() } }
                    .onLongPressGesture {
                        UIPasteboard.general.string = comment.text
                        copied = true
                    }
                if copied {
                    Text("Copied").font(TextStyle.caption).foregroundStyle(colors.accent)
                }
                HStack(spacing: 16) {
                    CommentLikeButton(comment: comment, onSignInAsked: { askingSignIn.toggle() }, onFailed: { likeProblem = $0 })
                    CommentDislikeButton(comment: comment, onSignInAsked: { askingSignIn.toggle() }, onFailed: { likeProblem = $0 })
                    if comment.replyKey != nil {
                        Button("Reply") { replying.toggle() }
                            .font(Typeface.sans(12, weight: 600))
                            .foregroundStyle(colors.text)
                    }
                    // The channel's own heart.
                    if comment.hearted {
                        LineIcon(.heartFilled, size: 15)
                            .foregroundStyle(colors.accent)
                            .accessibilityLabel("Hearted by the channel")
                    }
                }
                if let likeProblem {
                    Text(likeProblem).font(TextStyle.caption).foregroundStyle(colors.accent)
                }
                if askingSignIn { SignInToLike() }
                if replying, let key = comment.replyKey {
                    WriteField(hint: "Add a reply…", picture: account.account?.picture) { text in
                        let posted = ((try? await Services.engine.comments.reply(replyKey: key, text: text))?.boolValue) ?? false
                        if !posted { Diagnostics.shared.warn(area: "comments", text: "a reply couldn't be posted") }
                        if posted {
                            replying = false
                            sentReplies.append(mineComment(account.account, text))
                        }
                        return posted
                    }
                }
                ForEach(sentReplies, id: \.id) { reply in CommentRowView(comment: reply, isReply: true) }
                if let count = comment.replies, let key = comment.repliesKey {
                    repliesToggle(count: count, key: key)
                }
                if open, let thread = replies {
                    RepliesView(list: thread)
                }
            }
        }
        // The thread line, from under the picture down and round into the replies toggle.
        .backgroundPreferenceValue(RepliesToggleKey.self) { toggle in
            GeometryReader { box in
                if let toggle {
                    let bounds = box[toggle]
                    ThreadLine(start: CGPoint(x: pictureSize / 2, y: pictureSize + 4), end: CGPoint(x: bounds.minX, y: bounds.midY))
                        .stroke(colors.muted.opacity(0.3), style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
        // Each row's line goes to its own toggle, never to a reply's.
        .transformPreference(RepliesToggleKey.self) { $0 = nil }
        .task(id: copied) {
            guard copied else { return }
            try? await Task.sleep(for: .seconds(1.5))
            if !Task.isCancelled { copied = false }
        }
        .task(id: likeProblem) {
            guard likeProblem != nil else { return }
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { likeProblem = nil }
        }
    }

    /// Who wrote it, on a grey capsule when it is the video's own channel and ticked when verified, then when.
    private var byline: some View {
        HStack(spacing: 6) {
            HStack(spacing: 3) {
                Text(comment.author).font(TextStyle.label).lineLimit(1)
                if comment.verified { LineIcon(.check, size: 11) }
            }
            .foregroundStyle(colors.text)
            .padding(.horizontal, comment.byCreator ? 6 : 0)
            .padding(.vertical, comment.byCreator ? 2 : 0)
            .background(comment.byCreator ? colors.raised : Color.clear, in: Capsule())
            if let published = comment.published {
                Text(published).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1).layoutPriority(1)
            }
            Spacer(minLength: 0)
            Menu {
                Button("Copy comment") { UIPasteboard.general.string = comment.text }
            } label: {
                LineIcon(.dots, size: 16).foregroundStyle(colors.muted).frame(width: 28, height: 20).contentShape(Rectangle())
            }
            .accessibilityLabel("More for this comment")
        }
    }

    /// "14 replies" with a chevron down, or "Hide replies" with one up while they show; the thread line ends at
    /// its chevron.
    private func repliesToggle(count: String, key: String) -> some View {
        Button {
            open.toggle()
            if replies == nil { replies = CommentListModel(first: key) }
        } label: {
            HStack(spacing: 6) {
                LineIcon(open ? .up : .down, size: 16)
                Text(open ? "Hide replies" : count == "1" ? "1 reply" : "\(count) replies").font(TextStyle.label)
            }
            .foregroundStyle(colors.accent)
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .anchorPreference(key: RepliesToggleKey.self, value: .bounds) { $0 }
    }
}

/// Where a comment's replies toggle is, for the thread line drawn to it.
private struct RepliesToggleKey: PreferenceKey {
    static let defaultValue: Anchor<CGRect>? = nil

    static func reduce(value: inout Anchor<CGRect>?, nextValue: () -> Anchor<CGRect>?) {
        value = value ?? nextValue()
    }
}

/// The service's thread line: straight down from under a comment's picture, then round to the right
/// into its replies toggle.
private struct ThreadLine: Shape {
    let start: CGPoint
    let end: CGPoint
    /// How round the turn into the toggle is.
    static let radius: CGFloat = 12

    func path(in rect: CGRect) -> Path {
        var path = Path()
        guard end.y > start.y, end.x > start.x else { return path }
        path.move(to: start)
        path.addArc(tangent1End: CGPoint(x: start.x, y: end.y), tangent2End: end, radius: min(Self.radius, end.y - start.y, end.x - start.x))
        path.addLine(to: end)
        return path
    }
}

/// What the person liked and unliked on comments while the app is open, by comment, over what the page
/// said when it was read: a row scrolled away and back, or the comments opened again, keeps the like.
@MainActor
final class CommentLikes: ObservableObject {
    static let shared = CommentLikes()
    @Published var liked: [String: Bool] = [:]
    /// The same for dislikes; liking a comment takes a dislike back, and the other way about, as on the service.
    @Published var disliked: [String: Bool] = [:]
}

/// A comment's thumb and its likes. Signed in, a tap likes it at once, the thumb filling and the count
/// going up by one, and tells the account; a second tap takes the like back. Should the service not take
/// it, the like goes back to how it was and `onFailed` hears why. Not signed in, a tap asks to sign in.
private struct CommentLikeButton: View {
    @EnvironmentObject private var account: AccountModel
    @ObservedObject private var likes = CommentLikes.shared
    @Environment(\.colors) private var colors
    let comment: Comment
    let onSignInAsked: () -> Void
    let onFailed: (String) -> Void
    @State private var sending = false

    var body: some View {
        let liked = likes.liked[comment.id] ?? comment.liked
        // Signed in, only a comment the service gave the keys for can be liked, which a comment just posted can't yet.
        let canTap = account.account == nil || (liked ? comment.unlikeKey : comment.likeKey) != nil
        Button {
            guard account.account != nil else { return onSignInAsked() }
            let now = !liked
            likes.liked[comment.id] = now
            if now { likes.disliked[comment.id] = false }
            sending = true
            Task { @MainActor in
                let done = ((try? await Services.engine.comments.like(comment: comment, liked: now))?.boolValue) ?? false
                sending = false
                if !done {
                    likes.liked[comment.id] = !now
                    onFailed(now ? "Your like couldn't be sent. Try again." : "Your like couldn't be taken back. Try again.")
                }
            }
        } label: {
            HStack(spacing: 4) {
                LineIcon(liked ? .thumbUpFilled : .thumbUp, size: 15)
                if let shown = comment.likesShown(mine: liked) { Text(shown).font(TextStyle.caption) }
            }
            .foregroundStyle(liked ? colors.accent : colors.muted)
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .allowsHitTesting(canTap && !sending)
        .accessibilityLabel(liked ? "Unlike" : "Like")
    }
}

/// A comment's thumb down: the same as its thumb up, with no count, as the service shows none.
private struct CommentDislikeButton: View {
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @ObservedObject private var likes = CommentLikes.shared
    @State private var sending = false
    let comment: Comment
    let onSignInAsked: () -> Void
    let onFailed: (String) -> Void

    var body: some View {
        let disliked = likes.disliked[comment.id] ?? comment.disliked
        let canTap = account.account == nil || (disliked ? comment.undislikeKey : comment.dislikeKey) != nil
        Button {
            guard account.account != nil else { return onSignInAsked() }
            let now = !disliked
            likes.disliked[comment.id] = now
            if now { likes.liked[comment.id] = false }
            sending = true
            Task { @MainActor in
                let done = ((try? await Services.engine.comments.dislike(comment: comment, disliked: now))?.boolValue) ?? false
                sending = false
                if !done {
                    likes.disliked[comment.id] = !now
                    onFailed(now ? "Your dislike couldn't be sent. Try again." : "Your dislike couldn't be taken back. Try again.")
                }
            }
        } label: {
            LineIcon(disliked ? .thumbDownFilled : .thumbDown, size: 15)
                .foregroundStyle(disliked ? colors.accent : colors.muted)
                .padding(.vertical, 4)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .allowsHitTesting(canTap && !sending)
        .accessibilityLabel(disliked ? "Take back your dislike" : "Dislike")
    }
}

/// Said under a comment when someone not signed in tapped its thumb, with the way to sign in: the
/// comments' sheet goes away and the player steps down, so the sign-in page shows.
private struct SignInToLike: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.closeComments) private var closeComments

    var body: some View {
        HStack(spacing: 10) {
            Text("Sign in to like comments").font(TextStyle.caption).foregroundStyle(colors.muted)
            Button("Sign in") {
                closeComments?()
                sheet.minimize()
                open(.signIn)
            }
            .font(TextStyle.label)
            .foregroundStyle(colors.accent)
        }
    }
}

private struct CloseCommentsKey: EnvironmentKey {
    static let defaultValue: (() -> Void)? = nil
}

extension EnvironmentValues {
    /// Puts away the sheet the comments are in, where they are in one, before going elsewhere.
    var closeComments: (() -> Void)? {
        get { self[CloseCommentsKey.self] }
        set { self[CloseCommentsKey.self] = newValue }
    }
}

/// Where the signed-in person writes a comment, with the picture of their account, as the service's
/// app has it over the comments; for someone not signed in, the way to sign in.
private struct WriteBox: View {
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @ObservedObject var list: CommentListModel
    @State private var problem: String?

    var body: some View {
        if account.account == nil {
            Text("Sign in under Library, Account, to write comments.")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
        } else if let key = list.writeKey {
            VStack(alignment: .leading, spacing: 4) {
                WriteField(hint: "Add a comment…", picture: account.account?.picture) { text in
                    let posted = ((try? await Services.engine.comments.write(writeKey: key, text: text))?.boolValue) ?? false
                    if posted { list.addMine(mineComment(account.account, text)) }
                    problem = posted ? nil : "Your comment couldn't be posted. Try again."
                    if !posted { Diagnostics.shared.warn(area: "comments", text: "a comment couldn't be posted") }
                    return posted
                }
                if let problem {
                    Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
                }
            }
        }
    }
}

/// A comment the person just posted, shown before the service lists it.
@MainActor private func mineComment(_ account: Account?, _ text: String) -> Comment {
    Comment(
        id: "mine-\(UUID().uuidString)", author: account?.handle ?? account?.name ?? "You", authorPicture: account?.picture,
        authorChannelId: nil, text: text, published: "Just now", likes: nil, replies: nil, repliesKey: nil,
        byCreator: false, verified: false, pinned: nil, hearted: false, replyKey: nil,
        liked: false, likesWithMine: nil, likeKey: nil, unlikeKey: nil, disliked: false, dislikeKey: nil, undislikeKey: nil
    )
}

/// A field to write in, with the person's picture and a send arrow that shows while there are words.
/// `onSend` posts the words and says whether they went up; then the field empties.
private struct WriteField: View {
    @Environment(\.colors) private var colors
    let hint: String
    let picture: String?
    let onSend: (String) async -> Bool
    @State private var text = ""
    @State private var sending = false

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            Avatarish(name: "You", picture: picture, size: 30)
            TextField("", text: $text, prompt: Text(hint).foregroundStyle(colors.faint), axis: .vertical)
                .lineLimit(1...5)
                .font(TextStyle.body)
                .foregroundStyle(colors.text)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
            if !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                if sending {
                    LogoLoader(size: 22).frame(width: 44, height: 44)
                } else {
                    IconButton(.forward, label: "Post", tint: colors.accent) {
                        sending = true
                        let words = text.trimmingCharacters(in: .whitespacesAndNewlines)
                        Task { @MainActor in
                            let posted = await onSend(words)
                            sending = false
                            if posted { text = "" }
                        }
                    }
                }
            }
        }
    }
}

extension Comment {
    /// True when the comment's words or its author's name hold one of `words`, as blocked words in Settings.
    func hasBlockedWord(_ words: [String]) -> Bool {
        words.contains { word in
            !word.trimmingCharacters(in: .whitespaces).isEmpty
                && (text.localizedCaseInsensitiveContains(word) || author.localizedCaseInsensitiveContains(word))
        }
    }
}

/// The replies under one comment, a page at a time.
struct RepliesView: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @ObservedObject var list: CommentListModel

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ForEach(list.items.filter { !$0.hasBlockedWord(prefs.current.blockedWords) }, id: \.id) { reply in CommentRowView(comment: reply, isReply: true) }
            if list.loading { CommentSkeleton() }
            if list.hasMore && !list.loading {
                Button("More replies") { Task { await list.more() } }
                    .font(TextStyle.label)
                    .foregroundStyle(colors.accent)
            }
        }
        .task { await list.start() }
    }
}

/// The whole description, with the video's numbers above it. The words can be
/// selected and copied; times in them jump the video there and links open.
struct DescriptionSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    let page: VideoPage
    let likes: String?
    /// How many disliked, as the open project estimates it, when that is shown.
    var dislikes: String? = nil

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 16) {
                Text(shownTitle("\(page.id)", page.title, prefs.current)).font(TextStyle.heading).foregroundStyle(colors.text)
                HStack {
                    // No likes or views while Focus hides counts.
                    if !Focus.countsHidden {
                        stat(likes ?? "–", "Likes")
                        if let dislikes { stat(dislikes, "Dislikes") }
                        stat(page.viewsText?.components(separatedBy: " ").first ?? "–", "Views")
                    }
                    stat((page.dateText ?? page.relativeDateText).map { $0.replacingOccurrences(of: "Premiered ", with: "").replacingOccurrences(of: "Streamed live on ", with: "") } ?? "–", "Published")
                }
                Text(linked(page.description_, accent: colors.accent))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .textSelection(.enabled)
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            }
            .padding(20)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
            Text(label).font(TextStyle.caption).foregroundStyle(colors.muted)
        }
        .frame(maxWidth: .infinity)
    }
}

/// How many liked a video: the service's own count when it gives one, and the open project's estimate only when it
/// gives none, as that estimate lags behind and showed a fresh video with 0 likes. With neither, nothing: the
/// service's text then is only the button's name, "Like", which read "Like likes" beside the views.
func shownLikes(_ likesText: String?, _ votes: Votes?) -> String? {
    if let text = likesText, text.contains(where: \.isNumber) { return text }
    return votes.map { CommunityKt.compactCount(count: $0.likes) }
}

/// Everything said in the video, line by line with its time, in the captions' language: searchable,
/// and a tap on a line plays from there.
struct TranscriptSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    let id: String
    let onTime: (Int64) -> Void
    /// Nil while they are read; empty when the video has none.
    @State private var lines: [CaptionLine]?
    @State private var typed = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Transcript").font(TextStyle.heading).foregroundStyle(colors.text)
            HStack(spacing: 10) {
                LineIcon(.search, size: 18).foregroundStyle(colors.muted)
                TextField("", text: $typed, prompt: Text("Find words in the video").foregroundStyle(colors.faint))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            }
            .padding(.horizontal, 14)
            .frame(height: 44)
            .background(colors.raised, in: Capsule())
            if let all = lines {
                if all.isEmpty {
                    EmptyStateView(glyph: .lyrics, title: "No transcript", help: "This video has no captions to read from.")
                } else {
                    let words = typed.trimmingCharacters(in: .whitespaces)
                    let shown = words.isEmpty ? all : all.filter { $0.text.localizedCaseInsensitiveContains(words) }
                    FitScroll {
                        LazyVStack(alignment: .leading, spacing: 4) {
                            ForEach(Array(shown.enumerated()), id: \.offset) { _, line in
                                Button { onTime(line.startMs) } label: {
                                    HStack(alignment: .top, spacing: 12) {
                                        Text(durationText(line.startMs / 1000))
                                            .font(TextStyle.label)
                                            .foregroundStyle(colors.accent)
                                            .frame(width: 56, alignment: .leading)
                                        Text(line.text)
                                            .font(TextStyle.body)
                                            .foregroundStyle(colors.text)
                                            .multilineTextAlignment(.leading)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                    }
                                    .padding(.vertical, 6)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.bottom, 24)
                    }
                    .scrollDismissesKeyboard(.immediately)
                }
            } else {
                RowsSkeleton(rows: 6)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task(id: id) {
            let language = prefs.current.captionLanguage ?? phoneLanguage
            let found = await captionLines(id: id, language: language)
            if !Task.isCancelled { lines = found }
        }
    }
}

/// How to download a video: the best it comes in, a smaller size, or the
/// sound alone. It stays inside the app and plays from Offline with no connection.
/// A comment still on its way: a round picture and two lines, shimmering.
struct CommentSkeleton: View {
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Shimmer().frame(width: 32, height: 32).clipShape(Circle())
            GeometryReader { box in
                VStack(alignment: .leading, spacing: 6) {
                    Shimmer().frame(width: box.size.width * 0.4, height: 12).clipShape(Capsule())
                    Shimmer().frame(width: box.size.width * 0.9, height: 14).clipShape(Capsule())
                }
            }
            .frame(height: 32)
        }
        .accessibilityLabel("Loading comments")
    }
}

struct DownloadSheet: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let video: ItemVideo
    /// The heights this video really comes in, with their sizes, looked up as the sheet opens;
    /// nil while looking, empty when they couldn't be found, when the usual list stands in.
    @State private var choices: [DownloadChoice]?
    /// The video's stream of one address, read for the pictures taller than its files go, with how long it is.
    @State private var stream: (manifest: URL, userAgent: String, seconds: Double, variants: [HLSVariant])?

    /// What a download already there is up to, as Android says it.
    static func status(_ item: DownloadItem) -> String {
        let percent = Int(item.progress * 100)
        switch item.state {
        case DownloadState.done: return "Downloaded"
        case DownloadState.failed: return item.problem ?? "The download stopped"
        case DownloadState.paused: return "Paused at \(percent)%"
        default: return "Downloading, \(percent)%"
        }
    }

    var body: some View {
        let id = "\(video.id)"
        VStack(alignment: .leading, spacing: 0) {
            Text("Download").font(TextStyle.heading).foregroundStyle(colors.text).padding(EdgeInsets(top: 20, leading: 20, bottom: 2, trailing: 20))
            Text(downloads.item(id) == nil && choices == nil ? "Looking up the sizes this video comes in…" : "Kept inside Blazix, to watch with no connection.")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
                .padding(.horizontal, 20)
                .padding(.bottom, 8)
            if let existing = downloads.item(id) {
                HStack {
                    Text(Self.status(existing)).font(TextStyle.title).foregroundStyle(colors.text)
                    Spacer()
                    Button("Remove") {
                        downloads.downloads.remove(id: existing.id)
                        dismiss()
                    }
                    .font(TextStyle.label)
                    .foregroundStyle(colors.accent)
                }
                .padding(20)
            } else {
                ForEach(Array(kinds.enumerated()), id: \.offset) { _, kind in
                    Button {
                        if let variant = kind.variant, let stream {
                            // Taller than the files go: the stream's variant, kept whole as a package.
                            HLSDownloads.shared.download(video, variant: variant, manifest: stream.manifest, userAgent: stream.userAgent, seconds: stream.seconds)
                        } else {
                            downloads.downloads.add(video: video, maxHeight: kind.maxHeight, audioOnly: kind.audioOnly)
                        }
                        dismiss()
                    } label: {
                        HStack(spacing: 14) {
                            LineIcon(.offline, size: 20).foregroundStyle(colors.accent)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(kind.title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                                if let help = kind.help {
                                    Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
                                }
                            }
                            Spacer()
                        }
                        .padding(.horizontal, 20)
                        .padding(.vertical, 12)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            Spacer(minLength: 0)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task(id: id) {
            guard choices == nil else { return }
            if downloads.item(id) != nil {
                choices = []
                return
            }
            let found = ((try? await downloads.downloads.choices(id: id)) ?? nil) ?? []
            if !Task.isCancelled { choices = found }
            // The stream of one address comes in taller pictures, 1440p and 4K among them.
            let resolved = (try? await Services.engine.resolveStreaming(link: id, wish: Services.downloadWish)) ?? nil
            guard let playable = resolved as? ResolutionPlayable, let address = playable.info.hlsManifestUrl, let manifest = URL(string: address),
                  let master = await HLSMaster.load(manifest, userAgent: playable.userAgent), !Task.isCancelled else { return }
            stream = (manifest, playable.userAgent, Double(playable.info.lengthSeconds), master.variants)
        }
    }

    /// One way to download: a height (0 for the best) or the sound alone.
    private struct Kind {
        let title: String
        let help: String?
        let maxHeight: Int32
        var audioOnly = false
        /// The stream's variant to keep whole, for a picture taller than the files go.
        var variant: HLSVariant? = nil
    }

    /// The stream's heights taller than any the files come in, each with its size from how many bits a second it takes.
    private var taller: [Kind] {
        guard let stream else { return [] }
        let top = (choices ?? []).filter { !$0.audioOnly }.map { Int($0.height) }.max() ?? 1080
        return HLSMaster.heights(stream.variants).filter { $0 > top }.compactMap { height in
            guard let variant = HLSMaster.variant(for: height, in: stream.variants) else { return nil }
            let size = sizeText(Int64(Double(variant.bandwidth) * max(stream.seconds, 1) / 8))
            let help = [qualityName(height), "about \(size)", HLSMaster.mayStutter(variant) ? "May not play smoothly on this phone" : nil].compactMap { $0 }.joined(separator: " · ")
            return Kind(title: "\(height)p", help: help, maxHeight: Int32(height), variant: variant)
        }
    }

    /// The heights the video really comes in, tallest first, each with its size, then the sound alone;
    /// the usual list while they are looked up, or when they can't be found.
    private var kinds: [Kind] {
        let best = prefs.current.downloadQuality.maxHeight?.int32Value
        guard let found = choices, !found.isEmpty else {
            let usual = [
                Kind(title: best.map { "\($0)p" } ?? "Best available", help: best == nil ? "The highest quality this device plays" : "From your download settings", maxHeight: best ?? 0),
                Kind(title: "1080p", help: "Full HD", maxHeight: 1080),
                Kind(title: "720p", help: "HD, smaller", maxHeight: 720),
                Kind(title: "480p", help: "Smaller still", maxHeight: 480),
                Kind(title: "360p", help: "The smallest picture", maxHeight: 360),
                Kind(title: "Sound only", help: "For listening, the smallest of all", maxHeight: 0, audioOnly: true),
            ]
            var seen = Set<String>()
            return usual.filter { seen.insert($0.title).inserted }
        }
        return taller + found.map { (choice: DownloadChoice) -> Kind in
            let size = choice.bytes.map { sizeText($0.int64Value) }
            if choice.audioOnly {
                return Kind(title: "Sound only", help: (["For listening"] + [size].compactMap { $0 }).joined(separator: " · "), maxHeight: 0, audioOnly: true)
            }
            let yours: String? = choice.height == best ? "Your download setting" : nil
            let help = [qualityName(Int(choice.height)), size, yours].compactMap { $0 }.joined(separator: " · ")
            return Kind(title: "\(choice.height)p", help: help.isEmpty ? nil : help, maxHeight: choice.height)
        }
    }
}

/// The player's own settings for what is playing now: quality, speed, captions, the sound's language,
/// repeat, the sleep timer, autoplay and stats for nerds, laid out as on Android: rows that open their
/// choices in place, with a way back.
struct PlayerSettingsSheet: View {
    /// Where the video is, ticking as it plays, for what this shows of the time.
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss

    private enum Page { case main, quality, speed, captions, audio, sleep, loop, stats }

    /// Whether VLC is on the phone, to open the video in.
    private static var vlcInstalled: Bool {
        URL(string: "vlc-x-callback://").map { UIApplication.shared.canOpenURL($0) } ?? false
    }

    /// Hands the stream's address to VLC, which plays it itself.
    private static func openInVLC(_ address: URL) {
        // The address goes whole as one value, its own ?, & and = encoded.
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=?+#")
        guard let value = address.absoluteString.addingPercentEncoding(withAllowedCharacters: allowed),
              let url = URL(string: "vlc-x-callback://x-callback-url/stream?url=\(value)") else { return }
        // Only that it was handed over, never the address, which names the video.
        Diagnostics.shared.info(area: "player", text: "the video was handed to VLC")
        UIApplication.shared.open(url)
    }
    @State private var page: Page = .main
    /// The video's own caption tracks, written ones first, for choosing a language.
    @State private var tracks: [CaptionTrack] = []
    /// Whether a moment's note is being written, and the second being marked, in milliseconds.
    @State private var marking = false
    @State private var markingAt: Int64 = 0

    private let timers: [SleepTimer] = [.off, SleepTimer(minutes: 15), SleepTimer(minutes: 30), SleepTimer(minutes: 45), SleepTimer(minutes: 60), SleepTimer(minutes: nil, atEnd: true)]

    var body: some View {
        let language = sheet.captionsLanguage(prefs.current)
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                switch page {
                case .main:
                    choiceRow(.quality, "Quality", value: playback.qualityPicked ? (playback.quality.map { playback.qualityLabels[$0] ?? "\($0)p" } ?? "…") : "Auto · \(playback.quality.map { "\($0)p" } ?? "…")") { page = .quality }
                    choiceRow(.speed, "Speed", value: prefs.current.autoSpeed ? "Auto · \(speedShort(playback.speed))" : speedText(playback.speed)) { page = .speed }
                    choiceRow(.captions, "Captions", value: !sheet.captions ? "Off" : tracks.first { $0.languageCode == language }?.name ?? "On") { page = .captions }
                    // Dubbed videos come with their sound in more than one language.
                    if playback.audioTracks.count > 1 {
                        choiceRow(.volume, "Audio", value: playback.audioTracks.first { $0.id == playback.audioTrack }?.name ?? "Auto") { page = .audio }
                    }
                    switchRow(.music, "Sound only", help: "Saves data and battery: no picture until you turn it off", isOn: $sheet.soundOnly)
                    switchRow(.loopOne, "Repeat", help: "Play this video again when it ends", isOn: Binding(get: { sheet.looping }, set: { on in
                        sheet.looping = on
                        playback.setLooping(on)
                    }))
                    choiceRow(.timer, "Sleep timer", value: sheet.sleep.label) { page = .sleep }
                    choiceRow(.tv, "Watch together", help: "With friends, at the same moment") {
                        dismiss()
                        Task { @MainActor in
                            // Once this sheet has gone, so the room's can open.
                            try? await Task.sleep(for: .milliseconds(400))
                            TogetherModel.shared.open()
                        }
                    }
                    // The picture the video shows now, without the controls, kept in the phone's photos; with
                    // the sound only there is no picture to take.
                    if !sheet.soundOnly {
                        choiceRow(.importFile, "Save this frame", help: "To your photos") {
                            let title = sheet.video?.title ?? ""
                            let local = playback.local
                            dismiss()
                            Task { @MainActor in
                                // Once the sheet has gone.
                                try? await Task.sleep(for: .milliseconds(350))
                                await FrameSaver.save(from: local, title: title)
                            }
                        }
                    }
                    // Big buttons and the sound only, for listening on the move.
                    choiceRow(.touch, "On-the-go mode", help: "Big buttons, sound only") {
                        sheet.onTheGo = true
                        dismiss()
                    }
                    // As in the service's app: full screen with every touch ignored until unlocked.
                    choiceRow(.lock, "Lock the screen", help: sheet.fullscreen ? nil : "Goes full screen") {
                        sheet.fullscreen = true
                        sheet.locked = true
                        dismiss()
                    }
                    if !playback.live && playback.duration > 0 {
                        choiceRow(.star, "Mark this moment", value: clock(Int64(playback.position * 1000))) {
                            markingAt = Int64(playback.position * 1000)
                            marking = true
                        }
                    }
                    if !playback.live && playback.duration > 0 {
                        choiceRow(.loop, "Loop a part", value: loopText) { page = .loop }
                    }
                    switchRow(.next, "Autoplay", help: "Play the next video when this one ends", isOn: Binding(get: { prefs.current.autoplay }, set: { on in
                        prefs.update { $0.with(autoplay: on) }
                    }))
                    // Some channels' marked parts are worth watching: skipping can be turned off for them alone.
                    if let channel = sheet.video?.item?.channelId, prefs.current.skipSponsors {
                        switchRow(
                            .skip,
                            "Skip marked parts on this channel",
                            help: "Sponsors and the other parts chosen in Settings, for \(sheet.video?.channel ?? "this channel")",
                            isOn: Binding(get: { !prefs.current.sponsorOffChannels.contains(channel) }, set: { on in
                                prefs.update { now in
                                    let others = now.sponsorOffChannels.filter { $0 != channel }
                                    return now.with(sponsorOffChannels: on ? others : others + [channel])
                                }
                            })
                        )
                    }
                    // Another player for the same video, when VLC is on the phone.
                    if playback.onTv == nil, Self.vlcInstalled, let address = playback.local.outsideAddress() {
                        choiceRow(.exportFile, "Open in VLC", help: "Another player on this iPhone") {
                            dismiss()
                            Self.openInVLC(address)
                        }
                    }
                    choiceRow(.chart, "Stats for nerds") { page = .stats }
                case .quality:
                    header("Quality")
                        // A downloaded video opened with no connection finds its other qualities now, if it can.
                        .onAppear { playback.lookOnline() }
                    pick("Auto", help: "Follows your settings for Wi-Fi and mobile data", chosen: !playback.qualityPicked) { playback.setQuality(nil) }
                    ForEach(playback.qualities, id: \.self) { height in
                        // A quality this iPhone may not keep up with says so, as on Android; the downloaded copy says so
                        // too: picked, it plays from the phone again, the others stream.
                        let kept = height == playback.downloadedHeight
                        let help = [kept ? "Downloaded" : nil, qualityName(height), kept ? nil : playback.qualityNotes[height]].compactMap { $0 }.joined(separator: " · ")
                        pick(playback.qualityLabels[height] ?? "\(height)p", help: help.isEmpty ? nil : help, chosen: playback.qualityPicked && playback.quality == height) { playback.setQuality(height) }
                    }
                case .speed:
                    header("Speed")
                    let channel = sheet.video?.item?.channelId
                    let speeds = prefs.current.channelSpeeds
                    SpeedControl(speed: playback.speed) { speed in
                        playback.setSpeed(speed)
                        // A speed picked by hand takes over from auto speed.
                        if prefs.current.autoSpeed { prefs.update { $0.with(autoSpeed: false) } }
                        // A channel kept at its own speed keeps the one set now.
                        if let channel, speeds[channel] != nil {
                            prefs.update { $0.with(channelSpeeds: $0.channelSpeeds.merging([channel: KotlinFloat(value: speed)]) { $1 }) }
                        }
                    }
                    .padding(.bottom, 4)
                    switchRow(
                        nil,
                        "Auto speed",
                        help: "Faster while they talk slowly, up to 2×, worked out from what's said in the captions",
                        isOn: Binding(get: { prefs.current.autoSpeed }, set: { on in prefs.update { $0.with(autoSpeed: on) } })
                    )
                    if let channel {
                        switchRow(
                            nil,
                            "Always this speed for \(sheet.video?.channel ?? "this channel")",
                            help: "Their videos start at \(speedShort(playback.speed))",
                            isOn: Binding(get: { speeds[channel] != nil }, set: { on in
                                let speed = playback.speed
                                prefs.update { now in
                                    var all = now.channelSpeeds
                                    all[channel] = on ? KotlinFloat(value: speed) : nil
                                    return now.with(channelSpeeds: all)
                                }
                            })
                        )
                    }
                    // As a record played faster or slower; the iPhone's player can't move the pitch on its own, so
                    // it has no slider for the pitch alone.
                    switchRow(
                        nil,
                        "Pitch follows speed",
                        help: "Faster sounds higher and slower lower, like a record",
                        isOn: Binding(get: { prefs.current.pitchFollowsSpeed }, set: { on in prefs.update { $0.with(pitchFollowsSpeed: on) } })
                    )
                    .padding(.bottom, 8)
                case .captions:
                    header("Captions")
                    pick("Off", help: nil, chosen: !sheet.captions) { sheet.captions = false }
                    if tracks.isEmpty {
                        Text("This video has no captions.")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 8)
                    }
                    // The one picked shows on this video and is kept for the next ones.
                    ForEach(Array(tracks.enumerated()), id: \.offset) { _, track in
                        pick(track.name, help: track.isAutoGenerated ? "Made by speech recognition" : nil, chosen: sheet.captions && track.languageCode == language) {
                            sheet.captionLanguage = track.languageCode
                            sheet.captions = true
                            prefs.update { $0.with(captionLanguage: track.languageCode) }
                        }
                    }
                case .audio:
                    header("Audio")
                    ForEach(Array(playback.audioTracks.enumerated()), id: \.offset) { _, track in
                        pick(track.name ?? track.id ?? "", help: nil, chosen: playback.audioTrack == track.id) { playback.setAudioTrack(track.id) }
                    }
                case .sleep:
                    header("Sleep timer")
                    ForEach(Array(timers.enumerated()), id: \.offset) { _, timer in
                        pick(timer.label, help: nil, chosen: sheet.sleep == timer) { sheet.startSleep(timer) }
                    }
                case .loop:
                    header("Loop a part")
                    Text("For practising: the part plays over and over. Set its start, play on to where it should end, then set its end.")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 6)
                    let at = Int64(playback.position * 1000)
                    let from = sheet.loopFromMs
                    pick("Start here", help: "At \(clock(at))" + (from.map { ", instead of \(clock($0))" } ?? ""), chosen: false) {
                        sheet.loopFromMs = at
                        sheet.loopToMs = sheet.loopToMs.flatMap { $0 > at + minLoopMs ? $0 : nil }
                    }
                    if let from, at > from + minLoopMs {
                        pick("End here", help: "At \(clock(at)): loops \(clock(from)) to \(clock(at))", chosen: false) {
                            sheet.loopToMs = min(at, Int64(playback.duration * 1000) - endRoomMs)
                            playback.seek(to: Double(from) / 1000)
                        }
                    } else if from != nil {
                        Text("Play on past the start, then come back here to set the end.")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 8)
                    }
                    switchRow(nil, "Speed up each time", help: "Start slower, and each time round it plays a little faster, up to normal speed", isOn: Binding(get: { sheet.loopSpeedsUp }, set: { on in
                        sheet.loopSpeedsUp = on
                    }))
                    if from != nil {
                        pick("Stop looping", help: nil, chosen: false) {
                            sheet.loopFromMs = nil
                            sheet.loopToMs = nil
                        }
                    }
                case .stats:
                    header("Stats for nerds")
                    // Read again every second while shown, so the buffer and the connection move.
                    TimelineView(.periodic(from: Date(), by: 1)) { _ in
                        let lines = playback.stats()
                        VStack(alignment: .leading, spacing: 0) {
                            if lines.isEmpty {
                                Text("Nothing is playing.")
                                    .font(TextStyle.caption)
                                    .foregroundStyle(colors.muted)
                                    .padding(.horizontal, 20)
                                    .padding(.vertical, 8)
                            }
                            ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                                HStack(alignment: .firstTextBaseline, spacing: 12) {
                                    Text(line.name)
                                        .font(TextStyle.caption)
                                        .foregroundStyle(colors.muted)
                                        .frame(width: 118, alignment: .leading)
                                    Text(line.value)
                                        .font(TextStyle.body)
                                        .foregroundStyle(colors.text)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .padding(.horizontal, 20)
                                .padding(.vertical, 7)
                            }
                        }
                    }
                }
            }
            .padding(.vertical, 12)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task(id: playback.id) {
            guard let id = playback.id else { return tracks = [] }
            let found = await captionTracks(id: id)
            if !Task.isCancelled { tracks = found }
        }
        .nameDialog("Moment at \(clock(markingAt))", isPresented: $marking, initial: "", confirm: "Save", hint: "A note, if you like") { note in
            if let id = playback.id {
                library.store.mark(moment: Moment(
                    videoId: id, title: playback.title ?? "", channelName: playback.channelName,
                    picture: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg", atMs: markingAt,
                    note: note.trimmingCharacters(in: .whitespacesAndNewlines), at: 0
                ))
            }
            dismiss()
        }
    }

    /// The practice loop as its row says it: from and to, from only, or off.
    private var loopText: String {
        switch (sheet.loopFromMs, sheet.loopToMs) {
        case let (from?, to?): "\(clock(from))–\(clock(to))"
        case let (from?, nil): "From \(clock(from))"
        default: "Off"
        }
    }

    /// 83000 as "1:23", 3723000 as "1:02:03".
    private func clock(_ ms: Int64) -> String { durationText(ms / 1000) }

    /// The shortest part worth looping, and the room left before the end so the video never ends while looping.
    private let minLoopMs: Int64 = 1_000
    private let endRoomMs: Int64 = 500

    /// One row of the sheet: its icon and name, with what it does under the name when that needs saying,
    /// and on the right a short value, such as the quality in use. Every row keeps its name to one line
    /// however narrow the iPhone, so the sheet reads as a tidy list, as on Android.
    private func choiceRow(_ glyph: Glyph, _ title: String, value: String = "", help: String? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            sheetRow(glyph, title, help: help, trailing: 20) {
                if !value.isEmpty {
                    Text(value).font(TextStyle.label).foregroundStyle(colors.accent).lineLimit(1).frame(maxWidth: 132, alignment: .trailing)
                }
                LineIcon(.forward, size: 16).foregroundStyle(colors.faint)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// A row of the sheet that switches something on or off, lined up with the others.
    private func switchRow(_ glyph: Glyph?, _ title: String, help: String?, isOn: Binding<Bool>) -> some View {
        Toggle(isOn: isOn) {
            sheetRow(glyph, title, help: help, trailing: 0) { EmptyView() }
        }
        .toggleStyle(EmberToggleStyle())
        .padding(.trailing, 20)
    }

    private func sheetRow<End: View>(_ glyph: Glyph?, _ title: String, help: String?, trailing: CGFloat, @ViewBuilder end: () -> End) -> some View {
        HStack(spacing: 12) {
            if let glyph { LineIcon(glyph, size: 22).foregroundStyle(colors.text).padding(.trailing, 4) }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(2) }
            }
            .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            end()
        }
        .padding(.leading, 20)
        .padding(.trailing, trailing)
        .padding(.vertical, help == nil ? 14 : 11)
    }

    /// The way back from a list of choices, with its title.
    private func header(_ title: String) -> some View {
        Button { page = .main } label: {
            HStack(spacing: 12) {
                LineIcon(.back, size: 20).foregroundStyle(colors.text)
                Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Back")
    }

    /// One choice, ticked when it is the one in use; picking it closes the sheet.
    private func pick(_ title: String, help: String?, chosen: Bool, action: @escaping () -> Void) -> some View {
        Button {
            action()
            dismiss()
        } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(chosen ? colors.accent : colors.text)
                    if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                Spacer(minLength: 0)
                if chosen { LineIcon(.check, size: 20).foregroundStyle(colors.accent) }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 13)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// What a height is called: 2160 as "4K", 1080 as "Full HD"; nothing below HD.
func qualityName(_ height: Int) -> String? {
    switch height {
    case 2160...: return "4K"
    case 1440...: return "2K"
    case 1080...: return "Full HD"
    case 720...: return "HD"
    default: return nil
    }
}

/// 1 as "Normal", 1.5 as "1.5×".
func speedText(_ speed: Float) -> String {
    if speed == 1 { return "Normal" }
    return speedShort(speed)
}
