import BlazixCore
import SwiftUI

@main
struct BlazixApp: App {
    /// Says which ways the screen may turn at each moment.
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var theme = ThemeModel()
    @StateObject private var library = LibraryModel()
    @StateObject private var account = AccountModel()
    @StateObject private var playback: PlaybackModel
    /// The video page's player: the phone's, or a TV's while one is connected.
    @StateObject private var page: PagePlayer
    @StateObject private var prefs = PreferencesModel()
    @StateObject private var downloads = DownloadsModel()
    @StateObject private var sheet = PlayerSheetModel()

    init() {
        // Everything that goes wrong is noted from here on, for Settings, Report a problem.
        DeviceAbout.startNotes()
        // A picture store large enough for a long feed, before anything is fetched.
        Pictures.setUp()
        let local = PlaybackModel(engine: Services.engine)
        _playback = StateObject(wrappedValue: local)
        _page = StateObject(wrappedValue: PagePlayer(local: local))
    }

    var body: some Scene {
        WindowGroup {
            ThemedRoot()
                .environmentObject(theme)
                .environmentObject(library)
                .environmentObject(account)
                .environmentObject(playback)
                .environmentObject(page)
                .environmentObject(prefs)
                .environmentObject(downloads)
                .environmentObject(sheet)
                .environment(\.models, AppModels(sheet: sheet, playback: playback, page: page))
                .task {
                    playback.downloads = downloads.downloads
                    playback.preferences = prefs.store
                    playback.library = library.store
                    // Titles as their makers wrote them, learnt as videos open, kept only while what is watched is.
                    OriginalTitlesModel.shared.start(preferences: prefs.store)
                    // An icon picked before an update that has since been taken out of the app gives way to Classic.
                    await AppIconLook.dropGoneIcon()
                    // The first video starts sooner when the one-time set-up is done already.
                    _ = try? await Services.engine.warmUp()
                    // A newer Blazix, looked for once a day, a little after opening so it never slows the first screen.
                    try? await Task.sleep(nanoseconds: 8_000_000_000)
                    await UpdateModel.shared.lookIfDue()?.value
                    // One ask per launch: a newer version first; the star only when none is on offer, and never
                    // while a video plays.
                    StarPrompt.shared.onOpened(somethingIsPlaying: playback.playing, offeringUpdate: UpdateModel.shared.prompting)
                }
        }
        // The iPhone's turn, now and then in the background, to look for new videos from the channels followed.
        .backgroundTask(.appRefresh(NewVideoAlerts.task)) { await NewVideoAlerts.refresh() }
    }
}

/// Applies the saved choices to everything inside: the colours, light or dark
/// for the system's own controls, and every style, with colours gliding to
/// new values when they change.
private struct ThemedRoot: View {
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let colors = theme.colors(systemIsDark: scheme == .dark)
        AppFrame()
            // The colours from what's playing follow the player from a part of their own.
            .background(ArtworkWatch())
            .environment(\.colors, colors)
            .environment(\.appearance, theme.appearance)
            .preferredColorScheme(forcedScheme)
            .tint(colors.accent)
            .animation(theme.appearance.moving(Motion.recolor), value: colors)
    }

    /// Nil follows the system; light and dark override it.
    private var forcedScheme: ColorScheme? {
        switch theme.appearance.mode {
        case ThemeMode.light: .light
        case ThemeMode.dark: .dark
        default: nil
        }
    }
}
