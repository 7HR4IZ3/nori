import UIKit
import UserNotifications
import BackgroundTasks
import Shared

/// Carries a home-screen quick action (or a notification tap) across the Swift/Kotlin boundary.
/// The Kotlin side stores the observer in `QuickActionBridge.ios.kt`.
enum QuickActionBridge {
    static let notificationName = Notification.Name("NoriQuickAction")

    static func handle(shortcut: UIApplicationShortcutItem) {
        switch shortcut.type {
        case "app.thraize.nori.quick.updates":
            deliver(kind: "updates")
        case "app.thraize.nori.quick.continue":
            deliver(kind: "continue")
        case "app.thraize.nori.quick.surprise":
            deliver(kind: "surprise")
        default:
            break
        }
    }

    static func deliver(kind: String, mangaId: String? = nil, chapterId: String? = nil) {
        let defaults = UserDefaults.standard
        // Persist for a cold launch, where the NotificationCenter observer doesn't exist yet.
        defaults.set(kind, forKey: "nori.pendingKind")
        setOrClear(mangaId, forKey: "nori.pendingMangaId")
        setOrClear(chapterId, forKey: "nori.pendingChapterId")

        var info: [String: Any] = ["kind": kind]
        if let mangaId { info["mangaId"] = mangaId }
        if let chapterId { info["chapterId"] = chapterId }
        NotificationCenter.default.post(name: notificationName, object: nil, userInfo: info)
    }

    private static func setOrClear(_ value: String?, forKey key: String) {
        if let value {
            UserDefaults.standard.set(value, forKey: key)
        } else {
            UserDefaults.standard.removeObject(forKey: key)
        }
    }
}

/// App lifecycle: quick actions, notification taps, and scheduling the background chapter check.
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        NotificationScheduler.shared.start()
        BackgroundDownloads.shared.start()
        VolumeKeys.shared.start()
        NetworkWatcher.shared.start()
        PrivacyCover.shared.start()
        return true
    }

    /// SwiftUI apps are scene-based: shortcuts arrive through the scene, not the app delegate.
    /// A custom scene delegate catches both a cold launch (connection options) and a running app.
    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let shortcut = options.shortcutItem {
            QuickActionBridge.handle(shortcut: shortcut)
        }
        let configuration = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }

    func applicationDidEnterBackground(_ application: UIApplication) {
        NotificationScheduler.shared.schedule()
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let info = response.notification.request.content.userInfo
        if let mangaId = info["mangaId"] as? String, let chapterId = info["chapterId"] as? String {
            QuickActionBridge.deliver(kind: "read", mangaId: mangaId, chapterId: chapterId)
        }
        completionHandler()
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(
        _ windowScene: UIWindowScene,
        performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        QuickActionBridge.handle(shortcut: shortcutItem)
        completionHandler(true)
    }
}

/// Keeps chapter downloads going after you leave the app. Two layers, because iOS only grants so much:
/// 1. When the app goes to the background with chapters still saving, a background task buys a few extra minutes.
/// 2. A BackgroundTasks "processing" request lets iOS wake the app later (usually on Wi-Fi, often overnight) to
///    finish. Whatever is still unfinished when time runs out is paused and resumes from the Offline tab.
final class BackgroundDownloads {
    static let shared = BackgroundDownloads()

    private let taskIdentifier = "app.thraize.nori.downloads"
    private var holding: UIBackgroundTaskIdentifier = .invalid
    private var processing: BGProcessingTask?
    private var observer: NSObjectProtocol?

