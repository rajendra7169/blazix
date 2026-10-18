import SwiftUI

@main
struct BlazixApp: App {
    var body: some Scene {
        WindowGroup {
            AppFrame()
                .preferredColorScheme(.dark)
                .tint(Palette.accent)
        }
    }
}
