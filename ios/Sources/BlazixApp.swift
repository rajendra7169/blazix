import BlazixCore
import SwiftUI

@main
struct BlazixApp: App {
    @StateObject private var theme = ThemeModel()
    @StateObject private var library = LibraryModel()
    @StateObject private var account = AccountModel()
    @StateObject private var playback = PlaybackModel(engine: Services.engine)

    var body: some Scene {
        WindowGroup {
            ThemedRoot()
                .environmentObject(theme)
                .environmentObject(library)
                .environmentObject(account)
                .environmentObject(playback)
        }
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