    func start() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: taskIdentifier, using: nil) { task in
            guard let processing = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            self.run(processing)
        }
        DownloadsBridge.shared.startObserving()
        NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main
        ) { _ in self.enteredBackground() }
        NotificationCenter.default.addObserver(
            forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
        ) { _ in self.endHolding() }
        observer = NotificationCenter.default.addObserver(
            forName: Notification.Name(DownloadsBridge.shared.NOTIFICATION), object: nil, queue: .main
        ) { note in
            let count = (note.userInfo?["count"] as? Int) ?? 0
            if count == 0 {
                self.endHolding()
                self.finishProcessing(success: true)
            }
        }
    }

    private func enteredBackground() {
        guard DownloadsBridge.shared.pendingCount() > 0 else { return }
        endHolding()
        holding = UIApplication.shared.beginBackgroundTask(withName: "nori.downloads") { [weak self] in
            // Out of time: leave the queue as it is; unfinished chapters resume next time.
            self?.endHolding()
        }
        schedule()
    }

    private func endHolding() {
        guard holding != .invalid else { return }
        UIApplication.shared.endBackgroundTask(holding)
        holding = .invalid
    }

    private func schedule() {
        let request = BGProcessingTaskRequest(identifier: taskIdentifier)
        request.requiresNetworkConnectivity = true
        request.requiresExternalPower = false
        try? BGTaskScheduler.shared.submit(request)
    }

    private func run(_ task: BGProcessingTask) {
        processing = task
        task.expirationHandler = { [weak self] in
            DownloadsBridge.shared.pause()
            self?.finishProcessing(success: false)
        }
        if DownloadsBridge.shared.pendingCount() == 0 { DownloadsBridge.shared.resume() }
        if DownloadsBridge.shared.pendingCount() == 0 { finishProcessing(success: true) }
    }

    private func finishProcessing(success: Bool) {
        guard let task = processing else { return }
        processing = nil
        task.setTaskCompleted(success: success)
    }
}

/// A small BackgroundTasks refresh: compare the library's newest chapters against the last watermark
/// and post one local notification per fresh chapter. MangaDex needs no account for this.
final class NotificationScheduler {
    static let shared = NotificationScheduler()

    private let taskIdentifier = "app.thraize.nori.refresh"
    private let watermarkKey = "nori.notifiedAt"

