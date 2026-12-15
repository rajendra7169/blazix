import AVKit
import BlazixCore
import MediaPlayer
import SwiftUI

/// The page under the player, laid out where people expect it: the title, the
/// channel with Subscribe, a row of actions, the comments, and then what to
/// watch next, which gets most of the room. Signed in, likes and subscriptions
/// also go to the person's account.
struct WatchPage: View {
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    @ObservedObject private var network = NetworkState.shared
    /// Whether the connection was lost since the page opened, so its coming back asks for what failed again.
    @State private var wasOffline = !NetworkState.shared.online
    let video: VideoData
    /// Ambient mode's glow lies behind the page's top, which lets it through and fades to the ground below it.
    var ambient = false

    @State private var page: Loadable<VideoPage> = .loading
    @State private var votes: Votes?
    @State private var describing = false
    @State private var saving = false
    @State private var downloading = false
    @State private var sharingFrom: Int?
    @State private var shareLink: String?
    @State private var reading = false
    /// What viewers gave the video in place of clickbait, when asked for.
    @State private var branding: Branding?
    /// The title as its maker wrote it, learnt once the page and the player have both answered.
    @ObservedObject private var originals = OriginalTitlesModel.shared
    /// The sheet under the row's dots, and what was chosen in it, opened once it has gone.
    @State private var more = false
    @State private var moreChoice: MoreChoice?
    @State private var comments: CommentListModel?
    /// A broadcast's chat, live or replayed, where the comments would be; it reads only while it is open.
    @State private var chat: ChatFeedModel?
    /// When a premiere or a live broadcast still to come starts, from the service's web player, which says.
    @State private var upcoming: Upcoming?
    /// Chapters people wrote out for a video with none of its own, the video they are for, and where they came from.
    @State private var written: (id: String, chapters: [Chapter], from: String)?
    /// The chip picked over Up next, and what it shows; nil while those videos are found.
    @State private var chip = NextChip.all
    @State private var chosen: [any Item]?
    @StateObject private var related = PagedModel(
        name: "related",
        first: { nil },
        more: { next in (try? await Services.engine.videos.moreRelated(next: next)) ?? nil }
    )

