import SwiftUI
import UIKit

// What the music queue and the video's list panel share, as on Android: rows that swipe to the right to play
// next and to the left to be taken out, and the word along the bottom that says what was done, with Undo to put
// it back.

/// A word along the bottom of a queue for a moment, such as a song taken out, with `undo` to put it back where there is one.
struct QueueWord {
    let id = UUID()
    let text: String
    var undo: (() -> Void)? = nil

    /// How long it stays: longer when it can be undone, so there is time to notice the swipe went too far.
    var seconds: Double { undo == nil ? 4 : 8 }
}

/// For a moment along the bottom of a queue: what was just done, with Undo where it can be put back.
struct QueueWordBar: View {
    @Environment(\.colors) private var colors
    let word: QueueWord
    let onUndo: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            Text(word.text)
                .font(TextStyle.label)
                .foregroundStyle(colors.text)
                .lineLimit(2)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let undo = word.undo {
                Button {
                    undo()
                    onUndo()
                } label: {
                    Text("Undo")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.accent)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.vertical, 6)
        .background(colors.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .shadow(color: .black.opacity(0.3), radius: 6, y: 2)
        .padding(.horizontal, 20)
    }
}

/// A row of a queue that swipes: to the right it plays next, to the left it is taken out. What the swipe will do
/// shows under the row as it moves, Play next on the accent and Take out on red, lighting up fully with a tap of
/// the phone's buzz once the row has gone far enough to do it; let go short of that and it springs back. The row
/// is drawn on `background`, so what lies under it only shows where it has moved off.
struct QueueSwipe<Content: View>: View {
    @Environment(\.colors) private var colors
    let canPlayNext: Bool
    let canTakeOut: Bool
    let background: Color
    let onPlayNext: () -> Void
    let onTakeOut: () -> Void
    @ViewBuilder let content: () -> Content

    /// How far the row is swiped, whether the finger moved sideways, once that is known, and whether it has gone far enough.
    @State private var offset: CGFloat = 0
    @State private var sideways: Bool?
    @State private var armed = false
    @State private var width: CGFloat = 1

    var body: some View {
        ZStack {
            if offset != 0 {
                let next = offset > 0
                let ink = next ? colors.onAccent : Color.white
                HStack(spacing: 10) {
                    if !next { Spacer(minLength: 0) }
                    LineIcon(next ? .queue : .trash, size: 22)
                        .scaleEffect(armed ? 1.15 : 1)
                        .animation(.spring(response: 0.25, dampingFraction: 0.7), value: armed)
                    Text(next ? "Play next" : "Take out").font(TextStyle.label)
                    if next { Spacer(minLength: 0) }
                }
                .foregroundStyle(ink)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background((next ? colors.accent : Self.red).opacity(armed ? 1 : 0.55))
            }
            content()
                .background(background)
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
                    offset = min(max(value.translation.width, canTakeOut ? -width : 0), canPlayNext ? width : 0)
                    let far = abs(offset) > width * Self.share
                    if far != armed {
                        armed = far
                        // A buzz on going far enough, so the hand knows letting go now does it.
                        if far { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
                    }
                }
                .onEnded { _ in
                    defer {
                        sideways = nil
                        armed = false
                    }
                    guard sideways == true else { return }
                    if offset > width * Self.share && canPlayNext {
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                        onPlayNext()
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.86)) { offset = 0 }
                    } else if offset < -width * Self.share && canTakeOut {
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                        withAnimation(.easeOut(duration: 0.16)) { offset = -width }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                            onTakeOut()
                            offset = 0
                        }
                    } else {
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.86)) { offset = 0 }
                    }
                }
        )
    }

    /// How far across a swipe goes, as a share of the row, before it plays next or takes out.
    private static var share: CGFloat { 0.35 }
    /// Under a row being taken out, as the live badge's red.
    private static var red: Color { Color(hex: 0xE53935) }
}
