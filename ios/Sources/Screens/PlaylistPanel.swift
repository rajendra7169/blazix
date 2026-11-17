import BlazixCore
import SwiftUI
import UIKit

/// What plays through, as the panel shows it: the list's videos, or the one playing and the queue after it.
private struct Shown {
    let title: String
    let about: String
    let isMix: Bool
    let videos: [VideoData]
    let at: Int
    let isList: Bool
}

@MainActor
private func shownOf(_ sheet: PlayerSheetModel) -> Shown? {
    let list = sheet.list
    let playing = sheet.video
    let videos = list?.videos ?? ([playing].compactMap { $0 } + sheet.queue)
    if videos.count < 2 && list == nil { return nil }
    let at = videos.firstIndex { $0.id == playing?.id } ?? -1
    let place = at >= 0 ? "\(at + 1) / \(videos.count)" : "\(videos.count) videos"
    let about: String
    if list?.isMix == true {
        about = "A mix made for you, going on as long as you watch"
    } else if let list {
        about = [list.owner, place].compactMap { $0 }.joined(separator: " · ")
    } else {
        about = place
    }
    return Shown(title: list?.title ?? "Your queue", about: about, isMix: list?.isMix == true, videos: videos, at: at, isList: list != nil)
}

/// The list playing, folded on the video's page as the service's app shows it: its name, what plays
/// next and where in the list this is, opening into the whole list with a tap. Nothing shows when
/// only one video plays.
struct PlaylistBar: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance

    var body: some View {
        if let shown = shownOf(sheet) {
            let following = shown.videos.indices.contains(shown.at + 1) ? shown.videos[shown.at + 1] : sheet.next
            let caption = [following.map { "Next: \($0.title)" }, shown.at >= 0 ? "\(shown.at + 1)/\(shown.videos.count)" : nil]
                .compactMap { $0 }
                .joined(separator: " · ")
            Button { withAnimation(appearance.moving(Motion.change)) { sheet.queueOpen = true } } label: {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            if shown.isMix { LineIcon(.mix, size: 18).foregroundStyle(colors.text) }
                            Text(shown.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                        }
                        Text(caption).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    LineIcon(.down, size: 22).foregroundStyle(colors.muted)
                }
                .padding(EdgeInsets(top: 12, leading: 16, bottom: 12, trailing: 8))
                .background(colors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            .accessibilityHint("Open the list")
        }
    }
}

