package com.stepper.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class WorkoutRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val historyFile = File(appContext.filesDir, HISTORY_FILE_NAME)

    fun loadConfig(): CalibrationConfig {
        val storedVersion = prefs.getInt(KEY_CONFIG_VERSION, 1)
        var downThreshold = prefs.getFloat(KEY_ELEVATOR_DOWN_THRESHOLD, -0.18f)
        var brakeThreshold = prefs.getFloat(KEY_ELEVATOR_BRAKE_THRESHOLD, 0.18f)
        if (storedVersion < CURRENT_CONFIG_VERSION) {
            if (downThreshold == -0.35f) downThreshold = -0.18f
            if (brakeThreshold == 0.35f) brakeThreshold = 0.18f
            prefs.edit()
                .putInt(KEY_CONFIG_VERSION, CURRENT_CONFIG_VERSION)
                .putFloat(KEY_ELEVATOR_DOWN_THRESHOLD, downThreshold)
                .putFloat(KEY_ELEVATOR_BRAKE_THRESHOLD, brakeThreshold)
                .apply()
        }

        return CalibrationConfig(
            stepsPerFloor = prefs.getInt(KEY_STEPS_PER_FLOOR, 18).coerceIn(8, 40),
            userWeightKg = prefs.getFloat(KEY_USER_WEIGHT_KG, 70f).coerceIn(30f, 200f),
            extraLoadKg = prefs.getFloat(KEY_EXTRA_LOAD_KG, 0f).coerceIn(0f, 60f),
            inactivityToCompleteSetMs = prefs.getLong(KEY_AUTO_SPLIT_MS, 15000L).coerceIn(8000L, 60000L),
            elevatorDownThresholdMps2 = downThreshold.coerceIn(-1.5f, -0.08f),
            elevatorBrakeThresholdMps2 = brakeThreshold.coerceIn(0.08f, 1.5f),
            hapticEnabled = prefs.getBoolean(KEY_HAPTIC_ENABLED, true)
        )
    }

    fun saveConfig(config: CalibrationConfig) {
        prefs.edit()
            .putInt(KEY_CONFIG_VERSION, CURRENT_CONFIG_VERSION)
            .putInt(KEY_STEPS_PER_FLOOR, config.stepsPerFloor)
            .putFloat(KEY_USER_WEIGHT_KG, config.userWeightKg)
            .putFloat(KEY_EXTRA_LOAD_KG, config.extraLoadKg)
            .putLong(KEY_AUTO_SPLIT_MS, config.inactivityToCompleteSetMs)
            .putFloat(KEY_ELEVATOR_DOWN_THRESHOLD, config.elevatorDownThresholdMps2)
            .putFloat(KEY_ELEVATOR_BRAKE_THRESHOLD, config.elevatorBrakeThresholdMps2)
            .putBoolean(KEY_HAPTIC_ENABLED, config.hapticEnabled)
            .apply()
    }

    @Synchronized
    fun loadSessions(): List<WorkoutSession> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val raw = historyFile.readText()
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    add(parseSession(array.getJSONObject(i)))
                }
            }.sortedByDescending { it.startedAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveSession(session: WorkoutSession) {
        val current = loadSessions().toMutableList()
        current.add(0, session)
        writeSessions(current)
    }

    @Synchronized
    fun deleteSession(sessionId: String) {
        val updated = loadSessions().filterNot { it.id == sessionId }
        writeSessions(updated)
    }

    private fun writeSessions(sessions: List<WorkoutSession>) {
        val array = JSONArray()
        sessions.forEach { array.put(serializeSession(it)) }
        historyFile.writeText(array.toString())
    }

    private fun serializeSession(session: WorkoutSession): JSONObject {
        val setsArray = JSONArray()
        session.sets.forEach { set ->
            setsArray.put(
                JSONObject().apply {
                    put("setIndex", set.setIndex)
                    put("steps", set.steps)
                    put("estimatedFloors", set.estimatedFloors.toDouble())
                    put("durationSeconds", set.durationSeconds)
                    put("startedAtMillis", set.startedAtMillis)
                    put("endedAtMillis", set.endedAtMillis)
                }
            )
        }
        return JSONObject().apply {
            put("id", session.id)
            put("startedAtMillis", session.startedAtMillis)
            put("endedAtMillis", session.endedAtMillis)
            put("activeDurationSeconds", session.activeDurationSeconds)
            put("totalDurationSeconds", session.totalDurationSeconds)
            put("totalSteps", session.totalSteps)
            put("estimatedFloors", session.estimatedFloors.toDouble())
            put("estimatedCaloriesKcal", session.estimatedCaloriesKcal.toDouble())
            put("extraLoadKg", session.extraLoadKg.toDouble())
            put("sets", setsArray)
        }
    }

    private fun parseSession(obj: JSONObject): WorkoutSession {
        val setsArray = obj.optJSONArray("sets") ?: JSONArray()
        val sets = buildList {
            for (i in 0 until setsArray.length()) {
                val s = setsArray.getJSONObject(i)
                add(
                    ClimbSet(
                        setIndex = s.getInt("setIndex"),
                        steps = s.getInt("steps"),
                        estimatedFloors = s.getDouble("estimatedFloors").toFloat(),
                        durationSeconds = s.getLong("durationSeconds"),
                        startedAtMillis = s.getLong("startedAtMillis"),
                        endedAtMillis = s.getLong("endedAtMillis")
                    )
                )
            }
        }
        return WorkoutSession(
            id = obj.getString("id"),
            startedAtMillis = obj.getLong("startedAtMillis"),
            endedAtMillis = obj.getLong("endedAtMillis"),
            activeDurationSeconds = obj.getLong("activeDurationSeconds"),
            totalDurationSeconds = obj.getLong("totalDurationSeconds"),
            totalSteps = obj.getInt("totalSteps"),
            estimatedFloors = obj.getDouble("estimatedFloors").toFloat(),
            estimatedCaloriesKcal = obj.getDouble("estimatedCaloriesKcal").toFloat(),
            extraLoadKg = obj.optDouble("extraLoadKg", 0.0).toFloat(),
            sets = sets
        )
    }

    private companion object {
        const val PREFS_NAME = "stepper_prefs"
        const val HISTORY_FILE_NAME = "workouts.json"
        const val CURRENT_CONFIG_VERSION = 2
        const val KEY_CONFIG_VERSION = "config_version"
        const val KEY_STEPS_PER_FLOOR = "steps_per_floor"
        const val KEY_USER_WEIGHT_KG = "user_weight_kg"
        const val KEY_EXTRA_LOAD_KG = "extra_load_kg"
        const val KEY_AUTO_SPLIT_MS = "auto_split_ms"
        const val KEY_ELEVATOR_DOWN_THRESHOLD = "elevator_down_threshold"
        const val KEY_ELEVATOR_BRAKE_THRESHOLD = "elevator_brake_threshold"
        const val KEY_HAPTIC_ENABLED = "haptic_enabled"
    }
}
