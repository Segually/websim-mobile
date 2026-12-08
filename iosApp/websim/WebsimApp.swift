import SwiftUI

@main
struct WebsimApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all) // the Compose UI lays itself out inside the safe area
        }
    }
}
