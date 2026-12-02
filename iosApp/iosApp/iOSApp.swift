import SwiftUI

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ZStack {
                Color.black.ignoresSafeArea()
                ComposeHostView()
                    .ignoresSafeArea()
            }
        }
    }
}