    var body: some View {
        ZStack {
        ScrollView {
            // The Up next chips stay under the video as the page scrolls, as in the service's app.
            LazyVStack(alignment: .leading, spacing: 14, pinnedViews: [.sectionHeaders]) {
                // In a watch-together room, a pill says so, and opens the room.
                TogetherPill()
                // Compact, as the service's app is now: the title on one line, then one line of who and how many,
                // then the channel and every action on a single row of plain icons, the rest under the dots.
                details
                channel
                if let upcoming, upcoming.videoId == video.id {
                    UpcomingCard(upcoming: upcoming) { playback.retry() }
                }
                if let chapters = page.value?.chapters, !chapters.isEmpty {
                    ChaptersRow(chapters: chapters, picture: video.picture)
                } else if let written, written.id == video.id {
                    ChaptersRow(chapters: written.chapters, from: written.from, picture: video.picture)
                }
                if let chat {
                    ChatTeaser(replay: chat.replay) { withAnimation(appearance.moving(Motion.change)) { sheet.chatOpen = true } }
                }
                // Focus in Settings can leave the comments out.
                if let comments, !prefs.current.hideComments {
                    CommentsTeaser(list: comments) { withAnimation(appearance.moving(Motion.change)) { sheet.commentsOpen = true } }
                }
                // The playlist or queue playing, folded to its name and what plays next; it opens over the page.
                if sheet.list != nil || !sheet.queue.isEmpty {
                    PlaylistBar()
                }
                // Focus in Settings can leave the list of videos to watch next out; autoplay still goes on to one,
                // found from the related videos all the same.
                if !prefs.current.hideUpNext {
                    HStack {
                        Text("Up next").font(TextStyle.heading).foregroundStyle(colors.text)
                        Spacer()
                        Text("Autoplay").font(TextStyle.caption).foregroundStyle(colors.muted)
                        Toggle("", isOn: Binding(get: { prefs.current.autoplay }, set: { on in prefs.update { $0.with(autoplay: on) } }))
                            .labelsHidden()
                            .tint(colors.accent)
                    }
                    Section {
                        upNextList
                            // A short tapped under the video opens over it: the player steps down to its small form
                            // first, as for the channel, else the short would open behind it and nothing would seem to happen.
                            .environment(\.shortTap) { short in openShort(short) }
                    } header: {
                        nextChips
                    }
                }
            }
            .padding(EdgeInsets(top: 12, leading: Self.pageMargin, bottom: 32, trailing: Self.pageMargin))
        }
            // The whole list opens over the page the same way, unless the comments are showing.
            if sheet.queueOpen && !(sheet.commentsOpen && comments != nil) && !(sheet.chatOpen && chat != nil) {
                PlaylistPanel(
                    liked: library.state.isLiked(id: video.id),
                    onLike: like,
                    onDislike: dislike
                ) { withAnimation(appearance.moving(Motion.change)) { sheet.queueOpen = false } }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .background(colors.ground)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            // The comments open over the page, under the video, which goes on playing above them.
            if sheet.commentsOpen, !(sheet.chatOpen && chat != nil), let comments {
                CommentsBody(list: comments) { withAnimation(appearance.moving(Motion.change)) { sheet.commentsOpen = false } }
                    .padding(.top, 8)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .background(colors.ground)
                    // A time in a comment plays from there with the comments still open, the video in sight above.
                    .followsLinks(playback: playback, open: open, sheet: sheet) {}
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            // The chat opens over the page the same way.
            if sheet.chatOpen, let chat {
                LiveChatBody(feed: chat) { withAnimation(appearance.moving(Motion.change)) { sheet.chatOpen = false } }
                    .padding(.top, 8)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .background(colors.ground)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .background(alignment: .top) {
            if ambient {
                VStack(spacing: 0) {
                    LinearGradient(colors: [colors.ground.opacity(0), colors.ground], startPoint: .top, endPoint: .bottom)
                        .frame(height: AmbientGlow.below)
                    colors.ground
                }
            } else {
                colors.ground
            }
        }
        .task(id: video.id) { await loadPage() }
        // Opened, or failed, with no connection: once it is back, the page, the video and its dislikes are asked for
        // again by themselves, once, rather than leaving their messages up until Try again is pressed.
        .onChange(of: network.online) { _, online in
            guard online else {
                wasOffline = true
                return
            }
            guard wasOffline else { return }
            wasOffline = false
            if case .failed = page { Task { await loadPage() } }
            if playback.id == video.id, playback.problem != nil { playback.retry() }
            if playback.id == video.id { playback.lookOnline() }
            if votes == nil, page.value != nil, prefs.current.dislikes {
                let id = video.id
                Task { @MainActor in
                    let found = (try? await Services.engine.community.votes(videoId: id)) ?? nil
                    if video.id == id { votes = found }
                }
            }
        }
        .onChange(of: video.id) { _, _ in
            chip = .all
            upcoming = nil
        }
        // A premiere or a live broadcast still to come, as its card in a feed or its page says, or as the
        // player finds it can't be played yet.
        .task(id: "\(video.id)|\(page.value?.waiting ?? false)|\(playback.id == video.id && playback.problem != nil)") { await findUpcoming() }
        // Chapters a viewer wrote out may be in a comment read later: the first ones are looked at again as more come.
        .background {
            if let comments {
                CountWatcher(list: comments) { items in
                    if let found = page.value { findWrittenChapters(found, comments: items) }
                }
            }
        }
        .task(id: "\(video.id)|\(chip)|\(relatedVideos.count)|\(channelId ?? "")") {
            chosen = nil
            let found = await videos(for: chip)
            if !Task.isCancelled { chosen = found }
        }
        .onChange(of: related.items.count) { _, _ in fillUpNext() }
        .onChange(of: fromDevice) { _, _ in fillUpNext() }
        // What plays next is found while this one plays, so autoplay and Next start at once.
        .onChange(of: sheet.next?.id) { _, id in
            guard let id else { return }
            // Off mobile data its item is prepared too, so autoplay starts at once.
            if playback.meteredNetwork { playback.prefetch(id) } else { playback.preload(id) }
            // Its page too, so it shows without loading when it starts.
            Task { _ = try? await Services.engine.videoPage(id: id) }
        }
        .sheet(isPresented: $saving) { if let saved { SaveSheet(video: saved) } }
        .sheet(isPresented: $downloading) { if let item = video.item { DownloadSheet(video: item) } }
        // The share sheet opens once this one has gone, so it isn't put away with it.
        .sheet(isPresented: Binding(get: { sharingFrom != nil }, set: { if !$0 { sharingFrom = nil } }), onDismiss: {
            guard let link = shareLink else { return }
            shareLink = nil
            openShareSheet(for: link)
        }) {
            ShareFromSheet(seconds: sharingFrom ?? 0) { fromNow in
                shareLink = fromNow ? "https://youtu.be/\(video.id)?t=\(sharingFrom ?? 0)" : "https://youtu.be/\(video.id)"
                sharingFrom = nil
            }
        }
        .sheet(isPresented: $describing) {
            if let loaded = page.value {
                DescriptionSheet(page: loaded, likes: shownLikes(loaded.likesText, votes), dislikes: votes.map { CommunityKt.compactCount(count: $0.dislikes) })
                    .followsLinks(playback: playback, open: open, sheet: sheet) { describing = false }
            }
        }
        .sheet(isPresented: $reading) {
            TranscriptSheet(id: video.id) { ms in
                reading = false
                playback.seek(to: Double(ms) / 1000)
            }
        }
    }

    /// Why the player was refused this video, while it shows it.
    private var whyGone: String? { playback.id == video.id ? playback.problem : nil }

    /// A page that came back with neither a title nor a channel, for a video the player was refused, is for one that
    /// isn't there any more, or never was: it says why, as the player does, rather than an empty title over 0 likes
    /// and 0 dislikes and buttons for a video that can't be had.
    private var gone: Bool {
        guard let loaded = page.value else { return false }
        return loaded.title.isEmpty && loaded.channel == nil && whyGone != nil
    }

    private var details: some View {
        VStack(alignment: .leading, spacing: 4) {
            let title = gone ? (video.title.isEmpty ? whyGone ?? "" : video.title) : page.value?.title ?? video.title
            Text(shownTitle(video.id, title, prefs.current, branding)).font(Typeface.sans(17, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
            if !gone {
                metaLine
                    .font(TextStyle.caption)
                    .lineLimit(1)
            }
            WholeVideoLabels(id: video.id)
        }
        .contentShape(Rectangle())
        .onTapGesture { if page.value != nil && !gone { describing = true } }
        .findsBranding(video.id, on: prefs.current.dearrow, into: $branding)
    }

    /// The channel's handle, then likes, views and age three spaces apart, and "more" to open the description.
    private var metaLine: Text {
        let spaced = "   "
        guard let loaded = page.value else {
            return Text([video.channel ?? "", video.meta].filter { !$0.isEmpty }.joined(separator: " · ")).foregroundColor(colors.muted)
                + Text(spaced + "more").foregroundColor(colors.text)
        }
        let likes = shownLikes(loaded.likesText, votes)
        // How many disliked, as the open project estimates it, beside the likes.
        let dislikes = votes.map { CommunityKt.compactCount(count: $0.dislikes) }
        // No likes or views while Focus hides counts.
        let counts = !prefs.current.hideCounts
        let parts = [counts ? likes.map { $0 == "1" ? "1 like" : "\($0) likes" } : nil, counts ? dislikes.map { $0 == "1" ? "1 dislike" : "\($0) dislikes" } : nil, counts ? loaded.viewsText.map(shortViews) : nil, loaded.relativeDateText].compactMap { $0 }
        var line = Text("")
        if let who = loaded.channel?.handle ?? loaded.channel?.name {
            line = Text(who).foregroundColor(colors.text) + Text(spaced)
        }
        return line + Text(parts.joined(separator: spaced)).foregroundColor(colors.muted) + Text(spaced + "more").foregroundColor(colors.text)
    }

    @ViewBuilder private var channel: some View {
        // A page whose owner couldn't be read still has its buttons, rather than none at all.
        if page.value != nil && !gone {
            let owner = page.value?.channel
            let liked = library.state.isLiked(id: video.id)
            let liveNow = video.item?.isLive == true || (playback.id == video.id && playback.live)
            // One still to come has nothing to keep or read yet.
            let comingUp = upcoming != nil
            HStack(spacing: 0) {
                if let owner {
                let followed = library.state.isSubscribed(channelId: owner.id)
                Button {
                    sheet.minimize()
                    open(.channel(id: owner.id, name: owner.name))
                } label: {
                    ZStack {
                        Initial(name: owner.name)
                        RemotePicture(url: owner.thumbnails.first.flatMap { URL(string: $0.url) }, points: 38)
                            .clipShape(Circle())
                    }
                    .frame(width: 38, height: 38)
                    .contentShape(Circle())
                }
                .buttonStyle(PressStyle(pressed: 0.92))
                .accessibilityLabel(owner.name)
                .padding(.trailing, 10)
                Button {
                    library.store.toggleSubscription(channel: SavedChannel(id: owner.id, name: owner.name, picture: owner.thumbnails.first?.url, at: 0))
                    if Services.engine.signedIn {
                        Task {
                            if followed {
                                _ = try? await Services.engine.actions.unsubscribe(channelId: owner.id)
                            } else {
                                _ = try? await Services.engine.actions.subscribe(channelId: owner.id)
                            }
                        }
                    }
                } label: {
                    Text(followed ? "Subscribed" : "Subscribe")
                        .font(TextStyle.label)
                        .foregroundStyle(followed ? colors.text : colors.ground)
                        .lineLimit(1)
                        .fixedSize()
                        .padding(.horizontal, 16)
                        .frame(height: 36)
                        .background(followed ? colors.surface : colors.text, in: Capsule())
                }
                .buttonStyle(PressStyle())
                }
                Spacer(minLength: 0)
                PageIcon(liked ? .thumbUpFilled : .thumbUp, label: liked ? "Liked" : "Like", on: liked, action: like)
                PageIcon(sheet.disliked ? .thumbDownFilled : .thumbDown, label: sheet.disliked ? "Disliked" : "Dislike", on: sheet.disliked, action: dislike)
                PageIcon(.share, label: "Share", action: shareVideo)
                // A broadcast that is live now can only be watched, not kept.
                if !liveNow && !comingUp {
                    let state = downloads.label(video.id)
                    PageIcon(state.1 ? .check : .offline, label: state.0, on: state.1) { downloading = true }
                }
                PageIcon(.dots, label: "More") { more = true }
            }
            .sheet(isPresented: $more, onDismiss: {
                guard let choice = moreChoice else { return }
                moreChoice = nil
                switch choice {
                case .save: saving = true
                case .transcript: reading = true
                case .description: describing = true
                }
            }) {
                let kept = library.state.isInWatchLater(id: video.id) || library.state.myPlaylists.contains { $0.has(videoId: video.id) }
                VStack(alignment: .leading, spacing: 0) {
                    MenuLine(kept ? .saveFilled : .save, kept ? "Saved" : "Save to a playlist") { choose(.save) }
                    if !liveNow && !comingUp { MenuLine(.lyrics, "Transcript") { choose(.transcript) } }
                    MenuLine(.info, "Description") { choose(.description) }
                }
                .padding(.top, 24)
                .padding(.bottom, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fitsSheet(colors.surface)
            }
        } else if case .loading = page {
            Shimmer().frame(height: 40).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        }
    }

    /// What the row's dots hold, each opened once their sheet has gone.
    private enum MoreChoice { case save, transcript, description }

    private func choose(_ choice: MoreChoice) {
        moreChoice = choice
        more = false
    }

    /// Partway in, the person can share the moment they are at, as the link's start.
    private func shareVideo() {
        let now = Int(playback.position)
        if playback.id == video.id, !playback.live, now >= 10 {
            sharingFrom = now
        } else {
            openShareSheet(for: "https://youtu.be/\(video.id)")
        }
    }

    private var saved: SavedVideo? { video.item.map { SavedVideo.Companion.shared.from(video: $0) } }

    private func like() {
        guard let saved else { return }
        let liked = library.state.isLiked(id: video.id)
        library.store.toggleLike(video: saved)
        if !liked { sheet.disliked = false }
        if Services.engine.signedIn {
            let id = video.id
            Task {
                if liked {
                    _ = try? await Services.engine.actions.unrate(videoId: id)
                } else {
                    _ = try? await Services.engine.actions.like(videoId: id)
                }
            }
        }
    }

    private func dislike() {
        sheet.disliked.toggle()
        if sheet.disliked, library.state.isLiked(id: video.id), let saved { library.store.toggleLike(video: saved) }
        if Services.engine.signedIn {
            let now = sheet.disliked
            let id = video.id
            Task {
                if now {
                    _ = try? await Services.engine.actions.dislike(videoId: id)
                } else {
                    _ = try? await Services.engine.actions.unrate(videoId: id)
                }
            }
        }
    }

    /// A video with no chapters of its own gets the ones people wrote out: in its description, else in
    /// one of the top comments, as viewers often list the moments of long videos. They are kept for the
    /// video, and the seek bar shows them too.
    private func findWrittenChapters(_ found: VideoPage, comments: [Comment]) {
        guard found.chapters.isEmpty, written?.id != video.id else { return }
        let seconds = video.item?.lengthSeconds?.int64Value ?? (playback.id == video.id ? Int64(playback.duration) : 0)
        let lengthMs = seconds * 1000
        var result: (chapters: [Chapter], from: String)?
        if let chapters = WrittenChaptersKt.chaptersIn(text: found.description_, lengthMs: lengthMs) {
            result = (chapters, "From the description")
        } else {
            for comment in comments.prefix(Self.writtenFromComments) {
                if let chapters = WrittenChaptersKt.chaptersIn(text: comment.text, lengthMs: lengthMs) {
                    result = (chapters, "From a viewer's comment")
                    break
                }
            }
        }
        guard let result else { return }
        written = (video.id, result.chapters, result.from)
        if sheet.video?.id == video.id { sheet.chapters = result.chapters }
    }

    /// How many of the top comments are read for chapters written out by viewers.
    private static let writtenFromComments = 20

    /// Up next: its chips, and the related videos or what the chip picked.
    /// What plays next: the related videos, those not watched yet first so autoplay doesn't go round in circles; or,
    /// with no connection, the other downloaded videos.
    private func fillUpNext() {
        if fromDevice {
            sheet.upNext = offlineNext.map(VideoData.init)
            return
        }
        let seen = Set(library.state.history.map { $0.id })
        let fresh = related.items.compactMap { $0 as? ItemVideo }.filter { !$0.isShort && "\($0.id)" != video.id }.map(VideoData.init)
        sheet.upNext = fresh.filter { !seen.contains($0.id) } + fresh.filter { seen.contains($0.id) }
    }

    /// The other downloaded videos, down the Offline list after this one and then from its top.
    private var offlineNext: [ItemVideo] { DownloadsKt.offlineUpNext(items: downloads.items, id: video.id) }

    /// With no connection, the videos on the phone are what can play next: Up next, autoplay and Next go on down the
    /// Offline list rather than to related videos that can't load, or to Try again. Back online, related ones return.
    private var fromDevice: Bool {
        var failed = false
        if case .failed = page { failed = true }
        return (!network.online || (failed && related.items.isEmpty)) && !offlineNext.isEmpty
    }

    @ViewBuilder private var upNextList: some View {
        if fromDevice {
            Text("Downloaded, to watch with no connection").font(TextStyle.caption).foregroundStyle(colors.muted)
            FeedView(items: offlineNext)
        } else if chip == .all {
            switch page {
            case .loading: FeedSkeleton(count: 2)
            case .failed: ProblemView { Task { await loadPage() } }
            case .ready: PagedFeed(model: related, withShorts: prefs.current.shortsInFeeds)
            }
        } else if let shown = chosen {
            if shown.isEmpty {
                Text("Nothing here for this video.").font(TextStyle.caption).foregroundStyle(colors.muted)
            } else {
                FeedView(items: withoutShortsIfAsked(shown))
            }
        } else {
            Text("Finding videos…").font(TextStyle.caption).foregroundStyle(colors.muted)
        }
    }

    // MARK: Up next chips

    /// Opens `short` among the short videos the list shows, with the player down to its small form.
    private func openShort(_ short: VideoData) {
        let shown: [any Item] = chip == .all ? related.items : (chosen ?? [])
        var seen = Set<String>()
        let shorts = shown.compactMap { $0 as? ItemVideo }.filter { $0.isShort }.map { "\($0.id)" }.filter { seen.insert($0).inserted }
        sheet.minimize()
        open(shorts.contains(short.id) ? .shortsOf(start: short.id, ids: shorts) : .shorts(short.id))
    }

    /// The related videos read so far, without this one.
    private var relatedVideos: [ItemVideo] {
        related.items.compactMap { $0 as? ItemVideo }.filter { "\($0.id)" != video.id }
    }

    private var channelId: String? { page.value?.channel?.id ?? video.item?.channelId }

    /// Chips over Up next, as in the service's app: everything, the channel's own videos, related ones
    /// from others, picks for the person, recent uploads, and the related ones already watched.
    private var nextChips: some View {
        let seen = Set(library.state.history.map { $0.id })
        let chips = NextChip.allCases.filter { each in
            switch each {
            case .fromChannel: channelId != nil
            case .watched: relatedVideos.contains { seen.contains("\($0.id)") }
            default: true
            }
        }
        // They show at once, while the page is still on its way, across the page's whole width on its ground.
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(chips, id: \.self) { each in
                    Chip(label: each.label(channel: page.value?.channel?.name), selected: each == chip) { chip = each }
                }
            }
            .padding(.horizontal, Self.pageMargin)
        }
        .padding(.vertical, 8)
        .background(colors.ground)
        .padding(.horizontal, -Self.pageMargin)
    }

    /// The video page's side margin.
    private static let pageMargin: CGFloat = 16

    /// `items` without short videos when the settings keep them out of feeds.
    private func withoutShortsIfAsked(_ items: [any Item]) -> [any Item] {
        prefs.current.shortsInFeeds ? items : items.filter { !(($0 as? ItemVideo)?.isShort ?? false) }
    }

    /// The videos a chip shows; All shows the related list itself.
    private func videos(for chip: NextChip) async -> [any Item] {
        let seen = Set(library.state.history.map { $0.id })
        let related = relatedVideos
        let channel = channelId
        switch chip {
        case .all:
            return []
        case .fromChannel:
            guard let channel else { return [] }
            return ((try? await Services.engine.uploads(channelId: channel)) ?? []).filter { "\($0.id)" != video.id }
        case .related:
            return related.filter { $0.channelId == nil || $0.channelId != channel }
        case .forYou:
            var picks: [any Item] = ((try? await Services.engine.home.recommended()) ?? nil)?.items ?? []
            if picks.isEmpty {
                picks = ((try? await Services.engine.home.build(library: library.state)) ?? []).flatMap { $0.items }
            }
            var known = Set<String>()
            return picks.compactMap { $0 as? ItemVideo }.filter { each in
                let id = "\(each.id)"
                return id != video.id && !seen.contains(id) && known.insert(id).inserted
            }
        case .recent:
            return related.filter { $0.publishedText.map(isRecent) == true }
        case .watched:
            return related.filter { seen.contains("\($0.id)") }
        }
    }

    /// When the video starts, for one still to come: its card in a feed says so, or its page, or the player
    /// finding it can't be played yet. A reminder set for it follows a start the channel moved.
    private func findUpcoming() async {
        let refused = playback.id == video.id && playback.problem != nil
        guard video.item?.upcomingSeconds != nil || page.value?.waiting == true || refused else { return }
        guard let found = (try? await Services.engine.upcoming.of(id: video.id)) ?? nil, !Task.isCancelled else { return }
        upcoming = found
        RemindersModel.shared.follow(found)
    }

    private func loadPage() async {
        if let loaded = page.value, "\(loaded.id)" == video.id { return }
        page = .loading
        let started = Date()
        guard let found = (try? await Services.engine.videoPage(id: video.id)) ?? nil else {
            page = .failed
            noteEmpty("page", since: started)
            return
        }
        related.seed(found.related)
        page = .ready(found)
        chat = found.chatKey.map { ChatFeedModel(first: $0, replay: found.chatReplay) }
        // A video opened from a link starts with no title; its page says what it is, for the player and the library.
        if video.title.isEmpty {
            sheet.describe(title: found.title, channelName: found.channel?.name, channelId: found.channel?.id)
            library.store.describe(id: video.id, title: found.title, channelName: found.channel?.name, channelId: found.channel?.id)
        }
        sheet.chapters = found.chapters
        sheet.replays = found.replays.map { $0.floatValue }
        sheet.mostReplayed = found.mostReplayedMs.map { Double($0.int64Value) / 1000 }
        // A dislike made here stays; the account's own one is added to it.
        if found.likeStatus == "DISLIKE" { sheet.disliked = true }
        // Signed in, the account's own like and subscription come with the page.
        if Services.engine.signedIn, let owner = found.channel {
            if found.subscribed && !library.state.isSubscribed(channelId: owner.id) {
                library.store.toggleSubscription(channel: SavedChannel(id: owner.id, name: owner.name, picture: owner.thumbnails.first?.url, at: 0))
            }
            if found.likeStatus == "LIKE" && !library.state.isLiked(id: video.id), let saved {
                library.store.toggleLike(video: saved)
            }
        }
        // The votes come alongside the page, not after the comments.
        if prefs.current.dislikes {
            let id = video.id
            Task { @MainActor in
                let found = (try? await Services.engine.community.votes(videoId: id)) ?? nil
                if video.id == id { votes = found }
            }
        }
        findWrittenChapters(found, comments: [])
        if let key = found.commentsKey {
            let list = CommentListModel(first: key)
            comments = list
            await list.start()
            findWrittenChapters(found, comments: list.items)
        }
    }
}

/// One of the plain icons on the video's row of actions, warm when on; a little narrower when the row is tight.
private struct PageIcon: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var on = false
    let action: () -> Void

    init(_ glyph: Glyph, label: String, on: Bool = false, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.on = on
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: 22)
                .foregroundStyle(on ? colors.accent : colors.text)
                .frame(minWidth: 34, idealWidth: 40, maxWidth: 40, minHeight: 40, maxHeight: 40)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
    }
}

/// "706,123 views" as "706K views", as the compact line under the title words it.
private func shortViews(_ text: String) -> String {
    let digits = text.unicodeScalars
        .filter { $0.properties.generalCategory == .decimalNumber }
        .compactMap { $0.properties.numericValue.map { Int64($0) } }
    guard !digits.isEmpty, digits.count < 19, text.range(of: "view", options: .caseInsensitive) != nil else { return text }
    return "\(CommunityKt.compactCount(count: digits.reduce(0) { $0 * 10 + $1 })) views"
}

/// What the controls can do, beyond playing and seeking. Each is left out when nil.
struct PlayerActions {
    var onMinimize: (() -> Void)?
    var onPrevious: (() -> Void)?
    var onFullscreen: (() -> Void)?
    var onSettings: (() -> Void)?
    var onNext: (() -> Void)?
    var onCaptions: (() -> Void)?
    var captionsOn = false
}

/// The picture with its controls, which appear on a tap and fade away again
/// while it plays: minimise, cast, captions and settings along the top,
/// play and next in the middle, and the time, full screen and seek bar along
/// the bottom. A double tap on the right half jumps on, on the left half back.
/// Black in every theme, as films are.
struct PlayerBox: View {
    /// Where the video is, ticking as it plays, for what this shows of the time. The small player shows nothing of
    /// the time, so it is handed `PlaybackClock.still`, and isn't drawn again four times a second while a list scrolls.
    @ObservedObject var clock: PlaybackClock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    let id: String
    var actions = PlayerActions()
    var fullscreen = false
    var segments: [Segment] = []
    var seekSeconds = 10
    /// The captions read for the video; the line showing is picked here, where the time is observed.
    var captions: [CaptionLine] = []
    var chapters: [Chapter] = []
    var replays: [Float] = []
    /// The moments viewers replay most, in seconds, for the jump button.
    var mostReplayed: [Double] = []
    /// Just the picture, with no controls or gestures, for the mini player and picture in picture.
    var bare = false
    /// Crop the picture to fill the frame, as the small mini player does.
    var fill = false
    /// The video's small pictures, shown over the seek bar while it is dragged.
    var storyboard: Storyboard?
    /// While the next video's card counts down over the picture, the controls stay out of the way.
    var hideControls = false
    /// In full screen, the video's own buttons, autoplay and more videos, as in the service's app.
    var extras: FullscreenExtras?
    /// In full screen, every touch is ignored but a tap, which shows the way to unlock.
    var locked = false
    var onUnlock: () -> Void = {}
    /// Sound only: the video's picture stands in for the moving one, which isn't fetched, with a word saying why.
    var soundOnly = false
    /// Locked, the way to unlock shows for a few seconds after a tap; a count, so each tap shows it afresh.
    @State private var lockShown = 0
    @State private var controls = true
    /// In full screen, more videos risen from the foot on a swipe up, and the chapters down the right.
    @State private var showMore = false
    @State private var showChapters = false
    @State private var width: CGFloat = 1
    @State private var height: CGFloat = 1
    /// In full screen, what a vertical swipe is changing and its level now, for the marker.
    @State private var level: (kind: String, value: Double)?
    @State private var swipe: (kind: String, start: Double)?
    /// The last jump in seconds, and a count that changes on every one so the marker shows again.
    @State private var jump: (seconds: Int, count: Int) = (0, 0)
    /// While a finger holds the picture it plays at twice the speed; this is the speed to go back to.
    @State private var hurried: Float?
    /// A hold just ended, so the lifting finger isn't taken for a tap.
    @State private var heldJustNow = false
    /// When the last tap landed, and the single tap waiting to see whether a second one follows.
    @State private var lastTap: Date?
    @State private var singleTap: Task<Void, Never>?
    /// In full screen, two fingers spread fill the screen with the picture, cropping its edges, then zoom on into
    /// it, up to `zoomMost` times, moved about with two fingers; pinched, it comes back to fill, then fits again.
    @State private var zoomed = false
    @State private var zoom: CGFloat = 1
    /// Where the zoomed picture is moved to, as a share of its width and height, so it stays right at any size.
    @State private var shift: CGSize = .zero
    /// How far the pinch has spread since it last changed step, and its last reading, for the change since.
    @State private var spread: CGFloat = 1
    @State private var lastMagnification: CGFloat?
    /// Where the fingers were at the last move of a pinch, for moving the zoomed picture about.
    @State private var panLast: CGPoint?
    /// A drag that was part of a pinch, so what is left of it isn't taken for a swipe.
    @State private var pinchedInDrag = false
    /// The zoom said briefly at the top, and a count that changes each time so it shows again.
    @State private var zoomSaid: (words: String, count: Int)?
    /// True while two fingers pinch the picture, so the pinch isn't also taken for a swipe or a hold.
    @GestureState private var pinching = false

    var body: some View {
        let mine = playback.id == id
        let inWindow = playback.local.inPictureInPicture
        // The zoom shows only in full screen: never in the small player or the system's floating window.
        let zooming = fullscreen && zoomed && zoom > 1 && !bare && !inWindow
        let position = playback.position
        let caption = bare ? nil : captions.last { Double($0.startMs) / 1000 <= position && position < Double($0.startMs + $0.durationMs) / 1000 }?.text
        ZStack {
            Color.black
            if let tv = playback.onTv {
                // Playing on a TV or speaker: its picture, dimmed, and where it plays.
                PlayingThere(tv: tv, id: playback.id, small: bare)
            } else {
                // Always the same picture, so it never goes black as the player changes form.
                VideoSurface(player: playback.player, fill: fill || (fullscreen && zoomed && !inWindow), main: true)
                    .overlay {
                        // Paused, the moment it stands on, kept as a still: back from another app the player's own
                        // picture can be black until it plays, and the still shows instead of the black.
                        if let still = playback.local.still, still.id == playback.local.id, !playback.local.playing, !inWindow {
                            Image(uiImage: still.image)
                                .resizable()
                                .aspectRatio(contentMode: fill || (fullscreen && zoomed) ? .fill : .fit)
                                .allowsHitTesting(false)
                        }
                    }
                    .scaleEffect(zooming ? zoom : 1)
                    .offset(x: zooming ? shift.width * width : 0, y: zooming ? shift.height * height : 0)
                    .clipped()
                if soundOnly {
                    // In an overlay, so filling the frame never widens what is laid out over it.
                    Color.clear
                        .overlay { RemotePicture(url: URL(string: "https://i.ytimg.com/vi/\(id)/mqdefault.jpg"), points: fullscreen ? 640 : 430) }
                        .clipped()
                        .opacity(0.5)
                    if !bare {
                        Text("Sound only")
                            .font(TextStyle.label)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 6)
                            .background(Color.black.opacity(0.6), in: Capsule())
                            .frame(maxHeight: .infinity, alignment: .top)
                            .padding(.top, 14 + fullscreenRoom.top)
                    }
                }
            }
            if bare {
                if !mine || playback.loading { PictureLoader(size: 24) }
            } else {
            if let caption {
                VStack {
                    Spacer()
                    CaptionText(text: caption, fullscreen: fullscreen)
                        // Clear of the full-screen buttons under the bar while they show.
                        .padding(.bottom, (controls ? (fullscreen && extras != nil ? 120 : 56) : 16) + fullscreenRoom.bottom)
                        .padding(.horizontal, 24)
                }
            }
            if mine, let problem = playback.problem {
                VStack(spacing: 12) {
                    Text(problem).font(TextStyle.body).foregroundStyle(.white).multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { playback.retry() }
                }
                .padding(24)
            } else if (!mine || playback.loading) && !waitShownInPlay {
                // With the controls up the play button's own circle shows the wait, so it isn't drawn twice.
                PictureLoader()
            }
            if hurried != nil {
                Text("\(speedText(prefs.current.holdSpeed))  ▸▸")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.55), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 16)
                    .transition(.opacity)
            }
            if jump.seconds != 0 {
                Text(jump.seconds < 0 ? "« \(-jump.seconds) s" : "\(jump.seconds) s »")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.55), in: Capsule())
                    .frame(maxWidth: .infinity, alignment: jump.seconds < 0 ? .leading : .trailing)
                    .padding(.horizontal, 32)
                    .transition(.opacity)
            }
            if controls && !locked && !hideControls && !showMore && !showChapters && !(mine && playback.problem != nil) {
                controlsLayer
                    .transition(.opacity)
            }
            if fullscreen, let extras {
                if showMore {
                    MoreVideosPanel(more: extras.more, onOpen: { video in
                        withAnimation(.easeOut(duration: 0.2)) { showMore = false }
                        extras.onOpen(video)
                    }, onClose: { withAnimation(.easeOut(duration: 0.2)) { showMore = false } }, room: fullscreenRoom)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
                if showChapters {
                    ChaptersPanel(chapters: chapters, position: playback.position, fallback: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"), onSeek: { seconds in
                        playback.seek(to: seconds)
                        withAnimation(.easeOut(duration: 0.2)) { showChapters = false }
                    }, onClose: { withAnimation(.easeOut(duration: 0.2)) { showChapters = false } }, room: fullscreenRoom)
                    .transition(.move(edge: .trailing).combined(with: .opacity))
                }
            }
            }
        }
        .contentShape(Rectangle())
        // Locked, the way to unlock: a pill at the foot, shown at once and for a few seconds after each tap.
        .overlay(alignment: .bottom) {
            if locked && lockShown > 0 {
                Button(action: onUnlock) {
                    HStack(spacing: 10) {
                        LineIcon(.lock, size: 18)
                        Text("Screen locked · Tap to unlock").font(TextStyle.label)
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                    .background(Color.black.opacity(0.6), in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.bottom, 32)
                .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.16), value: locked && lockShown > 0)
        .onChange(of: locked, initial: true) { _, now in
            if now {
                controls = false
                showMore = false
                showChapters = false
                lockShown += 1
            } else {
                lockShown = 0
            }
        }
        .task(id: lockShown) {
            guard lockShown > 0 else { return }
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { lockShown = 0 }
        }
        .onChange(of: fullscreen) { _, now in
            if !now {
                showMore = false
                showChapters = false
                letGoOfZoom()
            }
        }
        // The system's floating window always shows the whole picture.
        .onChange(of: inWindow) { _, now in if now { letGoOfZoom() } }
        .onChange(of: pinching) { _, now in
            if !now {
                lastMagnification = nil
                spread = 1
                panLast = nil
            }
        }
        // The phone's volume buttons say their level here too, in the open player and full screen.
        .overlay(alignment: .top) { if !bare && level == nil && zoomSaid == nil { VolumeSaid() } }
        .overlay(alignment: .top) {
            if let words = level.map({ "\($0.kind) \(Int($0.value * 100))%" }) ?? zoomSaid?.words {
                Text(words)
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.6), in: Capsule())
                    .padding(.top, 24)
            }
        }
        .task(id: zoomSaid?.count ?? 0) {
            guard zoomSaid != nil else { return }
            try? await Task.sleep(for: .milliseconds(Self.zoomSaidMs))
            if !Task.isCancelled { zoomSaid = nil }
        }
        .background(GeometryReader { geometry in
            Color.clear
                .onAppear {
                    width = geometry.size.width
                    height = geometry.size.height
                }
                .onChange(of: geometry.size) { _, now in
                    width = now.width
                    height = now.height
                }
        })
        // Locked, no pinch, zoom or swipe answers.
        .simultaneousGesture(fullscreen && !bare && !locked ? pinch : nil)
        .simultaneousGesture(fullscreen && !bare && !locked ? adjusting : nil)
        // Holding the picture plays at twice the speed until it is let go. On the iPhone's newer systems a
        // drag that starts at once, as a hold followed by a drag, takes every tap from the picture, so the
        // hold is read on its own and only its letting go ends it.
        .onLongPressGesture(minimumDuration: 0.45, maximumDistance: 10, perform: {
            guard !bare, !locked, hurried == nil, playback.id == id, !playback.live, !pinching else { return }
            hurried = playback.speed
            playback.local.speedHeld = true
            playback.setSpeed(prefs.current.holdSpeed)
            withAnimation(.easeOut(duration: 0.2)) { controls = false }
        }, onPressingChanged: { pressing in
            guard !pressing, let before = hurried else { return }
            playback.setSpeed(before)
            playback.local.speedHeld = false
            hurried = nil
            heldJustNow = true
        })
        // One plain tap gesture, the kind every system answers: two taps close together jump back or on,
        // one shows or hides the controls a moment later, once it is clear no second tap is coming.
        .gesture(SpatialTapGesture().onEnded { tap in tapped(at: tap.location.x) }, including: bare ? .subviews : .all)
        .task(id: "\(controls)|\(playback.playing)") {
            guard controls && playback.playing else { return }
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.3)) { controls = false } }
        }
        .task(id: jump.count) {
            guard jump.seconds != 0 else { return }
            try? await Task.sleep(for: .milliseconds(650))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.25)) { jump.seconds = 0 } }
        }
    }

    /// The controls over the picture: the full-screen ones with the video's own buttons in full screen,
    /// else the usual ones in the style the look and feel chose.
    /// In full screen, the room the buttons and panels keep from the Dynamic Island and the home bar.
    /// Whether the controls showing have the play button, whose circle then holds the spinner.
    private var waitShownInPlay: Bool {
        guard controls && !hideControls && !showMore && !showChapters else { return false }
        return appearance.player != PlayerStyle.cinema || (fullscreen && extras != nil)
    }

    private var fullscreenRoom: EdgeInsets {
        guard fullscreen && !bare else { return EdgeInsets() }
        let insets = windowInsets()
        return EdgeInsets(top: insets.top, leading: insets.left, bottom: insets.bottom, trailing: insets.right)
    }

    /// Frame by frame, while the video is paused, not live and not loading; nil hides the pill.
    private func frameStep(_ mine: Bool) -> ((Int) -> Void)? {
        guard mine, !playback.playing, !playback.live, !playback.loading, playback.onTv == nil, playback.duration > 0 else { return nil }
        return { playback.step($0) }
    }

    @ViewBuilder private var controlsLayer: some View {
        let mine = playback.id == id
        if fullscreen, let extras {
            FullscreenControls(
                position: mine ? playback.barPosition : 0,
                duration: mine ? playback.duration : 0,
                playing: mine && playback.playing,
                loading: !mine || playback.loading,
                live: mine && playback.live,
                liveWindow: mine ? playback.liveWindow : 0,
                behindLive: mine ? playback.behindLive : 0,
                onLive: { playback.goLive() },
                actions: actions,
                extras: extras,
                segments: segments,
                chapters: chapters,
                replays: replays,
                storyboard: storyboard,
                buffered: mine ? playback.barBuffered : 0,
                onStep: frameStep(mine),
                onToggle: { playback.toggle() },
                onSeek: { playback.seekWithin($0) },
                onMoreVideos: {
                    withAnimation(.easeOut(duration: 0.25)) { showMore = true }
                    controls = false
                },
                onChapters: {
                    withAnimation(.easeOut(duration: 0.25)) { showChapters = true }
                    controls = false
                },
                // The buttons keep clear of the Dynamic Island and the home bar; the shade and picture behind go edge to edge.
                room: fullscreenRoom
            )
        } else {
            PlayerControls(
                position: mine ? playback.barPosition : 0,
                duration: mine ? playback.duration : 0,
                playing: mine && playback.playing,
                loading: !mine || playback.loading,
                live: mine && playback.live,
                liveWindow: mine ? playback.liveWindow : 0,
                behindLive: mine ? playback.behindLive : 0,
                onLive: { playback.goLive() },
                actions: actions,
                fullscreen: fullscreen,
                segments: segments,
                chapters: chapters,
                replays: replays,
                mostReplayed: mostReplayed,
                storyboard: storyboard,
                buffered: mine ? playback.barBuffered : 0,
                onStep: frameStep(mine),
                onToggle: { playback.toggle() },
                onSeek: { playback.seekWithin($0) }
            )
        }
    }

    /// In full screen: two fingers spread fill the screen with the picture, then zoom on into it; pinched,
    /// it comes back to fill, then fits again.
    private var pinch: some Gesture {
        MagnifyGesture()
            .updating($pinching) { _, now, _ in now = true }
            .onChanged { value in
                // A pinch is not a swipe: whatever a finger started to change stops.
                if swipe?.kind == "Volume" { SystemVolume.shared.done() }
                swipe = nil
                level = nil
                let change = value.magnification / (lastMagnification ?? 1)
                lastMagnification = value.magnification
                pinched(by: change)
            }
            .onEnded { _ in
                lastMagnification = nil
                spread = 1
                panLast = nil
            }
    }

    /// One step of a pinch, `change` times bigger than the last.
    private func pinched(by change: CGFloat) {
        if !zoomed {
            // Fitted, a spread fills the screen.
            spread *= change
            if spread > pinchToFill {
                zoomed = true
                spread = 1
                say("Zoomed to fill")
            }
        } else if zoom <= 1 && change < 1 {
            // Filled and not zoomed in, a pinch fits it again.
            spread *= change
            if spread < 1 / pinchToFill {
                zoomed = false
                spread = 1
                shift = .zero
                say("Original")
            }
        } else {
            // Filled, it zooms on into the picture, which two fingers move about.
            spread = 1
            zoom = min(max(zoom * change, 1), Self.zoomMost)
            shift = kept(shift)
            say(zoom <= 1.01 ? "Zoomed to fill" : String(format: "%.1f×", Double(zoom)))
        }
    }

    /// Moves the zoomed picture with the fingers of a pinch, now at `point`.
    private func movePicture(to point: CGPoint) {
        defer { panLast = point }
        guard zoomed, zoom > 1, let last = panLast else { return }
        let dx = point.x - last.x
        let dy = point.y - last.y
        // A finger landing or lifting makes the point jump; that isn't a move.
        guard abs(dx) < 48, abs(dy) < 48 else { return }
        shift = kept(CGSize(width: shift.width + dx / max(width, 1), height: shift.height + dy / max(height, 1)))
    }

    /// `moved` kept within the zoomed picture, so its edges never come inside the screen.
    private func kept(_ moved: CGSize) -> CGSize {
        let room = (zoom - 1) / 2
        return CGSize(width: min(max(moved.width, -room), room), height: min(max(moved.height, -room), room))
    }

    private func say(_ words: String) {
        zoomSaid = (words, (zoomSaid?.count ?? 0) + 1)
    }

    private func letGoOfZoom() {
        zoomed = false
        zoom = 1
        shift = .zero
        spread = 1
        panLast = nil
    }

    /// In full screen, as in the service's app, a swipe down leaves full screen and a swipe up shows more
    /// videos, from anywhere but the outer edges: the left fifth sets the brightness and the right fifth the volume.
    private var adjusting: some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { drag in
                // With two fingers down it moves the zoomed picture, and what is left of it after is no swipe.
                if pinching {
                    pinchedInDrag = true
                    movePicture(to: drag.location)
                    return
                }
                // A finger scrubbing the seek bar sets neither the brightness nor the volume.
                guard !pinchedInDrag, !SeekScrub.active || swipe != nil else { return }
                if swipe == nil {
                    let x = drag.startLocation.x
                    let kind = x < width * Self.edge ? "Brightness" : (x > width * (1 - Self.edge) ? "Volume" : "middle")
                    swipe = (kind, kind == "Brightness" ? Double(UIScreen.main.brightness) : SystemVolume.shared.level)
                }
                guard let swipe, swipe.kind != "middle" else { return }
                let value = min(max(swipe.start - drag.translation.height / max(height, 1), 0), 1)
                if swipe.kind == "Brightness" {
                    UIScreen.main.brightness = CGFloat(value)
                } else {
                    SystemVolume.shared.set(value)
                }
                level = (swipe.kind, value)
            }
            .onEnded { drag in
                defer { pinchedInDrag = false }
                if swipe?.kind == "middle" && !pinchedInDrag {
                    let pulled = drag.translation.height
                    if pulled > Self.swipeDistance {
                        // Down closes more videos first, then leaves full screen.
                        if showMore { withAnimation(.easeOut(duration: 0.2)) { showMore = false } } else { actions.onFullscreen?() }
                    } else if pulled < -Self.swipeDistance, !(extras?.more.isEmpty ?? true) {
                        withAnimation(.easeOut(duration: 0.25)) {
                            showMore = true
                            showChapters = false
                            controls = false
                        }
                    }
                }
                if swipe?.kind == "Volume" { SystemVolume.shared.done() }
                swipe = nil
                level = nil
            }
    }

    /// How much of each side of the full-screen picture sets the brightness or the volume.
    private static let edge: CGFloat = 0.2
    /// How far into the filled picture two fingers can zoom, and how long the zoom shows in words.
    private static let zoomMost: CGFloat = 4
    private static let zoomSaidMs = 900
    /// How far a finger must travel up or down the middle of the full-screen picture to count as a swipe.
    private static let swipeDistance: CGFloat = 64

    /// A tap on the picture: the second of two quick taps jumps back or on, by the side it lands on; a
    /// single one closes an open panel first, then shows or hides the controls.
    private func tapped(at x: CGFloat) {
        // Locked, a tap only shows the way to unlock.
        if locked {
            lockShown += 1
            return
        }
        // The finger lifting after a hold isn't a tap.
        if heldJustNow {
            heldJustNow = false
            return
        }
        if let last = lastTap, Date().timeIntervalSince(last) < Self.doubleTapGap {
            singleTap?.cancel()
            singleTap = nil
            lastTap = Date()
            skip(x < width / 2 ? -seekSeconds : seekSeconds)
            return
        }
        lastTap = Date()
        singleTap?.cancel()
        singleTap = Task { @MainActor in
            try? await Task.sleep(for: .seconds(Self.doubleTapGap))
            guard !Task.isCancelled else { return }
            lastTap = nil
            withAnimation(.easeOut(duration: 0.2)) {
                if showMore {
                    showMore = false
                } else if showChapters {
                    showChapters = false
                } else {
                    controls.toggle()
                }
            }
        }
    }

    /// How close together two taps are to count as a double tap.
    private static let doubleTapGap: Double = 0.28

    private func skip(_ seconds: Int) {
        // A rewindable broadcast jumps within its window, up to its live edge.
        guard playback.id == id, playback.duration > 0 || playback.liveWindow > 0 else { return }
        playback.seekWithin(playback.barPosition + Double(seconds))
        withAnimation(.easeOut(duration: 0.15)) { jump = (seconds, jump.count + 1) }
    }
}

