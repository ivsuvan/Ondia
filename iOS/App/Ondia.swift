import SwiftUI
import UIKit

@main @MainActor final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey:Any]? = nil) -> Bool {
        _ = Radio.shared
        return true
    }
}

@MainActor final class MainScene: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let win = UIWindow(windowScene:scene)
        win.rootViewController = UIHostingController(rootView:OnAir().environmentObject(Radio.shared))
        window = win
        win.makeKeyAndVisible()
    }
    func sceneDidEnterBackground(_ scene: UIScene) { Radio.shared.persist() }
}