/// The whole list over the video's page, as the service's app opens it: its name and where it comes
/// from, loop, shuffle and more along the top, then every video with a handle to drag it to a new
/// place and its own menu; the one playing is lit, with its like and dislike under it.
struct PlaylistPanel: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    /// Whether the person liked the video playing, and what its like and dislike do: the page's own.
    let liked: Bool
    let onLike: () -> Void
    let onDislike: () -> Void
    let onClose: () -> Void

    /// The video being dragged by its handle, and how far its row sits from its place, in points.
    @State private var dragging: String?
    @State private var dragged: CGFloat = 0
    /// The finger's last move down, so each step adds only what is new.
    @State private var lastTranslation: CGFloat = 0
    /// Where the finger is on the screen, and where the list shows, for scrolling on near its edges.
    @State private var fingerY: CGFloat = 0
    @State private var viewport: CGRect = .zero
    /// Each row's height once laid out, for when a dragged row has covered half of its neighbour.
    @State private var heights: [String: CGFloat] = [:]
    @State private var scroller = ScrollHandle()
    @State private var menuFor: VideoData?
    @State private var listMenu = false
    /// A link to share once the menu that asked for it has gone, so the share sheet isn't put away with it.
    @State private var sharing: String?
    /// What a swipe just did, along the bottom for a moment, with Undo to put back a video taken out.
    @State private var word: QueueWord?

    var body: some View {
        if let shown = shownOf(sheet) {
            VStack(alignment: .leading, spacing: 0) {
                header(shown)
                controls(shown)
                ZStack(alignment: .bottom) {
                    rows(shown)
                    if let word {
                        QueueWordBar(word: word) { withAnimation(.easeOut(duration: 0.2)) { self.word = nil } }
                            .padding(.bottom, 12)
                            .transition(.opacity)
                    }
                }
                .frame(maxHeight: .infinity)
            }
            .task(id: word?.id) {
                guard let shown = word else { return }
                try? await Task.sleep(for: .seconds(shown.seconds))
                if !Task.isCancelled { withAnimation(.easeOut(duration: 0.2)) { word = nil } }
            }
            .sheet(item: $menuFor, onDismiss: shareWaiting) { video in
                PlaylistRowMenu(video: video, playing: video.id == sheet.video?.id, inList: shown.isList) { link in
                    sharing = link
                    menuFor = nil
                }
            }
            .sheet(isPresented: $listMenu, onDismiss: shareWaiting) {
                PlaylistListMenu { link in
                    sharing = link
                    listMenu = false
                }
            }
        } else {
            // The list ran out under the panel: it goes, as it does on Android.
            Color.clear.onAppear(perform: onClose)
        }
    }

    private func header(_ shown: Shown) -> some View {
        HStack(spacing: 4) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 8) {
                    if shown.isMix { LineIcon(.mix, size: 22).foregroundStyle(colors.text) }
                    Text(shown.title).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(1)
                }
                Text(shown.about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.close, label: "Close the list", action: onClose)
        }
        .padding(EdgeInsets(top: 12, leading: 20, bottom: 0, trailing: 8))
    }

    private func controls(_ shown: Shown) -> some View {
        HStack(spacing: 0) {
            if shown.isList {
                IconButton(.loop, label: sheet.loopList ? "Stop looping the list" : "Loop the list", tint: sheet.loopList ? colors.accent : colors.text) {
                    sheet.loopList.toggle()
                }
            }
            if !shown.isMix {
                IconButton(.shuffle, label: "Shuffle what comes next") {
                    withAnimation(appearance.moving(Motion.change)) { sheet.shuffleList() }
                }
            }
            Spacer(minLength: 0)
            IconButton(.dotsUpright, label: "More for this list") { listMenu = true }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
    }

    private func rows(_ shown: Shown) -> some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(Array(shown.videos.enumerated()), id: \.element.id) { index, video in
                        row(video, index: index, shown: shown)
                    }
                }
                .padding(.bottom, 24)
                .background(ScrollProbe(handle: scroller))
            }
            // While a row is dragged, the finger moves the row and not the list.
            .scrollDisabled(dragging != nil)
            .background(GeometryReader { box in
                Color.clear
                    .onAppear { viewport = box.frame(in: .global) }
                    .onChange(of: box.frame(in: .global)) { _, now in viewport = now }
            })
            // It opens with the video before the one playing at the top, the one playing just under it.
            .onAppear {
                if shown.at > 0 { proxy.scrollTo(shown.videos[shown.at - 1].id, anchor: .top) }
            }
        }
        // Held near the top or bottom, the list scrolls on under the dragged video.
        .task(id: dragging) {
            while dragging != nil, !Task.isCancelled {
                let inside = fingerY - viewport.minY
                let step: CGFloat = inside > viewport.height - Self.edge ? Self.step : (inside < Self.edge ? -Self.step : 0)
                if step != 0 {
                    let moved = scroller.scroll(by: step)
                    if moved != 0 {
                        dragged += moved
                        follow()
                    }
                }
                try? await Task.sleep(nanoseconds: 16_000_000)
            }
        }
    }

    private func row(_ video: VideoData, index: Int, shown: Shown) -> some View {
        let lifted = video.id == dragging
        let playing = index == shown.at
        return QueueSwipe(
            canPlayNext: !playing,
            canTakeOut: !playing,
            background: playing ? colors.surface : colors.ground,
            onPlayNext: {
                withAnimation(appearance.moving(Motion.quick)) { sheet.playNextInList(video.id) }
                say("\u{201c}\(video.title)\u{201d} plays next")
            },
            onTakeOut: { takeOut(video, index: index, inList: shown.isList) }
        ) {
            ListVideoRow(
                video: video,
                playing: playing,
                liked: playing && liked,
                disliked: playing && sheet.disliked,
                onPlay: { sheet.playInList(video.id) },
                onMenu: { menuFor = video },
                onLike: onLike,
                onDislike: onDislike,
                grip: grip(video.id),
                onMoveUp: index > 0 ? { stepMove(video.id, by: -1) } : nil,
                onMoveDown: index < shown.videos.count - 1 ? { stepMove(video.id, by: 1) } : nil
            )
        }
        .background(GeometryReader { box in
            Color.clear
                .onAppear { heights[video.id] = box.size.height }
                .onChange(of: box.size.height) { _, now in heights[video.id] = now }
        })
        .offset(y: lifted ? dragged : 0)
        .shadow(color: .black.opacity(lifted ? 0.35 : 0), radius: lifted ? 10 : 0, y: lifted ? 4 : 0)
        .zIndex(lifted ? 1 : 0)
        // The others make room smoothly; the lifted one stays under the finger.
        .animation(lifted ? nil : appearance.moving(Motion.quick), value: index)
        .id(video.id)
    }

    /// The handle's drag: the row lifts and follows the finger, swapping places as it goes.
    private func grip(_ id: String) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .global)
            .onChanged { value in
                if dragging != id {
                    // A touch that hasn't moved yet doesn't lift the row, so a tap on the handle does nothing.
                    guard abs(value.translation.height) > 2 else { return }
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    dragging = id
                    dragged = 0
                    lastTranslation = 0
                }
                dragged += value.translation.height - lastTranslation
                lastTranslation = value.translation.height
                fingerY = value.location.y
                follow()
            }
            .onEnded { _ in
                withAnimation(appearance.moving(Motion.quick)) {
                    dragging = nil
                    dragged = 0
                }
                lastTranslation = 0
            }
    }

    /// The dragged video swaps places with a neighbour once it has covered half of it.
    private func follow() {
        guard let id = dragging else { return }
        for _ in 0..<40 {
            guard let shown = shownOf(sheet), let at = shown.videos.firstIndex(where: { $0.id == id }) else { return }
            if at + 1 < shown.videos.count {
                let below = height(shown.videos[at + 1].id)
                if dragged > below / 2 {
                    guard move(at, at + 1, shown: shown) else { return }
                    dragged -= below
                    continue
                }
            }
            if at > 0 {
                let above = height(shown.videos[at - 1].id)
                if dragged < -above / 2 {
                    guard move(at, at - 1, shown: shown) else { return }
                    dragged += above
                    continue
                }
            }
            return
        }
    }

    /// Moves a video one place, for VoiceOver's Move up and Move down.
    private func stepMove(_ id: String, by step: Int) {
        guard let shown = shownOf(sheet), let at = shown.videos.firstIndex(where: { $0.id == id }) else { return }
        withAnimation(appearance.moving(Motion.quick)) { _ = move(at, at + step, shown: shown) }
    }

    private func move(_ from: Int, _ to: Int, shown: Shown) -> Bool {
        guard shown.videos.indices.contains(to) else { return false }
        if shown.isList {
            sheet.moveInList(from: from, to: to)
            return true
        }
        // In the queue the video playing stays first; the rest move below it.
        if from == 0 || to == 0 { return false }
        sheet.moveInQueue(from: from - 1, to: to - 1)
        return true
    }

    private func height(_ id: String) -> CGFloat { heights[id] ?? Self.rowGuess }

    private func say(_ text: String, undo: (() -> Void)? = nil) {
        withAnimation(.easeOut(duration: 0.2)) { word = QueueWord(text: text, undo: undo) }
    }

    /// Taken out with a swipe: gone at once, with Undo along the bottom to put it back where it was.
    private func takeOut(_ video: VideoData, index: Int, inList: Bool) {
        withAnimation(appearance.moving(Motion.quick)) { sheet.removeFromList(video.id) }
        say(inList ? "Took \u{201c}\(video.title)\u{201d} out of the list" : "Took \u{201c}\(video.title)\u{201d} out of the queue") {
            withAnimation(appearance.moving(Motion.quick)) { sheet.putBackInList(video, at: index) }
        }
    }

    private func shareWaiting() {
        guard let link = sharing else { return }
        sharing = nil
        openShareSheet(for: link)
    }

    /// How near the top or bottom a dragged video scrolls the list, and how far each step goes, in points.
    private static let edge: CGFloat = 56
    private static let step: CGFloat = 7
    /// A row's height before it has been laid out.
    private static let rowGuess: CGFloat = 100
}