/// Frame by frame, while a video is paused: "‹ frame ›", one frame back or on with each arrow. A word between
/// the arrows, so it is never taken for the previous or next video.
struct FramePill: View {
    let onStep: (Int) -> Void

    var body: some View {
        HStack(spacing: 0) {
            arrow(.back, "One frame back", -1)
            Text("frame").font(Typeface.sans(12, weight: 600)).foregroundStyle(.white)
            arrow(.forward, "One frame on", 1)
        }
        .background(Color.white.opacity(0.16), in: Capsule())
    }

    private func arrow(_ glyph: Glyph, _ label: String, _ frames: Int) -> some View {
        Button { onStep(frames) } label: {
            LineIcon(glyph, size: 14)
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// How far two fingers must spread, or close, to fill the screen or fit the picture again.
private let pinchToFill: CGFloat = 1.15

/// The controls over the picture, laid out in the style the look and feel chose: big
/// round buttons in the middle, one row along the bottom as on a cinema screen, or only
/// play and the bar. The player and the Look & feel previews both draw this, so a
/// preview is the real thing.
struct PlayerControls: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    let position: Double
    let duration: Double
    let playing: Bool
    let loading: Bool
    let live: Bool
    /// For a broadcast that can be rewound, how far back it reaches, in seconds, `position` counted from there; 0 when it can't be.
    var liveWindow: Double = 0
    /// How far behind the live edge a rewound broadcast plays, in seconds.
    var behindLive: Double = 0
    /// Jumps a rewound broadcast back to its live edge.
    var onLive: () -> Void = {}
    let actions: PlayerActions
    let fullscreen: Bool
    var segments: [Segment] = []
    var chapters: [Chapter] = []
    var replays: [Float] = []
    var mostReplayed: [Double] = []
    /// The layout and bar to draw, when not the ones the look and feel chose.
    var style: PlayerStyle?
    var seekStyle: SeekBarStyle?
    /// The video's small pictures, shown over the seek bar while it is dragged.
    var storyboard: Storyboard? = nil
    /// How far it has loaded, in seconds.
    var buffered: Double = 0
    /// Frame by frame, while paused: one frame back (-1) or on (1); nil hides it.
    var onStep: ((Int) -> Void)? = nil
    let onToggle: () -> Void
    let onSeek: (Double) -> Void

    var body: some View {
        let layout = style ?? appearance.player
        ZStack {
            Color.black.opacity(layout == PlayerStyle.minimal ? 0.26 : 0.38)
            // The big buttons in the middle come first, so the picture over a dragged seek bar shows above them, as on Android.
            if layout == PlayerStyle.classic {
                HStack(spacing: 28) {
                    if let previous = actions.onPrevious { RoundButton(.previous, label: "Previous", action: previous) }
                    PlayOrWait(loading: loading, playing: playing, size: 64, action: onToggle)
                    if let next = actions.onNext { RoundButton(.next, label: "Next video", action: next) }
                }
            } else if layout == PlayerStyle.minimal {
                PlayOrWait(loading: loading, playing: playing, size: 56, action: onToggle)
            }
            VStack(spacing: 0) {
                HStack(spacing: 0) {
                    if let minimize = actions.onMinimize { glyph(.down, "Minimise", minimize) }
                    Spacer()
                    CastButton(tint: .white)
                    if layout != PlayerStyle.minimal, let captions = actions.onCaptions {
                        glyph(.captions, actions.captionsOn ? "Captions off" : "Captions on", captions, on: actions.captionsOn)
                    }
                    if let settings = actions.onSettings { glyph(.settings, "Settings", settings) }
                }
                Spacer()
                if layout == PlayerStyle.cinema {
                    // The bar first, then one row of controls under it, as on a big screen.
                    bar
                    HStack(spacing: 0) {
                        if loading {
                            LogoLoader(size: 20).frame(width: 44, height: 44)
                        } else {
                            glyph(playing ? .pause : .play, playing ? "Pause" : "Play", onToggle)
                        }
                        if let previous = actions.onPrevious { glyph(.previous, "Previous", previous) }
                        if let next = actions.onNext { glyph(.next, "Next video", next) }
                        time.padding(.leading, 6)
                        Spacer(minLength: 0)
                        if let onStep { FramePill(onStep: onStep).padding(.trailing, 4) }
                        fullscreenButton
                    }
                    .padding(.horizontal, 4)
                    .padding(.bottom, 2)
                } else {
                    HStack(spacing: 4) {
                        time
                        Spacer()
                        // The best part of the video, as viewers marked it, a tap away while it is still to come.
                        if !live, let highlight = segments.first(where: { $0.category == CommunityKt.HIGHLIGHT }).map({ Double($0.startMs) / 1000 }), highlight > position + 5 {
                            smallPill("Highlight ▸") { onSeek(highlight) }
                                .padding(.trailing, 2)
                        }
                        // The next moment viewers replay most, a tap away.
                        if layout == PlayerStyle.classic, !live, let peak = mostReplayed.first(where: { $0 > position + 5 }) {
                            smallPill("Most replayed ▸") { onSeek(peak - 2) }
                        }
                        if let onStep { FramePill(onStep: onStep).padding(.leading, 2) }
                        fullscreenButton
                    }
                    .padding(.leading, 14)
                    bar
                }
            }
            .padding(.top, 4)
        }
    }

    @ViewBuilder private var bar: some View {
        if live && liveWindow <= 0 {
            Spacer().frame(height: 12)
        } else if live {
            // A rewindable broadcast's window, with the live edge at its end.
            SeekBar(position: position, duration: liveWindow, playing: playing, style: seekStyle, buffered: buffered, onSeek: onSeek)
        } else {
            SeekBar(position: position, duration: duration, segments: segments, chapters: chapters, replays: replays, playing: playing, style: seekStyle, storyboard: storyboard, buffered: buffered, onSeek: onSeek)
        }
    }

    @ViewBuilder private var time: some View {
        if live {
            LiveTime(behind: behindLive, rewindable: liveWindow > 0, onLive: onLive)
        } else {
            let now = durationText(Int64(position))
            let chapter = chapters.last { Double($0.startMs) / 1000 <= position }?.title
            Text((duration > 0 ? "\(now) / \(durationText(Int64(duration)))" : now) + (chapter.map { "  ·  \($0)" } ?? ""))
                .font(TextStyle.label)
                .foregroundStyle(.white)
                .lineLimit(1)
        }
    }

    /// A small pill on the picture that jumps somewhere, as Most replayed and Highlight do.
    private func smallPill(_ words: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(words)
                .font(Typeface.sans(12, weight: 600))
                .foregroundStyle(.white)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Color.white.opacity(0.16), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder private var fullscreenButton: some View {
        if let full = actions.onFullscreen {
            glyph(fullscreen ? .exitFullscreen : .fullscreen, fullscreen ? "Leave full screen" : "Full screen", full)
        }
    }

    private func glyph(_ icon: Glyph, _ label: String, _ action: @escaping () -> Void, on: Bool = false) -> some View {
        Button(action: action) {
            LineIcon(icon, size: 22)
                .foregroundStyle(on ? colors.accent : .white)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// How each seek bar style is drawn: its thickness at rest and held, its dot, its chapter gaps and its replay hill.
private struct SeekLook {
    let rest: CGFloat
    let held: CGFloat
    let dotRest: CGFloat
    let dotHeld: CGFloat
    let gaps: Bool
    let hill: Bool

    static func of(_ style: SeekBarStyle) -> SeekLook {
        switch style {
        case SeekBarStyle.slim: SeekLook(rest: 3, held: 5, dotRest: 0, dotHeld: 14, gaps: true, hill: false)
        case SeekBarStyle.wave: SeekLook(rest: 4, held: 6, dotRest: 12, dotHeld: 18, gaps: false, hill: false)
        case SeekBarStyle.bold: SeekLook(rest: 8, held: 12, dotRest: 0, dotHeld: 0, gaps: false, hill: false)
        case SeekBarStyle.dot: SeekLook(rest: 4, held: 6, dotRest: 16, dotHeld: 20, gaps: true, hill: true)
        default: SeekLook(rest: 4, held: 6, dotRest: 12, dotHeld: 18, gaps: true, hill: true)
        }
    }
}

/// Where the video is, in the style the look and feel chose: a slim line, the standard
/// bar with gaps between chapters, a wave while it plays, a thick rounded bar, or a bar
/// with its dot always showing. Each thickens under the finger and shows the parts
/// viewers marked to skip. Tap anywhere on it to jump there, or drag.
struct SeekBar: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    let position: Double
    let duration: Double
    var segments: [Segment] = []
    var chapters: [Chapter] = []
    /// How much each stretch is replayed, drawn as a soft hill over the bar.
    var replays: [Float] = []
    /// Whether the video is playing, which sets the wave rolling.
    var playing = false
    /// The style to draw, when not the one the look and feel chose.
    var style: SeekBarStyle?
    /// On a page, such as the music player's, rather than over a picture: the track takes
    /// the text colour in place of white, and the bar runs to the page's margins.
    var onPage = false
    /// The video's small pictures: while the bar is dragged, the one where the finger is rides above it.
    var storyboard: Storyboard? = nil
    /// How far it has loaded, in seconds, drawn over the track.
    var buffered: Double = 0
    let onSeek: (Double) -> Void
    @State private var dragging: Double?
    /// Slid up while dragging, the bar turns into a strip of the video's pictures, moved one picture at a
    /// time for a precise place, as in the service's app; let go, the video goes there.
    @State private var precise = false
    @State private var preciseMs: Int64 = 0
    /// Where the finger was at the last move in the strip, for how far it moved since.
    @State private var lastX: CGFloat?
    /// True while a finger is on the bar, set back by the system too when the drag is taken away.
    @GestureState private var scrubbing = false

    var body: some View {
        let chosen = style ?? appearance.seekBar
        let look = SeekLook.of(chosen)
        let shown = min(max(dragging ?? (duration > 0 ? position / duration : 0), 0), 1)
        let thick: CGFloat = dragging == nil ? look.rest : look.held
        let dot: CGFloat = dragging == nil ? look.dotRest : look.dotHeld
        let waving = chosen == SeekBarStyle.wave && playing && dragging == nil
        let ink = onPage ? colors.text : Color.white
        let inset: CGFloat = onPage ? 0 : 14
        GeometryReader { geometry in
            let width = geometry.size.width
            ZStack(alignment: .leading) {
                // How much each part is watched again: faint at rest, clearer while dragging.
                if replays.count > 1 && (look.hill || dragging != nil) {
                    ReplayHill(replays: replays)
                        .fill(ink.opacity(dragging == nil ? 0.12 : 0.32))
                        .frame(width: width, height: 22)
                        .offset(y: -(thick / 2 + 13))
                }
                Capsule().fill(ink.opacity(onPage ? 0.14 : 0.25)).frame(height: thick)
                if duration > 0 && buffered > 0 {
                    Capsule().fill(ink.opacity(onPage ? 0.24 : 0.45)).frame(width: width * min(max(buffered / duration, 0), 1), height: thick)
                }
                ForEach(Array(segments.enumerated()), id: \.offset) { _, part in
                    let start = duration > 0 ? min(max(Double(part.startMs) / 1000 / duration, 0), 1) : 0
                    let end = duration > 0 ? min(max(Double(part.endMs) / 1000 / duration, 0), 1) : 0
                    if part.category == momentPart {
                        // A marked moment: a small dot standing over the bar.
                        Circle()
                            .fill(ink)
                            .frame(width: 5, height: 5)
                            .offset(x: width * start - 2.5, y: -(thick / 2 + 5))
                    } else if part.category == loopPart {
                        // A part looped for practice: a band over the bar, from its start to its end, or a mark at its start.
                        Rectangle()
                            .fill(colors.accent.opacity(0.45))
                            .frame(width: max(width * (end - start), 3), height: thick * 3)
                            .offset(x: width * start)
                    } else {
                        Rectangle()
                            .fill(Color(hex: 0xE8C547))
                            .frame(width: max(width * (end - start), 2), height: thick)
                            .offset(x: width * start)
                    }
                }
                if waving {
                    // The played part as a wave, rolling on while the video plays.
                    TimelineView(.animation) { context in
                        let roll = context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.4) / 1.4
                        WaveLine(upTo: width * shown, roll: roll, height: 3, length: 22)
                            .stroke(colors.accent, style: StrokeStyle(lineWidth: thick, lineCap: .round, lineJoin: .round))
                    }
                    .frame(width: width, height: 28)
                } else {
                    Capsule().fill(colors.accent).frame(width: width * shown, height: thick)
                }
                // A small gap where one chapter ends and the next begins.
                if look.gaps {
                    ForEach(Array(chapters.dropFirst().enumerated()), id: \.offset) { _, chapter in
                        Rectangle().fill(Color.black).frame(width: 2, height: thick)
                            .offset(x: width * (duration > 0 ? Double(chapter.startMs) / 1000 / duration : 0) - 1)
                    }
                }
                // A practice loop's ends stand over the bar as two upright marks, in the ink colour.
                if let part = segments.first(where: { $0.category == loopPart }), duration > 0 {
                    ForEach([part.startMs] + (part.endMs > part.startMs ? [part.endMs] : []), id: \.self) { at in
                        Capsule()
                            .fill(ink)
                            .frame(width: 3, height: thick + 10)
                            .offset(x: width * min(max(Double(at) / 1000 / duration, 0), 1) - 1.5)
                    }
                }
                if dot > 0 {
                    Circle().fill(colors.accent).frame(width: dot, height: dot).offset(x: width * shown - dot / 2)
                }
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            // A tap seeks there at once; a drag holds the bar and seeks where it is let go. It goes ahead of
            // the picture's taps and holds, and the player's own swipes stand aside while it scrubs.
            .highPriorityGesture(
                DragGesture(minimumDistance: 4)
                    .updating($scrubbing) { _, now, _ in now = true }
                    .onChanged { drag in moved(drag, width: width) }
                    .onEnded { _ in
                        if let dragging, duration > 0 { onSeek(dragging * duration) }
                        letGo()
                    }
                    .exclusively(before: SpatialTapGesture().onEnded { tap in
                        if duration > 0 { onSeek(min(max(tap.location.x / max(width, 1), 0), 1) * duration) }
                    })
            )
            // The strip of pictures for a precise place, across the player's whole width, just above the bar.
            .overlay(alignment: .bottomLeading) {
                if precise, let storyboard, duration > 0 {
                    FrameStrip(storyboard: storyboard, durationMs: Int64(duration * 1000), atMs: preciseMs, width: width + inset * 2)
                        .offset(x: -inset, y: -stripLift)
                }
            }
            // While dragging, the picture of where the finger is rides above it, with its time: standing
            // on the bar's foot, lifted clear of the finger, and kept inside the bar's ends.
            .overlay(alignment: .bottomLeading) {
                if let held = dragging, !precise, let storyboard, duration > 0 {
                    let atMs = Int64(held * duration * 1000)
                    let left = min(max(inset + width * held - previewWidth / 2, 0), max(width + inset * 2 - previewWidth, 0))
                    StoryboardPreview(frame: storyboard.frameAt(positionMs: atMs, durationMs: Int64(duration * 1000)), time: durationText(atMs / 1000))
                        .offset(x: left - inset, y: -previewLift)
                }
            }
        }
        .frame(height: 28)
        .padding(.horizontal, inset)
        .animation(.easeOut(duration: 0.15), value: dragging == nil)
        // A drag taken away, as by the system, leaves nothing held and seeks nowhere.
        .onChange(of: scrubbing) { _, now in if !now { letGo() } }
    }

    /// The finger moved on the bar: the place under it, or in the strip, the place it moved the pictures to.
    private func moved(_ drag: DragGesture.Value, width: CGFloat) {
        SeekScrub.active = true
        let durationMs = Int64(duration * 1000)
        if !precise, storyboard != nil, duration > 0, drag.translation.height < -preciseLift {
            precise = true
            preciseMs = Int64((dragging ?? 0) * duration * 1000)
            lastX = drag.location.x
        }
        if precise, let storyboard, durationMs > 0 {
            // Sliding the strip left brings later pictures to the middle line, one picture per its width.
            let dx = drag.location.x - (lastX ?? drag.location.x)
            lastX = drag.location.x
            let step = Double(storyboard.stepMs(durationMs: durationMs))
            preciseMs = min(max(preciseMs - Int64(Double(dx) / Double(stripFrameWidth) * step), 0), durationMs)
            dragging = Double(preciseMs) / Double(durationMs)
        } else {
            dragging = min(max(drag.location.x / max(width, 1), 0), 1)
        }
    }

    private func letGo() {
        SeekScrub.active = false
        dragging = nil
        precise = false
        lastX = nil
    }
}

/// True while a finger scrubs a seek bar, so the swipes of the player around it stand aside.
@MainActor
enum SeekScrub {
    static var active = false
}

/// The video's pictures side by side, the one at `atMs` under a line in the middle with its time over it,
/// as the service's app shows them for a precise place.
private struct FrameStrip: View {
    let storyboard: Storyboard
    let durationMs: Int64
    let atMs: Int64
    let width: CGFloat

    var body: some View {
        let step = max(storyboard.stepMs(durationMs: durationMs), 1)
        let at = Double(atMs) / Double(step)
        let middle = width / 2
        let half = Double(middle / stripFrameWidth)
        let first = max(Int((at - half - 1).rounded(.down)), 0)
        let last = min(Int((at + half + 1).rounded(.down)), Int(storyboard.count) - 1)
        VStack(spacing: 6) {
            Text(durationText(atMs / 1000))
                .font(TextStyle.label)
                .foregroundStyle(.white)
                .padding(.horizontal, 10)
                .padding(.vertical, 3)
                .background(Color.black.opacity(0.6), in: Capsule())
            ZStack(alignment: .topLeading) {
                Color.black.opacity(0.55)
                if first <= last {
                    ForEach(first...last, id: \.self) { index in
                        StripFrame(frame: storyboard.frameAt(positionMs: Int64(index) * step, durationMs: durationMs))
                            .offset(x: middle + stripFrameWidth * CGFloat(Double(index) - at))
                    }
                }
            }
            .frame(width: width, height: stripFrameHeight, alignment: .topLeading)
            .clipped()
            // The line where the video will go, standing a little above the pictures.
            .overlay(alignment: .bottomLeading) {
                Rectangle().fill(Color.white).frame(width: 2, height: stripFrameHeight + 6).offset(x: middle - 1)
            }
        }
        .frame(width: width, alignment: .center)
        .allowsHitTesting(false)
    }
}

/// One picture of the strip, cut from its sheet.
private struct StripFrame: View {
    let frame: StoryboardFrame

    var body: some View {
        let scale = stripFrameWidth / CGFloat(max(frame.width, 1))
        let sheetWidth = CGFloat(frame.sheetWidth) * scale
        let sheetHeight = CGFloat(frame.sheetHeight) * scale
        ZStack(alignment: .topLeading) {
            RemotePicture(url: URL(string: frame.url), points: max(sheetWidth, sheetHeight), placeholder: .black)
                .frame(width: sheetWidth, height: sheetHeight)
                .offset(x: -CGFloat(frame.x) * scale, y: -CGFloat(frame.y) * scale)
        }
        .frame(width: stripFrameWidth, height: stripFrameHeight, alignment: .topLeading)
        .clipped()
    }
}

/// How far up the finger slides while dragging to turn the bar into the strip of pictures, the size of
/// each of its pictures, and how far above the bar's foot the strip stands.
private let preciseLift: CGFloat = 40
private let stripFrameWidth: CGFloat = 96
private let stripFrameHeight: CGFloat = 54
private let stripLift: CGFloat = 26

/// The categories a practice loop and a marked moment go by among the parts drawn on the seek bar.
let loopPart = "practice-loop"
let momentPart = "moment"

/// The size of a seek-bar picture, and how far above the bar's foot it stands.
private let previewWidth: CGFloat = 160
private let previewHeight: CGFloat = 90
private let previewLift: CGFloat = 30

/// One picture of the video's storyboard, cut from its sheet, with the time it shows.
private struct StoryboardPreview: View {
    let frame: StoryboardFrame
    let time: String

    var body: some View {
        let scale = previewWidth / CGFloat(max(frame.width, 1))
        let sheetWidth = CGFloat(frame.sheetWidth) * scale
        let sheetHeight = CGFloat(frame.sheetHeight) * scale
        let shape = RoundedRectangle(cornerRadius: 8, style: .continuous)
        VStack(spacing: 4) {
            ZStack(alignment: .topLeading) {
                Color.black
                // The whole sheet, moved so this picture sits in the window.
                RemotePicture(url: URL(string: frame.url), points: max(sheetWidth, sheetHeight), placeholder: .black)
                    .frame(width: sheetWidth, height: sheetHeight)
                    .offset(x: -CGFloat(frame.x) * scale, y: -CGFloat(frame.y) * scale)
            }
            .frame(width: previewWidth, height: previewHeight, alignment: .topLeading)
            .clipShape(shape)
            .overlay(shape.strokeBorder(Color.white, lineWidth: 2))
            Text(time)
                .font(TextStyle.label)
                .foregroundStyle(.white)
                .padding(.horizontal, 8)
                .padding(.vertical, 2)
                .background(Color.black.opacity(0.6), in: Capsule())
        }
        .frame(width: previewWidth)
        .fixedSize()
        .allowsHitTesting(false)
    }
}

/// A sine line from the left edge to `upTo`, centred in its frame, shifted along by `roll` (0 to 1).
private struct WaveLine: Shape {
    let upTo: CGFloat
    let roll: Double
    let height: CGFloat
    let length: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path()
        let middle = rect.midY
        func y(_ x: CGFloat) -> CGFloat { middle + height * CGFloat(sin((Double(x / length) + roll) * 2 * .pi)) }
        path.move(to: CGPoint(x: 0, y: y(0)))
        var x: CGFloat = 2
        while x < upTo {
            path.addLine(to: CGPoint(x: x, y: y(x)))
            x += 2
        }
        if upTo > 0 { path.addLine(to: CGPoint(x: upTo, y: y(upTo))) }
        return path
    }
}

/// The video's chapters, sideways, each with its picture, name and start; a tap jumps there.
struct ChaptersRow: View {
    /// Where the video is, ticking as it plays, for what this shows of the time.
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PagePlayer
    @Environment(\.colors) private var colors
    let chapters: [Chapter]
    /// Where chapters people wrote out came from, said under the strip; nil for the video's own.
    var from: String? = nil
    /// The video's picture, for a chapter that has none.
    var picture: URL? = nil
    @State private var open = false

    var body: some View {
        let current = chapters.last { Double($0.startMs) / 1000 <= playback.position }
        // No spacing of its own: the unrolled chapters bring their gap with them, so none is left when they roll up.
        VStack(alignment: .leading, spacing: 0) {
            // The row the service's app has: how many there are and their pictures side by side, the one
            // playing ringed; it opens into all of them.
            ChapterStrip(chapters: chapters, fallback: picture, open: open, current: current) {
                withAnimation(.easeInOut(duration: 0.22)) { open.toggle() }
            }
            // The chapters unroll down from the strip, and roll back up into it.
            Unroll(open: open) { cards(current) }
            if !open, let from {
                // Chapters people wrote out say where they came from.
                Text(from).font(TextStyle.caption).foregroundStyle(colors.muted).padding(.top, 8)
            }
        }
    }

    /// Every chapter side by side, each starting the video there on a tap.
    private func cards(_ current: Chapter?) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(Array(chapters.enumerated()), id: \.offset) { _, chapter in
                    let now = chapter == current
                    Button { playback.seek(to: Double(chapter.startMs) / 1000) } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            if let picture = chapter.picture {
                                Thumbnail(url: URL(string: picture), corner: durationText(chapter.startMs / 1000), radius: Corners.small)
                                    .frame(width: 150, height: 150 * 9 / 16)
                            } else {
                                // A chapter written out by hand has no picture: its time stands in its place.
                                Text(durationText(chapter.startMs / 1000))
                                    .font(TextStyle.label)
                                    .foregroundStyle(colors.accent)
                                    .padding(.leading, 8)
                                    .padding(.top, 10)
                            }
                            Text(chapter.title).font(TextStyle.label).foregroundStyle(now ? colors.accent : colors.text).lineLimit(2)
                                .multilineTextAlignment(.leading)
                                .padding(.horizontal, 8)
                        }
                        .frame(width: 150, alignment: .leading)
                        .padding(.bottom, 8)
                        .background(now ? colors.accent.opacity(0.16) : colors.surface, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    }
                    .buttonStyle(PressStyle())
                }
            }
        }
    }
}

