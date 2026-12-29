import SwiftUI
import UIKit

@main @MainActor final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey:Any]? = nil) -> Bool {
        TipStore.shared.listen()
        _ = Radio.shared
        return true
    }
}

// La raíz es UIKit. Cada ventana publica su propio ciclo de vida para que
// los controles SwiftUI puedan distinguir una pausa de una escena inactiva.
@MainActor private final class WindowActivity: ObservableObject {
    @Published var phase: ScenePhase = .inactive
}

private struct WindowContent: View {
    @ObservedObject var activity: WindowActivity

    var body: some View {
        OnAir()
            .environmentObject(Radio.shared)
            .environmentObject(TipStore.shared)
            .environment(\.scenePhase, activity.phase)
    }
}

@MainActor final class MainScene: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private let activity = WindowActivity()
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let win = UIWindow(windowScene:scene)
        win.rootViewController = UIHostingController(rootView:WindowContent(activity:activity))
        window = win
        win.makeKeyAndVisible()
    }
    func sceneDidBecomeActive(_ scene: UIScene) { activity.phase = .active }
    func sceneWillResignActive(_ scene: UIScene) { activity.phase = .inactive }
    func sceneWillEnterForeground(_ scene: UIScene) { activity.phase = .inactive }
    func sceneDidEnterBackground(_ scene: UIScene) {
        activity.phase = .background
        Radio.shared.persist()
    }
    func sceneDidDisconnect(_ scene: UIScene) { activity.phase = .background }
}