    func start() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: taskIdentifier, using: nil) { task in
            guard let refresh = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            self.handle(refresh)
        }
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
        schedule()
    }

    /// Ask iOS for another refresh in about 45 minutes. Timing is a hint: iOS decides when it runs.
    func schedule() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: taskIdentifier)
        let request = BGAppRefreshTaskRequest(identifier: taskIdentifier)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 45 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }

    private func handle(_ task: BGAppRefreshTask) {
        schedule() // Always leave the next one queued.
        let work = Task { await self.checkForNewChapters() }
        task.expirationHandler = { work.cancel() }
        Task {
            let success = await work.value
            task.setTaskCompleted(success: success)
        }
    }

    private func checkForNewChapters() async -> Bool {
        guard let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
        else { return false }

        // The shelf: kept stories plus anything saved for offline reading, like the Android check.
        var items: [[String: Any]] = []
        if let libraryData = try? Data(contentsOf: root.appendingPathComponent("library.json")),
           let library = (try? JSONSerialization.jsonObject(with: libraryData)) as? [String: Any],
           let kept = library["items"] as? [[String: Any]] {
            items = kept
        }
        let downloads = root.appendingPathComponent("downloads")
        for folder in (try? FileManager.default.contentsOfDirectory(at: downloads, includingPropertiesForKeys: nil)) ?? [] {
            if let data = try? Data(contentsOf: folder.appendingPathComponent("manifest.json")),
               let manifest = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
               let manga = manifest["manga"] as? [String: Any] {
                items.append(manga)
            }
        }
        var seen = Set<String>()
        items = items.filter { item in
            guard let id = item["id"] as? String else { return false }
            return seen.insert(id).inserted
        }
        guard !items.isEmpty else { return false }

        let settings = (try? Data(contentsOf: root.appendingPathComponent("settings.json")))
            .flatMap { (try? JSONSerialization.jsonObject(with: $0)) as? [String: Any] } ?? [:]
        let languages = settings["languages"] as? [String] ?? ["en"]
        let mature = settings["matureEnabled"] as? Bool ?? false
        let ratings = mature
            ? ["safe", "suggestive", "erotica", "pornographic"]
            : ["safe", "suggestive"]

        let ids = items.compactMap { $0["id"] as? String }
        guard !ids.isEmpty else { return false }
        var titles: [String: String] = [:]
        for item in items {
            if let id = item["id"] as? String, let title = item["title"] as? String {
                titles[id] = title
            }
        }

        let defaults = UserDefaults.standard
        let storedWatermark = defaults.string(forKey: watermarkKey) ?? settings["updatesSeenAt"] as? String

        // `GET /chapter` only filters by a single title, so ask each title's own feed instead, a few at a
        // time and politely spaced (MangaDex allows about 5 requests a second; a refresh gets ~30 seconds).
        var chapters: [(mangaId: String, attributes: [String: Any], id: String)] = []
        var answered = 0
        for mangaId in ids.prefix(25) {
            if Task.isCancelled { break }
            var components = URLComponents(string: "https://api.mangadex.org/manga/\(mangaId)/feed")!
            var query: [URLQueryItem] = [
                URLQueryItem(name: "limit", value: "3"),
                URLQueryItem(name: "order[readableAt]", value: "desc"),
                URLQueryItem(name: "includeExternalUrl", value: "0"),
                URLQueryItem(name: "includeEmptyPages", value: "0"),
                URLQueryItem(name: "includeFuturePublishAt", value: "0"),
            ]
            languages.forEach { query.append(URLQueryItem(name: "translatedLanguage[]", value: $0)) }
            ratings.forEach { query.append(URLQueryItem(name: "contentRating[]", value: $0)) }
            components.queryItems = query

            var request = URLRequest(url: components.url!)
            request.setValue("Nori/1.0 (iOS background refresh)", forHTTPHeaderField: "User-Agent")
            if let (data, response) = try? await URLSession.shared.data(for: request),
               (response as? HTTPURLResponse)?.statusCode == 200,
               let document = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
               let rows = document["data"] as? [[String: Any]] {
                answered += 1
                for row in rows {
                    if let id = row["id"] as? String, let attributes = row["attributes"] as? [String: Any] {
                        chapters.append((mangaId, attributes, id))
                    }
                }
            }
            try? await Task.sleep(nanoseconds: 300_000_000)
        }
        guard answered > 0 else { return false }

        struct Fresh {
            let chapterId: String
            let mangaId: String
            let published: String
            let number: String?
            let title: String?
        }

        // First ever check: remember where the shelf stands instead of announcing the backlog.
        guard let watermark = storedWatermark else {
            let newest = chapters.compactMap { $0.attributes["publishAt"] as? String }.max()
            defaults.set(newest ?? ISO8601DateFormatter().string(from: Date()), forKey: watermarkKey)
            return true
        }

        var latest = watermark
        var fresh: [Fresh] = []
        for chapter in chapters {
            guard let published = chapter.attributes["publishAt"] as? String, published > watermark
            else { continue }
            if published > latest { latest = published }
            fresh.append(
                Fresh(
                    chapterId: chapter.id,
                    mangaId: chapter.mangaId,
                    published: published,
                    number: chapter.attributes["chapter"] as? String,
                    title: chapter.attributes["title"] as? String
                )
            )
        }

        guard !fresh.isEmpty else {
            defaults.set(latest, forKey: watermarkKey)
            return true
        }

        let formatter = ISO8601DateFormatter()
        let newest = fresh.sorted { $0.published > $1.published }.prefix(3)
        for item in newest {
            if let date = formatter.date(from: item.published), date > Date() { continue }
            let content = UNMutableNotificationContent()
            content.title = titles[item.mangaId] ?? "New chapter"
            var body = item.number.map { "Chapter \($0) is out" } ?? "A new chapter is out"
            if let title = item.title, !title.isEmpty { body += " · \(title)" }
            content.body = body
            content.sound = .default
            content.userInfo = ["mangaId": item.mangaId, "chapterId": item.chapterId]
            let request = UNNotificationRequest(
                identifier: "chapter-\(item.chapterId)",
                content: content,
                trigger: nil
            )
            try? await UNUserNotificationCenter.current().add(request)
        }
        defaults.set(latest, forKey: watermarkKey)
        return true
    }
}
