package com.stepper.app.sensor

import com.stepper.app.data.CalibrationConfig
import com.stepper.app.data.ClimbingPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StairStateMachineTest {

    @Test
    fun `vertical accel projection works regardless of tilted pocket orientation`() {
        val processor = VerticalAccelProcessor(ewmaAlpha = 1.0f)
        // Phone upside-down/tilted in pocket: gravity along -Y
        processor.updateGravity(0f, -9.81f, 0f)

        // Elevator starts going down -> upward reaction decreases -> linear accel along +Y
        // Wait: gravity vector points along -Y (upward reaction is -Y), so downward accel is +Y,
        // meaning dot(a_linear, g_hat) should be negative!
        val vertical = processor.processLinearAcceleration(0f, 0.8f, 0f)
        assertEquals(-0.8f, vertical, 0.01f)
    }

    @Test
    fun `climbing then elevator down then climbing again splits into two sets`() {
        val config = CalibrationConfig(
            stepsPerFloor = 10,
            inactivityToWaitMs = 3000L,
            elevatorDownThresholdMps2 = -0.35f,
            elevatorBrakeThresholdMps2 = 0.35f,
            elevatorPulseMinDurationMs = 200L,
            minStepsToCompleteSet = 5,
            minStepsToStartSet = 3
        )
        val sm = StairStateMachine(initialConfig = config)
        var t = 1_000_000L
        sm.startWorkout(t)

        // Set 1: climb 12 steps
        repeat(12) {
            t += 600L
            val events = sm.onStepDetected(t)
            sm.onTick(t)
            if (it == 9) {
                assertTrue(events.any { e -> e is StateEvent.FloorMilestone && e.floor == 1 })
            }
        }
        assertEquals(ClimbingPhase.CLIMBING, sm.snapshot(t).phase)
        assertEquals(1, sm.snapshot(t).currentSetIndex)

        // Stop at top floor for 3.5s -> WAITING
        t += 3500L
        sm.onTick(t)
        assertEquals(ClimbingPhase.WAITING, sm.snapshot(t).phase)

        // Enter elevator and accelerate downward for 300ms
        t += 100L
        sm.onVerticalAcceleration(-0.55f, t)
        t += 300L
        val elevEvents = sm.onVerticalAcceleration(-0.60f, t)
        assertTrue(elevEvents.any { it is StateEvent.ElevatorDetected })
        assertTrue(elevEvents.any { it is StateEvent.SetCompleted && it.set.setIndex == 1 && it.set.steps == 12 })

        val midSnap = sm.snapshot(t)
        assertEquals(ClimbingPhase.ELEVATOR_DOWN, midSnap.phase)
        assertEquals(1, midSnap.completedSets.size)
        assertEquals(2, midSnap.currentSetIndex)

        // Elevator brakes at ground floor
        t += 8000L
        sm.onVerticalAcceleration(0.55f, t)
        assertTrue(sm.snapshot(t).elevatorBrakeDetected)

        // Start Set 2: 3+ steps triggers NewSetStarted
        t += 2000L
        sm.onStepDetected(t)
        t += 600L
        sm.onStepDetected(t)
        t += 600L
        val set2Events = sm.onStepDetected(t)
        assertTrue(set2Events.any { it is StateEvent.NewSetStarted && it.setIndex == 2 })
        assertEquals(ClimbingPhase.CLIMBING, sm.snapshot(t).phase)

        // Climb 3 more steps and stop
        repeat(3) {
            t += 600L
            sm.onStepDetected(t)
            sm.onTick(t)
        }
        t += 500L
        val session = sm.stopWorkout(t)
        assertNotNull(session)
        assertEquals(2, session!!.sets.size)
        assertEquals(18, session.totalSteps)
        assertEquals(1.8f, session.estimatedFloors, 0.01f)
    }

    @Test
    fun `extra load increases calorie estimate and is saved in session`() {
        val baseConfig = CalibrationConfig(userWeightKg = 70f, extraLoadKg = 0f)
        val loadedConfig = CalibrationConfig(userWeightKg = 70f, extraLoadKg = 14f) // +20% mass

        fun runSample(cfg: CalibrationConfig): Double {
            val sm = StairStateMachine(initialConfig = cfg)
            var t = 10_000L
            sm.startWorkout(t)
            repeat(10) {
                t += 1000L
                sm.onStepDetected(t)
                sm.onTick(t)
            }
            return sm.stopWorkout(t)!!.let {
                assertEquals(cfg.extraLoadKg, it.extraLoadKg, 0.01f)
                it.estimatedCaloriesKcal.toDouble()
            }
        }

        val baseKcal = runSample(baseConfig)
        val loadedKcal = runSample(loadedConfig)
        assertEquals(1.2, loadedKcal / baseKcal, 0.01)
    }

    @Test
    fun `smooth elevator with no acceleration pulse still auto-splits set after inactivity timeout`() {
        val config = CalibrationConfig(
            stepsPerFloor = 10,
            inactivityToWaitMs = 4000L,
            inactivityToCompleteSetMs = 15000L,
            minStepsToCompleteSet = 5,
            minStepsToStartSet = 3
        )
        val sm = StairStateMachine(initialConfig = config)
        var t = 100_000L
        sm.startWorkout(t)

        repeat(10) {
            t += 600L
            sm.onStepDetected(t)
            sm.onTick(t)
        }
        assertEquals(ClimbingPhase.CLIMBING, sm.snapshot(t).phase)

        // Stand still for 5s -> WAITING
        t += 5000L
        sm.onTick(t)
        assertEquals(ClimbingPhase.WAITING, sm.snapshot(t).phase)
        assertEquals(0, sm.snapshot(t).completedSets.size)

        // Stand still another 11s (16s total >= 15s) -> auto-completes Set 1
        t += 11000L
        val events = sm.onTick(t)
        assertTrue(events.any { it is StateEvent.SetCompleted && it.set.setIndex == 1 })
        assertEquals(1, sm.snapshot(t).completedSets.size)
        assertEquals(2, sm.snapshot(t).currentSetIndex)
    }
}