/// The system volume, set through the system's own volume control, the only way an app may change it, and
/// said in the player as the phone's buttons change it.
@MainActor
final class SystemVolume: ObservableObject {
    static let shared = SystemVolume()
    private let control = MPVolumeView(frame: CGRect(x: -1000, y: -1000, width: 1, height: 1))
    private var watching: NSKeyValueObservation?
    private var removing: Task<Void, Never>?
    /// While a swipe sets the volume, its own marker says the level, so the buttons' one stays away.
    private var swiping = false

    /// The level the phone's buttons last set, in percent, and a count that changes each time so it shows again.
    @Published private(set) var said: (percent: Int, count: Int)?

    init() {
        watching = AVAudioSession.sharedInstance().observe(\.outputVolume, options: [.new]) { [weak self] _, change in
            guard let level = change.newValue else { return }
            Task { @MainActor in self?.changed(level) }
        }
    }

    var level: Double { Double(AVAudioSession.sharedInstance().outputVolume) }

    func set(_ value: Double) {
        swiping = true
        removing?.cancel()
        // The control works only while it is in a window, so it sits off screen in one, only while a swipe
        // sets the volume: while it is there, the system shows no volume of its own for the buttons.
        if control.superview == nil,
           let window = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first {
            window.addSubview(control)
        }
        let slider = control.subviews.compactMap { $0 as? UISlider }.first
        slider?.value = Float(value)
        // Should the swipe's end never be told, as when the system takes the touch, it goes all the same.
        remove(after: 2_000)
    }

