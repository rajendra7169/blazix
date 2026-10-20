import SwiftUI

// Questions asked the way the Android app asks them: a card on a dimmed screen, its title, a word of
// explanation or a field to type in, and Cancel beside the action, instead of the system's alerts.

extension View {
    /// Asks before something that can't be undone, such as deleting a playlist.
    func confirmDialog(_ title: String, isPresented: Binding<Bool>, message: String, confirm: String, cancel: String = "Cancel", onConfirm: @escaping () -> Void) -> some View {
        modifier(DialogBridge(isPresented: isPresented) { close in
            ConfirmCard(title: title, message: message, confirm: confirm, cancel: cancel, onConfirm: {
                close()
                onConfirm()
            }, onCancel: close)
        })
    }

    /// Asks for a name, such as a new playlist's, or a few words, such as a moment's note.
    func nameDialog(_ title: String, isPresented: Binding<Bool>, initial: String, confirm: String, hint: String = "Name", onDone: @escaping (String) -> Void) -> some View {
        modifier(DialogBridge(isPresented: isPresented) { close in
            NameCard(title: title, initial: initial, confirm: confirm, hint: hint, onDone: { name in
                close()
                onDone(name)
            }, onCancel: close)
        })
    }
}

/// Shows the card over everything, sheets too, without the slide a full-screen cover would make.
private struct DialogBridge<Card: View>: ViewModifier {
    @Binding var isPresented: Bool
    let card: (_ close: @escaping () -> Void) -> Card
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .onChange(of: isPresented) { _, now in
                var quiet = Transaction()
                quiet.disablesAnimations = true
                withTransaction(quiet) { shown = now }
            }
            .fullScreenCover(isPresented: $shown) {
                DialogScrim(close: { isPresented = false }) {
                    card { isPresented = false }
                }
                .presentationBackground(.clear)
            }
    }
}

/// The dimmed screen under a card; tapping it is the same as Cancel.
private struct DialogScrim<Card: View>: View {
    @Environment(\.appearance) private var appearance
    let close: () -> Void
    @ViewBuilder let card: () -> Card
    @State private var visible = false

    var body: some View {
        ZStack {
            Color.black.opacity(visible ? 0.5 : 0)
                .ignoresSafeArea()
                .onTapGesture(perform: close)
            card()
                .padding(.horizontal, 28)
                .scaleEffect(visible ? 1 : 0.94)
                .opacity(visible ? 1 : 0)
        }
        .onAppear {
            withAnimation(appearance.moving(Motion.quick)) { visible = true }
        }
    }
}

/// The card itself: the surface, its corners and its spacing, the same as Android's.
private struct DialogCard<Content: View>: View {
    @Environment(\.colors) private var colors
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 14) { content() }
            .padding(20)
            .frame(maxWidth: 420, alignment: .leading)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }
}

/// Cancel beside the action, at the end of a card.
private struct DialogActions: View {
    @Environment(\.colors) private var colors
    let confirm: String
    var cancel = "Cancel"
    let onConfirm: () -> Void
    let onCancel: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Spacer(minLength: 0)
            Button(action: onCancel) {
                Text(cancel)
                    .font(TextStyle.label)
                    .foregroundStyle(colors.muted)
                    .padding(.horizontal, 14)
                    .frame(height: 44)
            }
            .buttonStyle(PressStyle())
            PrimaryButton(label: confirm, action: onConfirm)
        }
        .padding(.top, 4)
    }
}

private struct ConfirmCard: View {
    @Environment(\.colors) private var colors
    let title: String
    let message: String
    let confirm: String
    var cancel = "Cancel"
    let onConfirm: () -> Void
    let onCancel: () -> Void

    var body: some View {
        DialogCard {
            Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
            Text(message).font(TextStyle.body).foregroundStyle(colors.muted)
            DialogActions(confirm: confirm, cancel: cancel, onConfirm: onConfirm, onCancel: onCancel)
        }
    }
}

private struct NameCard: View {
    @Environment(\.colors) private var colors
    let title: String
    let initial: String
    let confirm: String
    let hint: String
    let onDone: (String) -> Void
    let onCancel: () -> Void
    @State private var text = ""
    @FocusState private var typing: Bool

    var body: some View {
        DialogCard {
            Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
            TextField(hint, text: $text)
                .font(TextStyle.body)
                .foregroundStyle(colors.text)
                .tint(colors.accent)
                .focused($typing)
                .submitLabel(.done)
                .onSubmit { onDone(text) }
                .padding(.horizontal, 14)
                .frame(height: 48)
                .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
            DialogActions(confirm: confirm, onConfirm: { onDone(text) }, onCancel: onCancel)
        }
        .onAppear {
            text = initial
            typing = true
        }
    }
}