/// One video of the list: its handle, picture, words and menu; the one playing is lit, with like and dislike.
/// The panel lets it swipe: to the right it plays next, to the left it is taken out, the one playing excepted.
private struct ListVideoRow<Grip: Gesture>: View {
    @Environment(\.colors) private var colors
    let video: VideoData
    let playing: Bool
    let liked: Bool
    let disliked: Bool
    let onPlay: () -> Void
    let onMenu: () -> Void
    let onLike: () -> Void
    let onDislike: () -> Void
    let grip: Grip
    let onMoveUp: (() -> Void)?
    let onMoveDown: (() -> Void)?

    var body: some View {
        HStack(alignment: .center, spacing: 0) {
            LineIcon(.grip, size: 20)
                .foregroundStyle(colors.muted)
                .frame(width: 40, height: 64)
                .contentShape(Rectangle())
                .highPriorityGesture(grip)
                .accessibilityElement()
                .accessibilityLabel("Drag to move")
                .accessibilityAction(named: "Move up") { onMoveUp?() }
                .accessibilityAction(named: "Move down") { onMoveDown?() }
            Thumbnail(url: video.picture, corner: playing ? nil : video.corner, radius: Corners.small, points: 150)
                .frame(width: 150, height: 150 * 9 / 16)
                .overlay(alignment: .bottomTrailing) {
                    if playing {
                        LineIcon(.playing, size: 16)
                            .foregroundStyle(colors.accent)
                            .padding(4)
                            .background(colors.scrim, in: RoundedRectangle(cornerRadius: 6))
                            .padding(6)
                            .accessibilityLabel("Playing")
                    }
                }
            VStack(alignment: .leading, spacing: 2) {
                Text(video.title).font(TextStyle.label).foregroundStyle(playing ? colors.accent : colors.text).lineLimit(2)
                if let channel = video.channel {
                    Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                if !video.meta.isEmpty {
                    Text(video.meta).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                if playing {
                    HStack(spacing: 4) {
                        IconButton(liked ? .thumbUpFilled : .thumbUp, label: liked ? "Liked" : "Like", tint: liked ? colors.accent : colors.text, action: onLike)
                        IconButton(disliked ? .thumbDownFilled : .thumbDown, label: disliked ? "Disliked" : "Dislike", tint: disliked ? colors.accent : colors.text, action: onDislike)
                    }
                }
            }
            .multilineTextAlignment(.leading)
            .padding(.leading, 12)
            .padding(.trailing, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.dotsUpright, label: "More for this video", tint: colors.muted, action: onMenu)
        }
        .padding(.top, 8)
        .padding(.trailing, 4)
        .padding(.bottom, 8)
        .background(playing ? colors.surface : colors.ground)
        .contentShape(Rectangle())
        .onTapGesture(perform: onPlay)
        .accessibilityAction(named: "Play now", onPlay)
    }
}

/// More for one video of the list: play it now, take it out, save it or share it; the one playing can only be saved or shared.
private struct PlaylistRowMenu: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let video: VideoData
    let playing: Bool
    let inList: Bool
    let onShare: (String) -> Void
    @State private var saving = false

    var body: some View {
        if saving {
            SaveSheet(video: saved)
        } else {
            VStack(alignment: .leading, spacing: 0) {
                Text(video.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 6)
                if !playing {
                    MenuLine(.play, "Play now") {
                        sheet.playInList(video.id)
                        dismiss()
                    }
                    MenuLine(.trash, inList ? "Take out of this list" : "Take out of the queue") {
                        sheet.removeFromList(video.id)
                        dismiss()
                    }
                }
                MenuLine(.save, "Save to a playlist") { saving = true }
                MenuLine(.share, "Share") { onShare("https://youtu.be/\(video.id)") }
            }
            .padding(.top, 24)
            .padding(.bottom, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .fitsSheet(colors.surface)
        }
    }

    /// The video as the library keeps it, made from what the row shows when the engine's item is missing.
    private var saved: SavedVideo {
        video.item.map { SavedVideo.Companion.shared.from(video: $0) }
            ?? SavedVideo(id: video.id, title: video.title, channelName: video.channel, channelId: nil, lengthSeconds: nil, picture: video.picture?.absoluteString, isShort: false, positionSeconds: 0, at: 0)
    }
}

/// More for the list itself: keep it in the library and share it, when it is one of the service's lists.
private struct PlaylistListMenu: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let onShare: (String) -> Void

    var body: some View {
        let list = sheet.list
        VStack(alignment: .leading, spacing: 0) {
            Text(list?.title ?? "Your queue").font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            if let list, let id = list.id {
                if !list.isMix {
                    let kept = library.state.isSaved(playlistId: id)
                    MenuLine(kept ? .saveFilled : .save, kept ? "Remove from your library" : "Save to your library") {
                        library.store.togglePlaylist(playlist: SavedPlaylist(
                            id: id, title: list.title, channelName: list.owner,
                            picture: list.videos.first?.picture?.absoluteString, sizeText: "\(list.videos.count) videos", at: 0
                        ))
                        dismiss()
                    }
                }
                MenuLine(.share, "Share the list") { onShare("https://youtube.com/playlist?list=\(id)") }
            }
            MenuLine(.shuffle, "Shuffle what comes next") {
                sheet.shuffleList()
                dismiss()
            }
        }
        .padding(.top, 24)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitsSheet(colors.surface)
    }
}

/// One line of a menu sheet: its icon and what it does, as the video menu's lines are.
struct MenuLine: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let title: String
    let action: () -> Void

