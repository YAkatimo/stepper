package com.stepper.app.sensor

import com.stepper.app.data.CalibrationConfig
import com.stepper.app.data.ClimbSet
import com.stepper.app.data.ClimbingPhase
import com.stepper.app.data.SensorCapabilities
import com.stepper.app.data.WorkoutSession
import com.stepper.app.data.WorkoutSnapshot
import java.util.UUID

sealed interface StateEvent {
    data class FloorMilestone(val floor: Int) : StateEvent
    data object ElevatorDetected : StateEvent
    data class SetCompleted(val set: ClimbSet) : StateEvent
    data class NewSetStarted(val setIndex: Int) : StateEvent
}

/**
 * Pure state machine for stair climbing + elevator descent detection.
 * Deterministic and time-injected so it can be unit-tested without Android dependencies.
 */
class StairStateMachine(
    initialConfig: CalibrationConfig = CalibrationConfig(),
    private var capabilities: SensorCapabilities = SensorCapabilities()
) {
    private var config = initialConfig

    private var phase = ClimbingPhase.IDLE
    private var isRunning = false
    private var isPausedManually = false

    private var workoutStartMs = 0L
    private var lastTickMs = 0L
    private var activeDurationMs = 0L

    private var currentSetIndex = 1
    private var currentSetSteps = 0
    private var currentSetStartMs = 0L
    private var currentSetActiveMs = 0L
    private var totalSteps = 0
    private var lastWholeFloorReported = 0

    private val completedSets = mutableListOf<ClimbSet>()
    private val recentStepTimestamps = ArrayDeque<Long>()

    private var lastStepMs = 0L
    private var pendingNewSetSteps = 0

    private var elevatorDownPulseStartMs: Long? = null
    private var elevatorBrakeDetected = false
    private var lastVerticalAccel = 0f

    fun updateConfig(newConfig: CalibrationConfig) {
        config = newConfig
    }

    fun updateCapabilities(newCapabilities: SensorCapabilities) {
        capabilities = newCapabilities
    }

    fun startWorkout(nowMs: Long): List<StateEvent> {
        phase = ClimbingPhase.WAITING
        isRunning = true
        isPausedManually = false
        workoutStartMs = nowMs
        lastTickMs = nowMs
        activeDurationMs = 0L

        currentSetIndex = 1
        currentSetSteps = 0
        currentSetStartMs = nowMs
        currentSetActiveMs = 0L
        totalSteps = 0
        lastWholeFloorReported = 0
        completedSets.clear()
        recentStepTimestamps.clear()

        lastStepMs = 0L
        pendingNewSetSteps = 0
        elevatorDownPulseStartMs = null
        elevatorBrakeDetected = false
        lastVerticalAccel = 0f
        return emptyList()
    }

    fun setManualPause(paused: Boolean, nowMs: Long) {
        if (!isRunning) return
        isPausedManually = paused
        lastTickMs = nowMs
        if (paused) {
            phase = ClimbingPhase.WAITING
            elevatorDownPulseStartMs = null
        }
    }

    fun onStepDetected(nowMs: Long): List<StateEvent> = onStepsDetected(1, nowMs)

    fun onStepsDetected(count: Int, nowMs: Long): List<StateEvent> {
        if (!isRunning || isPausedManually || count <= 0) return emptyList()
        val events = mutableListOf<StateEvent>()
        repeat(count) {
            events += processSingleStep(nowMs)
        }
        return events
    }

    private fun processSingleStep(nowMs: Long): List<StateEvent> {
        val events = mutableListOf<StateEvent>()

        when (phase) {
            ClimbingPhase.IDLE -> return emptyList()
            ClimbingPhase.WAITING -> {
                if (currentSetSteps == 0 && completedSets.isNotEmpty()) {
                    pendingNewSetSteps++
                    if (pendingNewSetSteps >= config.minStepsToStartSet) {
                        phase = ClimbingPhase.CLIMBING
                        currentSetStartMs = nowMs
                        events += StateEvent.NewSetStarted(currentSetIndex)
                        repeat(pendingNewSetSteps) { recordStep(nowMs, events) }
                        pendingNewSetSteps = 0
                    }
                } else {
                    if (currentSetSteps == 0) {
                        currentSetStartMs = nowMs
                    }
                    phase = ClimbingPhase.CLIMBING
                    recordStep(nowMs, events)
                }
            }
            ClimbingPhase.ELEVATOR_DOWN -> {
                pendingNewSetSteps++
                if (pendingNewSetSteps >= config.minStepsToStartSet) {
                    phase = ClimbingPhase.CLIMBING
                    elevatorBrakeDetected = false
                    elevatorDownPulseStartMs = null
                    currentSetStartMs = nowMs
                    events += StateEvent.NewSetStarted(currentSetIndex)
                    repeat(pendingNewSetSteps) { recordStep(nowMs, events) }
                    pendingNewSetSteps = 0
                }
            }
            ClimbingPhase.CLIMBING -> {
                recordStep(nowMs, events)
            }
        }

        lastStepMs = nowMs
        return events
    }

    fun onVerticalAcceleration(verticalAccelMps2: Float, nowMs: Long): List<StateEvent> {
        lastVerticalAccel = verticalAccelMps2
        if (!isRunning || isPausedManually) return emptyList()

        val events = mutableListOf<StateEvent>()
        val noRecentSteps = lastStepMs == 0L || (nowMs - lastStepMs) >= 1500L

        if (phase == ClimbingPhase.WAITING && noRecentSteps) {
            if (verticalAccelMps2 <= config.elevatorDownThresholdMps2) {
                val start = elevatorDownPulseStartMs
                if (start == null) {
                    elevatorDownPulseStartMs = nowMs
                } else if (nowMs - start >= config.elevatorPulseMinDurationMs) {
                    enterElevatorDown(nowMs, events)
                }
            } else {
                elevatorDownPulseStartMs = null
            }
        } else if (phase == ClimbingPhase.ELEVATOR_DOWN && noRecentSteps) {
            if (verticalAccelMps2 >= config.elevatorBrakeThresholdMps2) {
                elevatorBrakeDetected = true
            }
        } else {
            elevatorDownPulseStartMs = null
        }

        return events
    }

    fun onTick(nowMs: Long): List<StateEvent> {
        if (!isRunning) return emptyList()
        val delta = (nowMs - lastTickMs).coerceAtLeast(0L)
        lastTickMs = nowMs

        if (!isPausedManually) {
            if (phase == ClimbingPhase.CLIMBING) {
                activeDurationMs += delta
                currentSetActiveMs += delta

                if (lastStepMs > 0L && (nowMs - lastStepMs) >= config.inactivityToWaitMs) {
                    phase = ClimbingPhase.WAITING
                    elevatorDownPulseStartMs = null
                }
            } else if (phase == ClimbingPhase.WAITING &&
                currentSetSteps >= config.minStepsToCompleteSet &&
                lastStepMs > 0L &&
                (nowMs - lastStepMs) >= config.inactivityToCompleteSetMs
            ) {
                val events = mutableListOf<StateEvent>()
                finalizeCurrentSet(nowMs, events)
                pendingNewSetSteps = 0
                elevatorDownPulseStartMs = null
                pruneOldStepTimestamps(nowMs)
                return events
            }
        }

        pruneOldStepTimestamps(nowMs)
        return emptyList()
    }

    /**
     * Manual fallback: lets the user mark the current set complete and wait for the next set.
     */
    fun completeCurrentSetManually(nowMs: Long): List<StateEvent> {
        if (!isRunning || currentSetSteps < config.minStepsToCompleteSet) return emptyList()
        val events = mutableListOf<StateEvent>()
        finalizeCurrentSet(nowMs, events)
        phase = ClimbingPhase.WAITING
        pendingNewSetSteps = 0
        elevatorDownPulseStartMs = null
        return events
    }

    fun stopWorkout(nowMs: Long): WorkoutSession? {
        if (!isRunning) return null
        onTick(nowMs)
        val events = mutableListOf<StateEvent>()
        if (currentSetSteps >= config.minStepsToCompleteSet) {
            finalizeCurrentSet(nowMs, events)
        }
        val session = if (totalSteps > 0) {
            val snap = snapshot(nowMs)
            WorkoutSession(
                id = UUID.randomUUID().toString(),
                startedAtMillis = workoutStartMs,
                endedAtMillis = nowMs,
                activeDurationSeconds = snap.activeDurationSeconds,
                totalDurationSeconds = snap.totalDurationSeconds,
                totalSteps = snap.totalSteps,
                estimatedFloors = snap.estimatedTotalFloors,
                estimatedCaloriesKcal = snap.estimatedCaloriesKcal,
                extraLoadKg = snap.extraLoadKg,
                sets = completedSets.toList()
            )
        } else {
            null
        }

        isRunning = false
        isPausedManually = false
        phase = ClimbingPhase.IDLE
        return session
    }

    fun snapshot(nowMs: Long): WorkoutSnapshot {
        pruneOldStepTimestamps(nowMs)
        val totalElapsedSec = if (isRunning) ((nowMs - workoutStartMs).coerceAtLeast(0L) / 1000L) else 0L
        val activeSec = activeDurationMs / 1000L
        val floors = totalSteps.toFloat() / config.stepsPerFloor.coerceAtLeast(1)
        val cadenceSpm = recentStepTimestamps.size * 6 // 10s window * 6 = steps/min
        val calories = estimateCalories(activeSec, totalSteps)

        return WorkoutSnapshot(
            phase = phase,
            isRunning = isRunning,
            isPausedManually = isPausedManually,
            activeDurationSeconds = activeSec,
            totalDurationSeconds = totalElapsedSec,
            currentSetIndex = currentSetIndex,
            currentSetSteps = currentSetSteps,
            totalSteps = totalSteps,
            completedSets = completedSets.toList(),
            estimatedTotalFloors = floors,
            currentCadenceSpm = cadenceSpm,
            estimatedCaloriesKcal = calories,
            extraLoadKg = config.extraLoadKg,
            verticalAccelMps2 = lastVerticalAccel,
            elevatorBrakeDetected = elevatorBrakeDetected,
            capabilities = capabilities
        )
    }

    private fun recordStep(nowMs: Long, events: MutableList<StateEvent>) {
        currentSetSteps++
        totalSteps++
        recentStepTimestamps.addLast(nowMs)
        pruneOldStepTimestamps(nowMs)

        val currentWholeFloor = totalSteps / config.stepsPerFloor.coerceAtLeast(1)
        if (currentWholeFloor > lastWholeFloorReported) {
            lastWholeFloorReported = currentWholeFloor
            events += StateEvent.FloorMilestone(currentWholeFloor)
        }
    }

    private fun enterElevatorDown(nowMs: Long, events: MutableList<StateEvent>) {
        phase = ClimbingPhase.ELEVATOR_DOWN
        elevatorBrakeDetected = false
        elevatorDownPulseStartMs = null
        pendingNewSetSteps = 0
        events += StateEvent.ElevatorDetected

        if (currentSetSteps >= config.minStepsToCompleteSet) {
            finalizeCurrentSet(nowMs, events)
        }
    }

    private fun finalizeCurrentSet(nowMs: Long, events: MutableList<StateEvent>) {
        val set = ClimbSet(
            setIndex = currentSetIndex,
            steps = currentSetSteps,
            estimatedFloors = currentSetSteps.toFloat() / config.stepsPerFloor.coerceAtLeast(1),
            durationSeconds = (currentSetActiveMs / 1000L).coerceAtLeast(1L),
            startedAtMillis = currentSetStartMs,
            endedAtMillis = nowMs
        )
        completedSets += set
        events += StateEvent.SetCompleted(set)
        currentSetIndex++
        currentSetSteps = 0
        currentSetActiveMs = 0L
    }

    private fun pruneOldStepTimestamps(nowMs: Long) {
        val cutoff = nowMs - 10_000L
        while (recentStepTimestamps.isNotEmpty() && recentStepTimestamps.first() < cutoff) {
            recentStepTimestamps.removeFirst()
        }
    }

    /**
     * Stair climbing MET ~ 8.0-8.8. Uses active duration combined with step volume.
     * kcal = MET * weightKg * (activeHours)
     */
    private fun estimateCalories(activeSec: Long, steps: Int): Float {
        if (steps <= 0 || activeSec <= 0L) return 0f
        val hours = activeSec / 3600f
        val met = 8.5f
        val totalMassKg = config.userWeightKg + config.extraLoadKg.coerceAtLeast(0f)
        return met * totalMassKg * hours
    }
}
