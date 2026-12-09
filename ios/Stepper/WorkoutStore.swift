import Foundation

final class WorkoutStore: ObservableObject {
    @Published var sessions: [WorkoutSession] = []
    @Published var config: CalibrationConfig = CalibrationConfig()

    private let configKey = "stepper_ios_config_v1"
    private let sessionsFileURL: URL

    init() {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        sessionsFileURL = docs.appendingPathComponent("workouts.json")
        loadConfig()
        loadSessions()
    }

    func saveConfig() {
        if let data = try? JSONEncoder().encode(config) {
            UserDefaults.standard.set(data, forKey: configKey)
        }
    }

    func addSession(_ session: WorkoutSession) {
        sessions.insert(session, at: 0)
        persistSessions()
    }

    func deleteSession(id: UUID) {
        sessions.removeAll { $0.id == id }
        persistSessions()
    }

    private func loadConfig() {
        if let data = UserDefaults.standard.data(forKey: configKey),
           let decoded = try? JSONDecoder().decode(CalibrationConfig.self, from: data) {
            config = decoded
        }
    }

    private func loadSessions() {
        guard let data = try? Data(contentsOf: sessionsFileURL),
              let decoded = try? JSONDecoder().decode([WorkoutSession].self, from: data) else {
            return
        }
        sessions = decoded.sorted { $0.startedAt > $1.startedAt }
    }

    private func persistSessions() {
        if let data = try? JSONEncoder().encode(sessions) {
            try? data.write(to: sessionsFileURL, options: .atomic)
        }
    }
}
