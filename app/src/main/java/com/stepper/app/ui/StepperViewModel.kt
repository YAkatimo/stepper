package com.stepper.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stepper.app.data.CalibrationConfig
import com.stepper.app.data.SensorCapabilities
import com.stepper.app.data.WorkoutRepository
import com.stepper.app.data.WorkoutSession
import com.stepper.app.data.WorkoutSnapshot
import com.stepper.app.sensor.SensorTracker
import com.stepper.app.service.WorkoutForegroundService
import com.stepper.app.service.WorkoutServiceBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class StepperViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = WorkoutRepository(appContext)

    val snapshot: StateFlow<WorkoutSnapshot> = WorkoutServiceBus.snapshot
    val accelWaveform: StateFlow<List<Float>> = WorkoutServiceBus.accelWaveform
    val config: StateFlow<CalibrationConfig> = WorkoutServiceBus.config

    private val _sessions = MutableStateFlow<List<WorkoutSession>>(emptyList())
    val sessions: StateFlow<List<WorkoutSession>> = _sessions.asStateFlow()

    private val _capabilities = MutableStateFlow(SensorCapabilities())
    val capabilities: StateFlow<SensorCapabilities> = _capabilities.asStateFlow()

    private val _previewVerticalAccel = MutableStateFlow(0f)
    val previewVerticalAccel: StateFlow<Float> = _previewVerticalAccel.asStateFlow()

    private var previewTracker: SensorTracker? = null

    init {
        WorkoutServiceBus.publishConfig(repository.loadConfig())
        refreshCapabilities()
        refreshHistory()

        viewModelScope.launch {
            WorkoutServiceBus.historyVersion.collect {
                refreshHistory()
            }
        }
    }

    fun refreshCapabilities() {
        val tracker = SensorTracker(
            context = appContext,
            onSteps = { _, _ -> },
            onVerticalAccel = { _, _ -> }
        )
        _capabilities.value = tracker.detectCapabilities()
    }

    fun refreshHistory() {
        _sessions.value = repository.loadSessions()
    }

    fun startWorkout() {
        stopCalibrationPreview()
        WorkoutForegroundService.sendAction(appContext, WorkoutForegroundService.ACTION_START)
    }

    fun togglePause() {
        val action = if (snapshot.value.isPausedManually) {
            WorkoutForegroundService.ACTION_RESUME
        } else {
            WorkoutForegroundService.ACTION_PAUSE
        }
        WorkoutForegroundService.sendAction(appContext, action)
    }

    fun completeCurrentSet() {
        WorkoutForegroundService.sendAction(appContext, WorkoutForegroundService.ACTION_COMPLETE_SET)
    }

    fun stopWorkout() {
        WorkoutForegroundService.sendAction(appContext, WorkoutForegroundService.ACTION_STOP)
    }

    fun updateConfig(newConfig: CalibrationConfig) {
        repository.saveConfig(newConfig)
        WorkoutServiceBus.publishConfig(newConfig)
        if (snapshot.value.isRunning) {
            WorkoutForegroundService.sendAction(appContext, WorkoutForegroundService.ACTION_RELOAD_CONFIG)
        }
    }

    fun deleteSession(sessionId: String) {
        repository.deleteSession(sessionId)
        refreshHistory()
    }

    fun startCalibrationPreview() {
        if (snapshot.value.isRunning || previewTracker != null) return
        previewTracker = SensorTracker(
            context = appContext,
            onSteps = { _, _ -> },
            onVerticalAccel = { verticalMps2, _ ->
                _previewVerticalAccel.value = verticalMps2
                WorkoutServiceBus.appendAccelSample(verticalMps2)
            }
        ).also { it.start() }
    }

    fun stopCalibrationPreview() {
        previewTracker?.stop()
        previewTracker = null
    }

    override fun onCleared() {
        stopCalibrationPreview()
        super.onCleared()
    }
}
