import SwiftUI
import UIKit

/// Shows the phone's share sheet for a link over whatever is on screen, from a
/// plain tap, the way Android's share opens.
@MainActor
func openShareSheet(for link: String) {
    guard let url = URL(string: link) else { return }
    present([url])
}

/// Shows the phone's share sheet for a file, such as a download's sound to keep in Files.
@MainActor
func openShareSheet(file: URL) {
    present([file])
}

/// Shows the phone's share sheet for words, such as a problem report.
@MainActor
func openShareSheet(text: String) {
    present([text])
}

@MainActor
private func present(_ items: [Any]) {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first,
          var top = scene.keyWindow?.rootViewController else { return }
    while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
    let sheet = UIActivityViewController(activityItems: items, applicationActivities: nil)
    // On a tablet the share sheet is a popover, and needs somewhere to point.
    sheet.popoverPresentationController?.sourceView = top.view
    sheet.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.maxY, width: 0, height: 0)
    top.present(sheet, animated: true)
}

/// Partway into a video: share the moment the person is at, or the video from the start.
struct ShareFromSheet: View {
    @Environment(\.colors) private var colors
    let seconds: Int
    let onShare: (_ fromNow: Bool) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Share").font(TextStyle.heading).foregroundStyle(colors.text)
            ChoiceCard(title: "From \(durationText(Int64(seconds)))", help: "Starts where you are now", selected: false) { onShare(true) }
            ChoiceCard(title: "From the start", help: "The video's own link", selected: false) { onShare(false) }
            Spacer(minLength: 0)
        }
        .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        .frame(maxWidth: .infinity, alignment: .leading)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}
