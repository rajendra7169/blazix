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

/// The titles videos were given by their makers, where the service shows them translated, as the engine
/// learns them when a video opens and plays. Kept in step with the engine; the video's page redraws as one
/// comes in, and cards made after show it.
@MainActor
final class OriginalTitlesModel: ObservableObject {
    static let shared = OriginalTitlesModel()

    @Published private(set) var titles: [String: String] = [:]
    private var watching: KotlinAutoCloseable?

    /// Starts following the engine's titles, keeping them across restarts only while `preferences` keep what is watched.
    func start(preferences: PreferencesStore) {
        guard watching == nil else { return }
        Services.engine.originalTitles.follow(preferences: preferences)
        watching = Services.engine.originalTitles.watch { [weak self] next in
            Task { @MainActor in self?.titles = next }
        }
    }
}

/// The title shown for the video `id`: viewers' own in place of clickbait, else the one its maker wrote where
/// the service shows it translated and that is known, and shouting calmed, as asked for.
@MainActor
func shownTitle(_ id: String, _ title: String, _ prefs: Preferences, _ branding: Branding? = nil) -> String {
    let original = prefs.originalTitles ? OriginalTitlesModel.shared.titles[id] : nil
    let given = (prefs.dearrow ? (branding ?? Brandings.known[id])?.title : nil) ?? original ?? title
    guard prefs.calmTitles else { return given }
    if let calm = Brandings.calmed[given] { return calm }
    let calm = DeArrowKt.calmTitle(title: given)
    Brandings.calmed[given] = calm
    return calm
}

/// The picture shown for the video `id`: a frame from the moment viewers picked, in place of clickbait, when asked for.
@MainActor
func shownPicture(_ id: String, _ picture: URL?, _ prefs: Preferences, _ branding: Branding? = nil) -> URL? {
    switch prefs.thumbnails {
    // A still from the middle of the video, one of the frames the service keeps for every video.
    case "frame": return URL(string: "https://i.ytimg.com/vi/\(id)/mq2.jpg")
    // No picture: a plain tile, with the length still on it.
    case "hidden": return nil
    default:
        guard prefs.dearrow, let frame = (branding ?? Brandings.known[id])?.pictureFor(id: id) else { return picture }
        return URL(string: frame) ?? picture
    }
}

private struct PicturesBlurredKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    /// Video pictures show blurred, as Focus in Settings asks, soft enough that the title is read first.
    var picturesBlurred: Bool {
        get { self[PicturesBlurredKey.self] }
        set { self[PicturesBlurredKey.self] = newValue }
    }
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
