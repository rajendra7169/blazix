import UIKit
import UniformTypeIdentifiers

/// "Open in Blazix" in the share sheet. It takes the link shared from the YouTube app, Safari or any other
/// app, or words with one in them, hands it to the app through its own `blazix://open?url=` address, and
/// goes at once. It stays as small as it can: no engine, nothing kept, nothing shown. The system finds it
/// by its module and name, as the extension's NSExtensionPrincipalClass says.
final class ShareViewController: UIViewController {
    private var handed = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !handed else { return }
        handed = true
        Task { @MainActor in
            if let words = await sharedWords(), let link = Self.firstLink(in: words), let address = Self.address(for: link) {
                open(address)
            }
            extensionContext?.completeRequest(returningItems: nil, completionHandler: nil)
        }
    }

    /// The first link or words among what was shared.
    private func sharedWords() async -> String? {
        let items = (extensionContext?.inputItems as? [NSExtensionItem]) ?? []
        for item in items {
            for provider in item.attachments ?? [] {
                if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier),
                   let found = try? await provider.loadItem(forTypeIdentifier: UTType.url.identifier) {
                    if let url = found as? URL { return url.absoluteString }
                    if let text = found as? String { return text }
                }
                if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier),
                   let found = try? await provider.loadItem(forTypeIdentifier: UTType.plainText.identifier),
                   let text = found as? String {
                    return text
                }
            }
            if let text = item.attributedContentText?.string, !text.isEmpty { return text }
        }
        return nil
    }

    /// Opens the app. A share extension may not open other apps the usual way, and is built so it can't
    /// even name the way apps do it, so the app it runs in is found along the chain of responders and its
    /// own opening method is looked up by name and called, as the system would.
    private func open(_ address: URL) {
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                // Only Apple's own runtime can look a method up by name; elsewhere, such as a check on
                // another system, this part is left out.
                #if canImport(ObjectiveC)
                let selector = NSSelectorFromString("openURL:options:completionHandler:")
                guard application.responds(to: selector), let method = application.method(for: selector) else { return }
                typealias Opening = @convention(c) (NSObject, Selector, NSURL, NSDictionary, AnyObject?) -> Void
                let opening = unsafeBitCast(method, to: Opening.self)
                opening(application, selector, address as NSURL, NSDictionary(), nil)
                #endif
                return
            }
            responder = current.next
        }
    }

    /// The first web address in `text`, as the app picks it out of shared words.
    static func firstLink(in text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        guard let found = trimmed.range(of: #"https?://\S+"#, options: .regularExpression) else { return nil }
        return String(trimmed[found])
    }

    /// The app's own address carrying `link`, every character but plain letters, digits and -._~ encoded, so a
    /// link's own `&t=` stays part of it.
    static func address(for link: String) -> URL? {
        let safe = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        guard let encoded = link.addingPercentEncoding(withAllowedCharacters: safe) else { return nil }
        return URL(string: "blazix://open?url=" + encoded)
    }
}
