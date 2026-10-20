import SwiftUI
import UIKit

/// Who makes Blazix, at the foot of Settings, as on Android: his photo, name and where he is, with his
/// GitHub a tap away; the card opens a little more about him.
struct DeveloperCard: View {
    @Environment(\.colors) private var colors
    @Environment(\.openURL) private var openURL
    @State private var open = false

    var body: some View {
        Button { open = true } label: {
            HStack(spacing: 12) {
                DeveloperPhoto(size: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Rajendra Pandey").font(Typeface.sans(14, weight: 500)).foregroundStyle(colors.text)
                    Text("Developer, Kathmandu").font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Button { openURL(Developer.github) } label: {
                    HStack(spacing: 6) {
                        LineIcon(.link, size: 16)
                        Text("GitHub").font(TextStyle.label)
                    }
                    .foregroundStyle(colors.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .overlay(Capsule().strokeBorder(colors.muted.opacity(0.5), lineWidth: 1))
                    .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
                .accessibilityLabel("GitHub")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(colors.raised, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .accessibilityLabel("Rajendra Pandey, developer, Kathmandu")
        .sheet(isPresented: $open) { DeveloperSheet() }
    }
}

/// A little more about the developer: his photo, name, what he does and why, and where to find him.
private struct DeveloperSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 8) {
            DeveloperPhoto(size: 96)
            Text("Rajendra Pandey").font(TextStyle.title).foregroundStyle(colors.text).padding(.top, 6)
            Text("Builds Blazix, from Kathmandu").font(TextStyle.caption).foregroundStyle(colors.muted)
            Text("I build Blazix on my own. It began because I wanted a video app that looked and felt the way I thought one should. What goes into each version is mostly what people tell me is broken or missing.")
                .font(TextStyle.body)
                .foregroundStyle(colors.text)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
            HStack(spacing: 24) {
                Button("Website") { openURL(Developer.website) }
                Button("GitHub") { openURL(Developer.github) }
            }
            .font(TextStyle.label)
            .foregroundStyle(colors.accent)
            .padding(.top, 8)
        }
        .padding(EdgeInsets(top: 28, leading: 24, bottom: 20, trailing: 24))
        .frame(maxWidth: .infinity)
        .fitsSheet(colors.surface)
    }
}

/// The developer's round photo, kept in the app, or his initial while it can't be read.
private struct DeveloperPhoto: View {
    let size: CGFloat

    var body: some View {
        Group {
            if let photo = UIImage(named: "developer_photo.webp") {
                Image(uiImage: photo).resizable().scaledToFill()
            } else {
                Initial(name: "Rajendra Pandey")
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }
}

private enum Developer {
    static let github = URL(string: "https://github.com/rajendra7169")!
    static let website = URL(string: "https://rajendrapandey.info.np")!
}