    /// The swipe ended: once its last change has gone through, the control leaves the window again.
    func done() {
        guard swiping else { return }
        remove(after: 600)
    }

    private func remove(after ms: Int) {
        removing?.cancel()
        removing = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(ms))
            guard !Task.isCancelled else { return }
            self.control.removeFromSuperview()
            self.swiping = false
        }
    }

    private func changed(_ level: Float) {
        guard !swiping else { return }
        said = (Int((level * 100).rounded()), (said?.count ?? 0) + 1)
    }

    func quiet() { said = nil }
}

/// The level the phone's volume buttons set, said over the player for a moment, as a swipe's level is.
struct VolumeSaid: View {
    @ObservedObject private var volume = SystemVolume.shared

    var body: some View {
        ZStack {
            if let said = volume.said {
                Text("Volume \(said.percent)%")
                    .font(TextStyle.label)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.6), in: Capsule())
                    .padding(.top, 24)
                    .transition(.opacity)
            }
        }
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.2), value: volume.said?.count)
        .task(id: volume.said?.count ?? 0) {
            guard volume.said != nil else { return }
            try? await Task.sleep(for: .milliseconds(1_500))
            if !Task.isCancelled { volume.quiet() }
        }
    }
}

/// Marks a broadcast that is live now, where the time would be: red at the live edge, grey behind it,
/// where a tap takes it back to the edge.
struct LivePill: View {
    var behind = false
    var onTap: (() -> Void)? = nil

