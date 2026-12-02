import SwiftUI
import UIKit
import Shared

/// Hosts the shared Compose Multiplatform root inside the existing SwiftUI app.
struct ComposeHostView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        Main_iosKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
