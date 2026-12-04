import AppIntents

/// Siri and the Shortcuts app: "Continue reading in Nori", "New chapters in Nori", "Surprise me in Nori".
/// Each opens the app and hands the same quick-action the home-screen shortcuts use to the Kotlin side.
@available(iOS 16.0, *)
struct ContinueReadingIntent: AppIntent {
    static var title: LocalizedStringResource = "Continue reading"
    static var description = IntentDescription("Opens Nori where you left off.")
    static var openAppWhenRun: Bool = true

    @MainActor
    func perform() async throws -> some IntentResult {
        QuickActionBridge.deliver(kind: "continue")
        return .result()
    }
}

@available(iOS 16.0, *)
struct NewChaptersIntent: AppIntent {
    static var title: LocalizedStringResource = "New chapters"
    static var description = IntentDescription("Opens the new chapters from your library.")
    static var openAppWhenRun: Bool = true

    @MainActor
    func perform() async throws -> some IntentResult {
        QuickActionBridge.deliver(kind: "updates")
        return .result()
    }
}

@available(iOS 16.0, *)
struct SurpriseIntent: AppIntent {
    static var title: LocalizedStringResource = "Surprise me"
    static var description = IntentDescription("Opens a random story from any source.")
    static var openAppWhenRun: Bool = true

    @MainActor
    func perform() async throws -> some IntentResult {
        QuickActionBridge.deliver(kind: "surprise")
        return .result()
    }
}

@available(iOS 16.0, *)
struct NoriShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ContinueReadingIntent(),
            phrases: ["Continue reading in \(.applicationName)", "Resume \(.applicationName)"],
            shortTitle: "Continue reading",
            systemImageName: "play.fill"
        )
        AppShortcut(
            intent: NewChaptersIntent(),
            phrases: ["New chapters in \(.applicationName)", "What's new in \(.applicationName)"],
            shortTitle: "New chapters",
            systemImageName: "bell"
        )
        AppShortcut(
            intent: SurpriseIntent(),
            phrases: ["Surprise me in \(.applicationName)", "Random story in \(.applicationName)"],
            shortTitle: "Surprise me",
            systemImageName: "dice"
        )
    }
}
