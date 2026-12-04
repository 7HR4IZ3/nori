import SwiftUI

@main
struct iOSApp: App {
    // Quick actions, notification taps, and the background chapter check live here.
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all)
        }
    }
}
