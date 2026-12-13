import SwiftUI

@main
struct StepperApp: App {
    @StateObject private var store = WorkoutStore()
    @StateObject private var manager = StairWorkoutManager()
    @StateObject private var healthSync = HealthSyncManager()

    var body: some Scene {
        WindowGroup {
            TabView {
                WorkoutView()
                    .tabItem {
                        Label("锻炼", systemImage: "figure.stairs")
                    }
                HistoryView()
                    .tabItem {
                        Label("记录", systemImage: "clock.arrow.circlepath")
                    }
                CalibrationView()
                    .tabItem {
                        Label("校准", systemImage: "slider.horizontal.3")
                    }
            }
            .environmentObject(store)
            .environmentObject(manager)
            .environmentObject(healthSync)
            .preferredColorScheme(.dark)
            .onAppear {
                manager.attach(store: store, healthSync: healthSync)
                healthSync.refreshAuthorizationStatus()
            }
        }
    }
}
