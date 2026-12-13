import Foundation
import HealthKit
import UIKit

@MainActor
final class HealthSyncManager: ObservableObject {
    @Published var isAvailable = HKHealthStore.isHealthDataAvailable()
    @Published var isAuthorized = false
    @Published var statusMessage = "未授权"

    private let healthStore = HKHealthStore()

    private var writeTypes: Set<HKSampleType> {
        var types: Set<HKSampleType> = [HKObjectType.workoutType()]
        if let energy = HKObjectType.quantityType(forIdentifier: .activeEnergyBurned) {
            types.insert(energy)
        }
        if let flights = HKObjectType.quantityType(forIdentifier: .flightsClimbed) {
            types.insert(flights)
        }
        return types
    }

    func refreshAuthorizationStatus() {
        guard isAvailable else {
            isAuthorized = false
            statusMessage = "当前设备不支持 HealthKit"
            return
        }
        let energyType = HKObjectType.quantityType(forIdentifier: .activeEnergyBurned)
        let status = energyType.map { healthStore.authorizationStatus(for: $0) }
        switch status {
        case .sharingAuthorized:
            isAuthorized = true
            statusMessage = "已授权写入苹果健康"
        case .sharingDenied:
            isAuthorized = false
            statusMessage = "已被拒绝（可在“健康”App 中重新开启）"
        default:
            isAuthorized = false
            statusMessage = "未授权（侧载免费签名可能被系统限制）"
        }
    }

    func requestAuthorization() async -> Bool {
        guard isAvailable else {
            statusMessage = "当前设备不支持 HealthKit"
            return false
        }
        do {
            try await healthStore.requestAuthorization(toShare: writeTypes, read: [])
            refreshAuthorizationStatus()
            return isAuthorized
        } catch {
            isAuthorized = false
            statusMessage = "权限请求失败：\(error.localizedDescription)"
            return false
        }
    }

    func saveWorkout(_ session: WorkoutSession) async -> Bool {
        guard isAvailable else {
            statusMessage = "当前设备不支持 HealthKit"
            return false
        }

        if !isAuthorized {
            _ = await requestAuthorization()
        }

        guard isAuthorized else {
            statusMessage = "未能写入苹果健康（免费侧载证书限制时，请改用快捷指令同步）"
            return false
        }

        let config = HKWorkoutConfiguration()
        config.activityType = .stairClimbing
        config.locationType = .indoor

        let builder = HKWorkoutBuilder(
            healthStore: healthStore,
            configuration: config,
            device: .local()
        )

        do {
            try await builder.beginCollection(at: session.startedAt)

            var samples: [HKSample] = []
            if session.estimatedCaloriesKcal > 0,
               let energyType = HKQuantityType.quantityType(forIdentifier: .activeEnergyBurned) {
                let energyQty = HKQuantity(unit: .kilocalorie(), doubleValue: session.estimatedCaloriesKcal)
                samples.append(
                    HKQuantitySample(
                        type: energyType,
                        quantity: energyQty,
                        start: session.startedAt,
                        end: session.endedAt
                    )
                )
            }

            if session.estimatedFloors >= 1.0,
               let flightsType = HKQuantityType.quantityType(forIdentifier: .flightsClimbed) {
                let flightsQty = HKQuantity(unit: .count(), doubleValue: session.estimatedFloors)
                samples.append(
                    HKQuantitySample(
                        type: flightsType,
                        quantity: flightsQty,
                        start: session.startedAt,
                        end: session.endedAt
                    )
                )
            }

            if !samples.isEmpty {
                try await builder.addSamples(samples)
            }

            try await builder.endCollection(at: session.endedAt)
            try await builder.finishWorkout()
            statusMessage = "已成功同步到苹果健康"
            return true
        } catch {
            statusMessage = "写入健康失败：\(error.localizedDescription)"
            return false
        }
    }

    func openShortcutSync(for session: WorkoutSession) {
        let kcal = Int(round(session.estimatedCaloriesKcal))
        let minutes = max(1, Int(round(Double(session.activeDurationSeconds) / 60.0)))
        let payload = "\(kcal)|\(minutes)"
        guard let encoded = payload.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "shortcuts://run-shortcut?name=StepperSync&input=text&text=\(encoded)") else {
            return
        }
        UIApplication.shared.open(url)
    }
}
