import SwiftUI

/// The developer's other apps, three tiles side by side, each opening its repository, as on Android.
struct DeveloperApps: View {
    @Environment(\.colors) private var colors
    @Environment(\.openURL) private var openURL

    private struct OtherApp: Identifiable {
        let id: String
        let name: String
        let line: String
        let icon: String
        let url: String
    }

    private let apps = [
        OtherApp(id: "blazify", name: "Blazify", line: "Music streaming with a look you can make your own", icon: "AppBlazify", url: "https://github.com/rajendra7169/blazify"),
        OtherApp(id: "blazbuds", name: "Blazbuds", line: "Control your wireless earbuds", icon: "AppBlazbuds", url: "https://github.com/rajendra7169/blazbuds"),
        OtherApp(id: "fitevo", name: "Fitevo", line: "Fitness, food and workouts with AI", icon: "AppFitevo", url: "https://github.com/rajendra7169/fitevo"),
    ]

    var body: some View {
        VStack(spacing: 10) {
            Text("More apps by the developer").font(TextStyle.label).foregroundStyle(colors.text)
            HStack(alignment: .top, spacing: 6) {
                ForEach(apps) { app in
                    Button {
                        if let url = URL(string: app.url) { openURL(url) }
                    } label: {
                        VStack(spacing: 6) {
                            Image(app.icon)
                                .resizable()
                                .scaledToFill()
                                .frame(width: 48, height: 48)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            Text(app.name).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                            Text(app.line).font(TextStyle.caption).foregroundStyle(colors.muted).multilineTextAlignment(.center).lineLimit(3)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 10)
                        .background(colors.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(PressStyle(pressed: 0.98))
                }
            }
        }
        .frame(maxWidth: .infinity)
    }
}
