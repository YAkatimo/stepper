import Foundation
import CoreMotion
import UIKit
import Combine

@MainActor
final class StairWorkoutManager: ObservableObject {
    @Published var phase: ClimbingPhase = .idle
    @Published var isRunning = false
    @Published var isPausedManually = false

    @Published var activeDurationSeconds = 0
    @Published var totalDurationSeconds = 0
    @Published var currentSetIndex = 1
    @Published var currentSetSteps = 0
    @Published var totalSteps = 0
    @Published var completedSets: [ClimbSet] = []
    @Published var estimatedTotalFloors = 0.0
    @Published var estimatedCaloriesKcal = 0.0

    @Published var relativeAltitudeMeters = 0.0
    @Published var verticalAccelG = 0.0
    @Published var accelWaveform: [Double] = []
    @Published var hasAltimeter = CMAltimeter.isRelativeAltitudeAvailable()
    @Published var hasPedometer = CMPedometer.isStepCountingAvailable()

    private let pedometer = CMPedometer()
    private let altimeter = CMAltimeter()
    private let motionManager = CMMotionManager()

    private var store: WorkoutStore?
    private var healthSync: HealthSyncManager?
    private var timer: Timer?
    private var workoutStartDate = Date()
    private var currentSetStartDate = Date()
    private var currentSetActiveSeconds = 0
    private var lastStepDate: Date?
    private var lastReportedFloor = 0
    private var basePedometerSteps = 0
    private var basePedometerFloors = 0
    private var elevatorPulseStart: Date?

    private let impactLight = UIImpactFeedbackGenerator(style: .light)
    private let impactMedium = UIImpactFeedbackGenerator(style: .medium)
    private let notifyFeedback = UINotificationFeedbackGenerator()

    func attach(store: WorkoutStore, healthSync: HealthSyncManager) {
        self.store = store
        self.healthSync = healthSync
    }

    func startCalibrationPreview() {
        guard !isRunning else { return }
        startMotionUpdates()
        startAltimeterUpdates()
    }

    func stopCalibrationPreview() {
        guard !isRunning else { return }
        motionManager.stopDeviceMotionUpdates()
        altimeter.stopRelativeAltitudeUpdates()
    }

