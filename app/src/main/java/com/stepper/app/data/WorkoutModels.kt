package com.stepper.app.data

enum class ClimbingPhase(val label: String) {
    IDLE("待机"),
    CLIMBING("爬楼中"),
    WAITING("暂停/等电梯"),
    ELEVATOR_DOWN("电梯下行中")
}

data class ClimbSet(
    val setIndex: Int,
    val steps: Int,
    val estimatedFloors: Float,
    val durationSeconds: Long,
    val startedAtMillis: Long,
    val endedAtMillis: Long
)

data class WorkoutSession(
    val id: String,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val activeDurationSeconds: Long,
    val totalDurationSeconds: Long,
    val totalSteps: Int,
    val estimatedFloors: Float,
    val estimatedCaloriesKcal: Float,
    val extraLoadKg: Float = 0f,
    val sets: List<ClimbSet>
)

data class CalibrationConfig(
    val stepsPerFloor: Int = 18,
    val userWeightKg: Float = 70f,
    val extraLoadKg: Float = 0f,
    val inactivityToWaitMs: Long = 4000L,
    val inactivityToCompleteSetMs: Long = 15000L,
    val elevatorDownThresholdMps2: Float = -0.18f,
    val elevatorBrakeThresholdMps2: Float = 0.18f,
    val elevatorPulseMinDurationMs: Long = 200L,
    val minStepsToCompleteSet: Int = 5,
    val minStepsToStartSet: Int = 3,
    val hapticEnabled: Boolean = true
)

data class SensorCapabilities(
    val hasAccelerometer: Boolean = false,
    val hasLinearAcceleration: Boolean = false,
    val hasGravity: Boolean = false,
    val hasStepDetector: Boolean = false,
    val hasBarometer: Boolean = false
)

data class WorkoutSnapshot(
    val phase: ClimbingPhase = ClimbingPhase.IDLE,
    val isRunning: Boolean = false,
    val isPausedManually: Boolean = false,
    val activeDurationSeconds: Long = 0L,
    val totalDurationSeconds: Long = 0L,
    val currentSetIndex: Int = 1,
    val currentSetSteps: Int = 0,
    val totalSteps: Int = 0,
    val completedSets: List<ClimbSet> = emptyList(),
    val estimatedTotalFloors: Float = 0f,
    val currentCadenceSpm: Int = 0,
    val estimatedCaloriesKcal: Float = 0f,
    val extraLoadKg: Float = 0f,
    val verticalAccelMps2: Float = 0f,
    val elevatorBrakeDetected: Boolean = false,
    val capabilities: SensorCapabilities = SensorCapabilities()
)