    init(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) {
        self.glyph = glyph
        self.title = title
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.text)
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Reaches the scroll view a list sits in, so a row dragged near its top or bottom can scroll it on.
@MainActor
final class ScrollHandle {
    fileprivate weak var probe: UIView?

    nonisolated init() {}

    /// Scrolls by `step` points within the content, giving back how far it really went.
    func scroll(by step: CGFloat) -> CGFloat {
        var at = probe?.superview
        while let view = at, !(view is UIScrollView) { at = view.superview }
        guard let view = at as? UIScrollView else { return 0 }
        let top = -view.adjustedContentInset.top
        let bottom = max(top, view.contentSize.height + view.adjustedContentInset.bottom - view.bounds.height)
        let now = view.contentOffset.y
        let to = min(max(now + step, top), bottom)
        guard to != now else { return 0 }
        view.contentOffset = CGPoint(x: view.contentOffset.x, y: to)
        return to - now
    }
}

/// An empty view inside the list's content, from which its scroll view is found.
struct ScrollProbe: UIViewRepresentable {
    let handle: ScrollHandle

    func makeUIView(context: Context) -> UIView {
        let view = UIView(frame: .zero)
        view.isUserInteractionEnabled = false
        handle.probe = view
        return view
    }

    func updateUIView(_ view: UIView, context: Context) { handle.probe = view }
}