    func startWorkout() {
        guard !isRunning else { return }
        let now = Date()
        workoutStartDate = now
        currentSetStartDate = now
        activeDurationSeconds = 0
        totalDurationSeconds = 0
        currentSetIndex = 1
        currentSetSteps = 0
        currentSetActiveSeconds = 0
        totalSteps = 0
        completedSets = []
        estimatedTotalFloors = 0.0
        estimatedCaloriesKcal = 0.0
        lastReportedFloor = 0
        basePedometerSteps = 0
        basePedometerFloors = 0
        lastStepDate = nil
        elevatorPulseStart = nil

        isRunning = true
        isPausedManually = false
        phase = .waiting

        startPedometerUpdates(from: now)
        startAltimeterUpdates()
        startMotionUpdates()

        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.onTick()
            }
        }
    }

    func togglePause() {
        guard isRunning else { return }
        isPausedManually.toggle()
        if isPausedManually {
            phase = .waiting
            elevatorPulseStart = nil
        }
    }

    func completeCurrentSetManually() {
        guard isRunning, currentSetSteps >= 5 else { return }
        finalizeCurrentSet(at: Date())
        phase = .waiting
    }

    func stopWorkout() {
        guard isRunning else { return }
        let now = Date()
        if currentSetSteps >= 5 {
            finalizeCurrentSet(at: now)
        }

        if totalSteps > 0, let store {
            let session = WorkoutSession(
                id: UUID(),
                startedAt: workoutStartDate,
                endedAt: now,
                activeDurationSeconds: activeDurationSeconds,
                totalDurationSeconds: totalDurationSeconds,
                totalSteps: totalSteps,
                estimatedFloors: estimatedTotalFloors,
                estimatedCaloriesKcal: estimatedCaloriesKcal,
                extraLoadKg: store.config.extraLoadKg,
                sets: completedSets
            )
            store.addSession(session)
            if store.config.syncToAppleHealth, let healthSync {
                Task {
                    _ = await healthSync.saveWorkout(session)
                }
            }
        }

        timer?.invalidate()
        timer = nil
        pedometer.stopUpdates()
        altimeter.stopRelativeAltitudeUpdates()
        motionManager.stopDeviceMotionUpdates()

        isRunning = false
        isPausedManually = false
        phase = .idle
    }

    private func startPedometerUpdates(from start: Date) {
        guard CMPedometer.isStepCountingAvailable() else { return }
        pedometer.startUpdates(from: start) { [weak self] data, _ in
            guard let data else { return }
            Task { @MainActor in
                self?.handlePedometerData(data)
            }
        }
    }

    private func handlePedometerData(_ data: CMPedometerData) {
        guard isRunning, !isPausedManually else { return }
        let cumulativeSteps = data.numberOfSteps.intValue
        let delta = max(0, cumulativeSteps - totalSteps)
        guard delta > 0 else { return }

        let now = Date()
        if phase == .elevatorDown || (phase == .waiting && currentSetSteps == 0 && !completedSets.isEmpty) {
            currentSetStartDate = now
            triggerHaptic(.newSet)
        }
        phase = .climbing
        lastStepDate = now

        totalSteps = cumulativeSteps
        currentSetSteps += delta

        let stepsPerFloor = max(1, store?.config.stepsPerFloor ?? 18)
        let altFloors = data.floorsAscended?.doubleValue ?? 0.0
        let stepFloors = Double(totalSteps) / Double(stepsPerFloor)
        estimatedTotalFloors = altFloors > 0 ? max(altFloors, stepFloors * 0.5) : stepFloors

        let wholeFloor = Int(estimatedTotalFloors)
        if wholeFloor > lastReportedFloor {
            lastReportedFloor = wholeFloor
            triggerHaptic(.floorMilestone)
        }
        recalculateCalories()
    }

    private func startAltimeterUpdates() {
        guard CMAltimeter.isRelativeAltitudeAvailable() else { return }
        altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] data, _ in
            guard let data else { return }
            self?.relativeAltitudeMeters = data.relativeAltitude.doubleValue
        }
    }

    private func startMotionUpdates() {
        guard motionManager.isDeviceMotionAvailable else { return }
        motionManager.deviceMotionUpdateInterval = 0.02
        motionManager.startDeviceMotionUpdates(to: .main) { [weak self] motion, _ in
            guard let self, let motion else { return }
            // Project userAcceleration (in G) onto gravity vector; invert so upward = positive
            let g = motion.gravity
            let a = motion.userAcceleration
            let rawVert = -(a.x * g.x + a.y * g.y + a.z * g.z)
            self.verticalAccelG = 0.15 * rawVert + 0.85 * self.verticalAccelG

            self.accelWaveform.append(self.verticalAccelG)
            if self.accelWaveform.count > 100 {
                self.accelWaveform.removeFirst(self.accelWaveform.count - 100)
            }

            if self.isRunning && !self.isPausedManually {
                self.checkElevatorPulse(verticalG: self.verticalAccelG)
            }
        }
    }

    private func checkElevatorPulse(verticalG: Double) {
        let now = Date()
        let noRecentSteps = lastStepDate == nil || now.timeIntervalSince(lastStepDate!) >= 1.5
        let threshold = store?.config.elevatorDownThresholdG ?? -0.02

        if phase == .waiting && noRecentSteps {
            if verticalG <= threshold {
                if let start = elevatorPulseStart {
                    if now.timeIntervalSince(start) >= 0.25 {
                        phase = .elevatorDown
                        elevatorPulseStart = nil
                        triggerHaptic(.elevator)
                        if currentSetSteps >= 5 {
                            finalizeCurrentSet(at: now)
                        }
                    }
                } else {
                    elevatorPulseStart = now
                }
            } else {
                elevatorPulseStart = nil
            }
        } else {
            elevatorPulseStart = nil
        }
    }

    private func onTick() {
        guard isRunning else { return }
        let now = Date()
        totalDurationSeconds = max(0, Int(now.timeIntervalSince(workoutStartDate)))

        guard !isPausedManually else { return }
        if phase == .climbing {
            activeDurationSeconds += 1
            currentSetActiveSeconds += 1
            recalculateCalories()

            if let last = lastStepDate, now.timeIntervalSince(last) >= 4.0 {
                phase = .waiting
            }
        } else if phase == .waiting,
                  currentSetSteps >= 5,
                  let last = lastStepDate {
            let autoSplit = Double(store?.config.autoSplitSeconds ?? 15)
            if now.timeIntervalSince(last) >= autoSplit {
                finalizeCurrentSet(at: now)
            }
        }
    }

    private func finalizeCurrentSet(at endDate: Date) {
        let stepsPerFloor = max(1, store?.config.stepsPerFloor ?? 18)
        let set = ClimbSet(
            setIndex: currentSetIndex,
            steps: currentSetSteps,
            estimatedFloors: Double(currentSetSteps) / Double(stepsPerFloor),
            durationSeconds: max(1, currentSetActiveSeconds),
            startedAt: currentSetStartDate,
            endedAt: endDate
        )
        completedSets.append(set)
        currentSetIndex += 1
        currentSetSteps = 0
        currentSetActiveSeconds = 0
    }

    private func recalculateCalories() {
        guard totalSteps > 0, activeDurationSeconds > 0 else {
            estimatedCaloriesKcal = 0
            return
        }
        let weight = store?.config.userWeightKg ?? 70.0
        let load = max(0.0, store?.config.extraLoadKg ?? 0.0)
        let hours = Double(activeDurationSeconds) / 3600.0
        estimatedCaloriesKcal = 8.5 * (weight + load) * hours
    }

    private enum HapticType { case floorMilestone, elevator, newSet }

    private func triggerHaptic(_ type: HapticType) {
        guard store?.config.hapticEnabled ?? true else { return }
        switch type {
        case .floorMilestone:
            impactLight.impactOccurred()
        case .elevator:
            notifyFeedback.notificationOccurred(.success)
        case .newSet:
            impactMedium.impactOccurred()
        }
    }
}