    var body: some View {
        let pill = HStack(spacing: 5) {
            Circle().fill(.white).frame(width: 6, height: 6)
            Text("LIVE").font(Typeface.sans(12, weight: 700)).foregroundStyle(.white)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .background(behind ? Color(hex: 0x6B6B6B) : Color(hex: 0xE53935), in: Capsule())
        if let onTap {
            Button(action: onTap) { pill }
                .buttonStyle(.plain)
                .accessibilityHint("Goes to the live edge")
        } else {
            pill
        }
    }
}

/// How far behind the live edge a rewound broadcast plays, as -12:34, then LIVE, grey while behind.
struct LiveTime: View {
    let behind: Double
    let rewindable: Bool
    let onLive: () -> Void

    var body: some View {
        let back = behind > liveEdgeSlack
        HStack(spacing: 8) {
            if back {
                Text("-\(durationText(Int64(behind)))").font(TextStyle.label).foregroundStyle(.white).lineLimit(1)
            }
            LivePill(behind: back, onTap: rewindable ? onLive : nil)
        }
    }
}

/// Within this many seconds of the live edge, a broadcast counts as live, not rewound.
let liveEdgeSlack: Double = 8

/// A hill whose height at each point is how much that part of the video is replayed.
struct ReplayHill: Shape {
    let replays: [Float]

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        for (index, intensity) in replays.enumerated() {
            let x = rect.width * (CGFloat(index) + 0.5) / CGFloat(replays.count)
            path.addLine(to: CGPoint(x: x, y: rect.maxY - CGFloat(intensity) * rect.height))
        }
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// The chips over Up next.
private enum NextChip: CaseIterable {
    case all, fromChannel, related, forYou, recent, watched

