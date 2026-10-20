import SwiftUI

/// A short word over the app for a moment, such as a frame saved or a link with nothing in it, shown by
/// the app's frame from wherever it is said.
@MainActor
final class AppToast: ObservableObject {
    static let shared = AppToast()

    @Published private(set) var words: String?
    /// Goes up each time something is said, so the same words said twice show for their full time again.
    @Published private(set) var count = 0

    func say(_ words: String) {
        withAnimation(.easeOut(duration: 0.2)) {
            self.words = words
            count += 1
        }
    }

    func clear() {
        withAnimation(.easeOut(duration: 0.2)) { words = nil }
    }
}

/// Shows what `AppToast` says at the top of the app, on its own so only this redraws as it comes and goes.
struct ToastLayer: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var toast = AppToast.shared

    var body: some View {
        ZStack {
            if let words = toast.words {
                Text(words)
                    .font(TextStyle.label)
                    .foregroundStyle(colors.text)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(colors.raised, in: Capsule())
                    .padding(.top, 8)
                    .transition(.opacity)
            }
        }
        .allowsHitTesting(false)
        .task(id: toast.count) {
            guard toast.words != nil else { return }
            try? await Task.sleep(for: .seconds(2.5))
            if !Task.isCancelled { toast.clear() }
        }
    }
}
