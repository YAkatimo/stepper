import Foundation
import CoreMotion
import UIKit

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
    private var lastTickDate = Date()
    private var lastStepDate: Date?
    private var lastReportedFloor = 0

    // Positive-only climb accumulation (works even when starting from negative altitude)
    private var lastAltimeterAltitude: Double?
    private var totalClimbMeters = 0.0
    private var currentSetClimbMeters = 0.0
    private var waitPeakAltitude: Double?

    private let impactLight = UIImpactFeedbackGenerator(style: .light)
    private let impactMedium = UIImpactFeedbackGenerator(style: .medium)
    private let notifyFeedback = UINotificationFeedbackGenerator()

    func attach(store: WorkoutStore, healthSync: HealthSyncManager) {
        self.store = store
        self.healthSync = healthSync
    }

    /// Only runs high-frequency motion updates while CalibrationView is visible to save battery.
    func startCalibrationPreview() {
        startMotionPreviewUpdates()
        if !isRunning {
            startAltimeterUpdates()
        }
    }

    func stopCalibrationPreview() {
        motionManager.stopDeviceMotionUpdates()
        if !isRunning {
            altimeter.stopRelativeAltitudeUpdates()
        }
    }

    func startWorkout() {
        guard !isRunning else { return }
        let now = Date()
        workoutStartDate = now
        currentSetStartDate = now
        lastTickDate = now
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
        lastStepDate = nil

        lastAltimeterAltitude = nil
        totalClimbMeters = 0.0
        currentSetClimbMeters = 0.0
        waitPeakAltitude = nil
        relativeAltitudeMeters = 0.0

        isRunning = true
        isPausedManually = false
        phase = .waiting

        // Low-power hardware coprocessor + barometer only (no 50Hz gyro during workout!)
        startPedometerUpdates(from: now)
        startAltimeterUpdates()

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
        lastTickDate = Date()
        if isPausedManually {
            phase = .waiting
        }
    }

    func completeCurrentSetManually() {
        guard isRunning, (currentSetSteps >= 5 || currentSetClimbMeters >= 1.5) else { return }
        finalizeCurrentSet(at: Date())
        phase = .waiting
    }

    func stopWorkout() {
        guard isRunning else { return }
        let now = Date()
        if currentSetSteps >= 5 || currentSetClimbMeters >= 1.5 {
            finalizeCurrentSet(at: now)
        }

        if (totalSteps > 0 || totalClimbMeters > 0.5), let store {
            let session = WorkoutSession(
                id: UUID(),
                startedAt: workoutStartDate,
                endedAt: now,
                activeDurationSeconds: effectiveActiveSeconds(),
                totalDurationSeconds: max(1, Int(now.timeIntervalSince(workoutStartDate))),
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
            waitPeakAltitude = nil
            triggerHaptic(.newSet)
        }
        phase = .climbing
        lastStepDate = now

        totalSteps = cumulativeSteps
        currentSetSteps += delta

        // Fallback if device lacks barometer
        if !hasAltimeter {
            let stepsPerFloor = max(1, store?.config.stepsPerFloor ?? 18)
            estimatedTotalFloors = Double(totalSteps) / Double(stepsPerFloor)
            checkFloorMilestone()
        }
        recalculateCalories()
    }

    private func startAltimeterUpdates() {
        guard CMAltimeter.isRelativeAltitudeAvailable() else { return }
        altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] data, _ in
            guard let self, let data else { return }
            let alt = data.relativeAltitude.doubleValue
            self.relativeAltitudeMeters = alt

            guard self.isRunning, !self.isPausedManually else { return }
            self.handleAltitudeSample(alt)
        }
    }

    private func handleAltitudeSample(_ alt: Double) {
        guard let prev = lastAltimeterAltitude else {
            lastAltimeterAltitude = alt
            return
        }

        let delta = alt - prev
        // Filter tiny barometer jitter (< 0.25m)
        if abs(delta) < 0.25 {
            return
        }
        lastAltimeterAltitude = alt

        let now = Date()
        let hasRecentStep = lastStepDate.map { now.timeIntervalSince($0) <= 6.0 } ?? false

        if delta > 0 {
            // Positive climb delta works from ANY altitude (including negative values!)
            if hasRecentStep || phase == .climbing {
                totalClimbMeters += delta
                currentSetClimbMeters += delta

                let metersPerFloor = max(1.0, store?.config.metersPerFloor ?? 3.0)
                estimatedTotalFloors = totalClimbMeters / metersPerFloor
                checkFloorMilestone()
                recalculateCalories()
            }
        } else {
            // Altitude is dropping: detect elevator descent when standing still
            if !hasRecentStep {
                let peak = waitPeakAltitude ?? prev
                if alt > peak { waitPeakAltitude = alt }
                if (peak - alt) >= 2.0 && phase != .elevatorDown {
                    phase = .elevatorDown
                    triggerHaptic(.elevator)
                    if currentSetSteps >= 5 || currentSetClimbMeters >= 1.5 {
                        finalizeCurrentSet(at: now)
                    }
                }
            }
        }
    }

    private func startMotionPreviewUpdates() {
        guard motionManager.isDeviceMotionAvailable else { return }
        motionManager.deviceMotionUpdateInterval = 0.05 // 20Hz only in Calibration tab
        motionManager.startDeviceMotionUpdates(to: .main) { [weak self] motion, _ in
            guard let self, let motion else { return }
            let g = motion.gravity
            let a = motion.userAcceleration
            let rawVert = -(a.x * g.x + a.y * g.y + a.z * g.z)
            self.verticalAccelG = 0.15 * rawVert + 0.85 * self.verticalAccelG

            self.accelWaveform.append(self.verticalAccelG)
            if self.accelWaveform.count > 100 {
                self.accelWaveform.removeFirst(self.accelWaveform.count - 100)
            }
        }
    }

    private func onTick() {
        guard isRunning else { return }
        let now = Date()
        let tickDelta = max(0, Int(now.timeIntervalSince(lastTickDate)))
        lastTickDate = now
        totalDurationSeconds = max(0, Int(now.timeIntervalSince(workoutStartDate)))

        guard !isPausedManually else { return }
        if phase == .climbing {
            let addSec = min(tickDelta, 5) // avoid huge jump if woken from background
            activeDurationSeconds += addSec
            currentSetActiveSeconds += addSec
            recalculateCalories()

            if let last = lastStepDate, now.timeIntervalSince(last) >= 4.0 {
                phase = .waiting
                waitPeakAltitude = relativeAltitudeMeters
            }
        } else if phase == .waiting,
                  (currentSetSteps >= 5 || currentSetClimbMeters >= 1.5),
                  let last = lastStepDate {
            let autoSplit = Double(store?.config.autoSplitSeconds ?? 15)
            if now.timeIntervalSince(last) >= autoSplit {
                finalizeCurrentSet(at: now)
            }
        }
    }

    private func finalizeCurrentSet(at endDate: Date) {
        let setFloors: Double
        if hasAltimeter && currentSetClimbMeters > 0 {
            let metersPerFloor = max(1.0, store?.config.metersPerFloor ?? 3.0)
            setFloors = currentSetClimbMeters / metersPerFloor
        } else {
            let stepsPerFloor = max(1, store?.config.stepsPerFloor ?? 18)
            setFloors = Double(currentSetSteps) / Double(stepsPerFloor)
        }

        let setDuration = max(1, currentSetActiveSeconds > 0 ? currentSetActiveSeconds : Int(Double(currentSetSteps) / 1.8))
        let set = ClimbSet(
            setIndex: currentSetIndex,
            steps: currentSetSteps,
            estimatedFloors: setFloors,
            durationSeconds: setDuration,
            startedAt: currentSetStartDate,
            endedAt: endDate
        )
        completedSets.append(set)
        currentSetIndex += 1
        currentSetSteps = 0
        currentSetClimbMeters = 0.0
        currentSetActiveSeconds = 0
    }

    private func checkFloorMilestone() {
        let wholeFloor = Int(estimatedTotalFloors)
        if wholeFloor > lastReportedFloor {
            lastReportedFloor = wholeFloor
            triggerHaptic(.floorMilestone)
        }
    }

    private func effectiveActiveSeconds() -> Int {
        let stepEstimated = Int(Double(totalSteps) / 1.8)
        return max(activeDurationSeconds, stepEstimated)
    }

    /// Physics-based stair climbing energy:
    /// Mechanical potential energy (m*g*h / ~22% human efficiency) + cardio/basal climbing cost.
    private func recalculateCalories() {
        guard totalSteps > 0 || totalClimbMeters > 0.5 else {
            estimatedCaloriesKcal = 0
            return
        }
        let weight = store?.config.userWeightKg ?? 70.0
        let load = max(0.0, store?.config.extraLoadKg ?? 0.0)
        let totalMassKg = weight + load

        let metersPerFloor = max(1.0, store?.config.metersPerFloor ?? 3.0)
        let climbMeters = hasAltimeter ? totalClimbMeters : (estimatedTotalFloors * metersPerFloor)

        let potentialKcal = (totalMassKg * 9.81 * climbMeters) / (4184.0 * 0.22)
        let activeHours = Double(effectiveActiveSeconds()) / 3600.0
        let cardioBaseKcal = 2.0 * totalMassKg * activeHours

        estimatedCaloriesKcal = potentialKcal + cardioBaseKcal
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