    func label(channel: String?) -> String {
        switch self {
        case .all: "All"
        case .fromChannel: "From \(channel ?? "the channel")"
        case .related: "Related"
        case .forYou: "For you"
        case .recent: "Recently uploaded"
        case .watched: "Watched"
        }
    }
}

/// Whether a published line such as "3 days ago" or "2 weeks ago" is within about a month.
private func isRecent(_ published: String) -> Bool {
    let text = published.lowercased()
    return ["second", "minute", "hour", "day", "week"].contains { text.contains($0) } && !text.contains("month") && !text.contains("year")
}

/// Tells of every change in how many comments a list has read, for what looks through them.
private struct CountWatcher: View {
    @ObservedObject var list: CommentListModel
    let onChange: ([Comment]) -> Void

    var body: some View {
        Color.clear.onChange(of: list.items.count) { _, _ in onChange(list.items) }
    }
}

/// What viewers say the whole video `id` is, as the community project marks it, as on Android: "Sponsored
/// video", "Exclusive access" or "Self promotion", as small pills in the colour of the parts they mark on the
/// seek bar. Nothing when they say nothing, or while marked parts aren't looked for. It follows the skipper
/// on its own, so the page around it isn't drawn again.
private struct WholeVideoLabels: View {
    @ObservedObject private var skip = SponsorSkip.shared
    @Environment(\.colors) private var colors
    let id: String

    var body: some View {
        let labels = skip.labels(of: id)
        if !labels.isEmpty {
            HStack(spacing: 6) {
                ForEach(labels, id: \.key) { label in
                    HStack(spacing: 6) {
                        Circle().fill(Color(hex: 0xE8C547)).frame(width: 6, height: 6)
                        Text(label.label).font(TextStyle.caption).foregroundStyle(colors.text)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color(hex: 0xE8C547).opacity(0.18), in: Capsule())
                }
            }
            .padding(.top, 2)
        }
    }
}
