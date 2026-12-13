import Foundation

enum ClimbingPhase: String, Codable {
    case idle = "待机"
    case climbing = "爬楼中"
    case waiting = "暂停/等电梯"
    case elevatorDown = "电梯下行中"
}

struct ClimbSet: Identifiable, Codable, Equatable {
    var id: Int { setIndex }
    let setIndex: Int
    let steps: Int
    let estimatedFloors: Double
    let durationSeconds: Int
    let startedAt: Date
    let endedAt: Date
}

struct WorkoutSession: Identifiable, Codable, Equatable {
    let id: UUID
    let startedAt: Date
    let endedAt: Date
    let activeDurationSeconds: Int
    let totalDurationSeconds: Int
    let totalSteps: Int
    let estimatedFloors: Double
    let estimatedCaloriesKcal: Double
    let extraLoadKg: Double
    let sets: [ClimbSet]
}

struct CalibrationConfig: Codable, Equatable {
    var stepsPerFloor: Int = 18
    var metersPerFloor: Double = 3.0
    var userWeightKg: Double = 70.0
    var extraLoadKg: Double = 0.0
    var autoSplitSeconds: Int = 15
    var elevatorDownThresholdG: Double = -0.02
    var hapticEnabled: Bool = true
    var syncToAppleHealth: Bool = true
}
