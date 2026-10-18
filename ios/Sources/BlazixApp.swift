import SwiftUI

@main
struct BlazixApp: App {
    var body: some Scene {
        WindowGroup {
            TestScreen()
                .preferredColorScheme(.dark)
        }
    }
}
