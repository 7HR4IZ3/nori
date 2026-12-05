import UIKit

/// Noir's "hide in app switcher": while the flag `nori.privacy.cover` is set (by `IosPrivacyScreen`), a blank cover is put
/// over the window the moment the app stops being active, so the snapshot the system takes for the app switcher shows
/// nothing, and it is taken away again when the app returns.
final class PrivacyCover {
    static let shared = PrivacyCover()

    private var cover: UIView?

    func start() {
        NotificationCenter.default.addObserver(
            forName: UIApplication.willResignActiveNotification, object: nil, queue: .main
        ) { [weak self] _ in self?.show() }
        NotificationCenter.default.addObserver(
            forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
        ) { [weak self] _ in self?.hide() }
    }

    private func show() {
        guard UserDefaults.standard.bool(forKey: "nori.privacy.cover"), cover == nil else { return }
        guard let window = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene }).flatMap({ $0.windows }).first(where: { $0.isKeyWindow }) else { return }
        let view = UIView(frame: window.bounds)
        view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.backgroundColor = UIColor(red: 0.04, green: 0.04, blue: 0.05, alpha: 1)
        let mark = UILabel()
        mark.text = "noir."
        mark.font = UIFont.systemFont(ofSize: 34, weight: .semibold)
        mark.textColor = UIColor(red: 0.95, green: 0.94, blue: 0.92, alpha: 1)
        mark.sizeToFit()
        mark.center = CGPoint(x: view.bounds.midX, y: view.bounds.midY)
        mark.autoresizingMask = [.flexibleTopMargin, .flexibleBottomMargin, .flexibleLeftMargin, .flexibleRightMargin]
        view.addSubview(mark)
        window.addSubview(view)
        cover = view
    }

    private func hide() {
        cover?.removeFromSuperview()
        cover = nil
    }
}
