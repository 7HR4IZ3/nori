import UIKit
import AVFoundation
import MediaPlayer

/// Page turns with the volume buttons. iOS gives apps no key event for them, so while the reader asks for it
/// (`NoriVolumeCapture`, posted by `VolumeKeyBridge.ios.kt`) this watches the system output volume. Each change is one
/// press: up or down is reported as `NoriVolumeKey`, and the volume is put straight back so the pages can be turned
/// as often as you like and the volume never actually moves. An off-screen `MPVolumeView` keeps the system volume
/// overlay from popping up and gives access to the slider that restores the level.
///
/// Launch with `NORI_VOLUME_SELFTEST=1` to have it nudge the volume itself and log each step (see the Kotlin side).
final class VolumeKeys {
    static let shared = VolumeKeys()

    private var observation: NSKeyValueObservation?
    private var volumeView: MPVolumeView?
    private var baseline: Float = 0.5
    private var restoring = false
    private var active = false

    private func log(_ message: String) { print("NORI_VOLUME swift: \(message)") }

    func start() {
        NotificationCenter.default.addObserver(
            forName: Notification.Name("NoriVolumeCapture"), object: nil, queue: .main
        ) { [weak self] note in
            let on = (note.userInfo?["state"] as? String) == "on"
            if on { self?.begin() } else { self?.end() }
        }
    }

    private func begin() {
        guard !active else { return }
        active = true
        let session = AVAudioSession.sharedInstance()
        do {
            // Ambient already mixes with other audio, so reading never interrupts music or podcasts that are playing.
            try session.setCategory(.ambient)
            try session.setActive(true)
        } catch {
            log("could not start the audio session: \(error)")
        }
        attachVolumeView()
        baseline = session.outputVolume
        log("capturing; baseline volume \(baseline), slider found: \(slider() != nil)")
        // Stay away from the ends of the scale so both buttons always have room to move.
        if baseline < 0.1 || baseline > 0.9 {
            baseline = 0.5
            setSystemVolume(baseline)
        }
        observation = session.observe(\.outputVolume, options: [.new]) { [weak self] _, change in
            guard let new = change.newValue else { return }
            DispatchQueue.main.async { self?.volumeChanged(to: new) }
        }
        if ProcessInfo.processInfo.environment["NORI_VOLUME_SELFTEST"] != nil { selfTest() }
    }

    private func end() {
        guard active else { return }
        active = false
        observation = nil
        volumeView?.removeFromSuperview()
        volumeView = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        log("stopped capturing")
    }

    private func volumeChanged(to new: Float) {
        guard active else { return }
        if restoring {
            log("volume \(new) (our own restore)")
            return
        }
        guard abs(new - baseline) > 0.001 else { return }
        let direction = new > baseline ? "up" : "down"
        log("volume \(baseline) -> \(new): press \(direction)")
        NotificationCenter.default.post(name: Notification.Name("NoriVolumeKey"), object: nil, userInfo: ["direction": direction])
        restoring = true
        setSystemVolume(baseline)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in self?.restoring = false }
    }

    private func slider() -> UISlider? {
        volumeView?.subviews.compactMap { $0 as? UISlider }.first
    }

    private func setSystemVolume(_ value: Float, attempt: Int = 0) {
        guard let slider = slider() else {
            // The slider is created a moment after the volume view reaches a window: try again shortly.
            if attempt < 10 {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in self?.setSystemVolume(value, attempt: attempt + 1) }
            } else {
                log("no volume slider: the volume could not be put back")
            }
            return
        }
        slider.setValue(value, animated: false)
        slider.sendActions(for: .touchUpInside)
    }

    private func attachVolumeView() {
        guard volumeView == nil else { return }
        let view = MPVolumeView(frame: CGRect(x: -400, y: -400, width: 10, height: 10))
        view.alpha = 0.01
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }
            .first { $0.isKeyWindow }
        if window == nil { log("no key window to attach the volume view to") }
        window?.addSubview(view)
        view.layoutIfNeeded()
        volumeView = view
    }

    /// Stands in for two button presses (up, then down) so the path can be checked on a device without anyone pressing.
    private func selfTest() {
        let baseAtStart = baseline
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            self?.log("selftest: pressing up")
            self?.setSystemVolume(baseAtStart + 0.0625)
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.5) { [weak self] in
            self?.log("selftest: pressing down")
            self?.setSystemVolume(baseAtStart - 0.0625)
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 8) { [weak self] in
            self?.log("selftest: volume is now \(AVAudioSession.sharedInstance().outputVolume) (started at \(baseAtStart))")
        }
    }
}
