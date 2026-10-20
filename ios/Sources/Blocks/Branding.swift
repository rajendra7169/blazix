import BlazixCore
import SwiftUI

/// What viewers gave each video in place of clickbait, as found this session, so a card made again, as when
/// scrolled back to, shows it on its first frame; and titles calmed already. The engine keeps them too.
@MainActor
enum Brandings {
    static var known: [String: Branding] = [:]
    static var calmed: [String: String] = [:]
}

/// What viewers gave the video `id` in place of clickbait, from the open DeArrow project, while that is
/// asked for; nil when it is off or there is none.
@MainActor
func fetchBranding(_ id: String, on: Bool) async -> Branding? {
    guard on else { return nil }
    if let known = Brandings.known[id] { return known }
    guard let found = (try? await Services.engine.dearrow.branding(id: id)) ?? nil else { return nil }
    Brandings.known[id] = found
    return found
}

/// The title shown for the video `id`: viewers' own in place of clickbait, and shouting calmed, as asked for.
@MainActor
func shownTitle(_ id: String, _ title: String, _ prefs: Preferences, _ branding: Branding? = nil) -> String {
    let given = (prefs.dearrow ? (branding ?? Brandings.known[id])?.title : nil) ?? title
    guard prefs.calmTitles else { return given }
    if let calm = Brandings.calmed[given] { return calm }
    let calm = DeArrowKt.calmTitle(title: given)
    Brandings.calmed[given] = calm
    return calm
}

/// The picture shown for the video `id`: a frame from the moment viewers picked, in place of clickbait, when asked for.
@MainActor
func shownPicture(_ id: String, _ picture: URL?, _ prefs: Preferences, _ branding: Branding? = nil) -> URL? {
    guard prefs.dearrow, let frame = (branding ?? Brandings.known[id])?.pictureFor(id: id) else { return picture }
    return URL(string: frame) ?? picture
}

extension View {
    /// Finds what viewers gave `id` in place of clickbait while that is asked for, into `branding`.
    func findsBranding(_ id: String, on: Bool, into branding: Binding<Branding?>) -> some View {
        task(id: "\(id)|\(on)") {
            let found = await fetchBranding(id, on: on)
            if !Task.isCancelled { branding.wrappedValue = found }
        }
    }
}
