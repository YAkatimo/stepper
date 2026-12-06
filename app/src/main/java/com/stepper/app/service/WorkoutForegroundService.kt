package com.stepper.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.stepper.app.MainActivity
import com.stepper.app.R
import com.stepper.app.data.WorkoutRepository
import com.stepper.app.sensor.SensorTracker
import com.stepper.app.sensor.StairStateMachine
import com.stepper.app.sensor.StateEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WorkoutForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null

    private lateinit var repository: WorkoutRepository
    private lateinit var haptics: HapticFeedbackHelper
    private lateinit var sensorTracker: SensorTracker
    private lateinit var stateMachine: StairStateMachine
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        repository = WorkoutRepository(this)
        haptics = HapticFeedbackHelper(this)
        val config = repository.loadConfig()
        WorkoutServiceBus.publishConfig(config)

        sensorTracker = SensorTracker(
            context = this,
            onSteps = { count, nowMs ->
                val events = stateMachine.onStepsDetected(count, nowMs)
                handleEvents(events)
                publishState(nowMs)
            },
            onVerticalAccel = { verticalMps2, nowMs ->
                val events = stateMachine.onVerticalAcceleration(verticalMps2, nowMs)
                handleEvents(events)
                WorkoutServiceBus.appendAccelSample(verticalMps2)
            }
        )

        stateMachine = StairStateMachine(
            initialConfig = config,
            capabilities = sensorTracker.detectCapabilities()
        )
        WorkoutServiceBus.publishSnapshot(stateMachine.snapshot(System.currentTimeMillis()))
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startWorkout()
            ACTION_PAUSE -> {
                stateMachine.setManualPause(true, System.currentTimeMillis())
                publishState(System.currentTimeMillis())
            }
            ACTION_RESUME -> {
                stateMachine.setManualPause(false, System.currentTimeMillis())
                publishState(System.currentTimeMillis())
            }
            ACTION_COMPLETE_SET -> {
                val events = stateMachine.completeCurrentSetManually(System.currentTimeMillis())
                handleEvents(events)
                publishState(System.currentTimeMillis())
            }
            ACTION_RELOAD_CONFIG -> {
                val config = repository.loadConfig()
                stateMachine.updateConfig(config)
                WorkoutServiceBus.publishConfig(config)
            }
            ACTION_STOP -> stopWorkout()
        }
        return START_STICKY
    }

    private fun startWorkout() {
        val nowMs = System.currentTimeMillis()
        val config = repository.loadConfig()
        stateMachine.updateConfig(config)
        stateMachine.updateCapabilities(sensorTracker.detectCapabilities())
        stateMachine.startWorkout(nowMs)

        acquireWakeLock()
        sensorTracker.start()

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                sensorTracker.flush()
                val tickNow = System.currentTimeMillis()
                val events = stateMachine.onTick(tickNow)
                handleEvents(events)
                publishState(tickNow)
                updateNotification()
            }
        }
        publishState(nowMs)
    }

    private fun stopWorkout() {
        tickJob?.cancel()
        tickJob = null
        sensorTracker.stop()
        releaseWakeLock()

        val nowMs = System.currentTimeMillis()
        val session = stateMachine.stopWorkout(nowMs)
        if (session != null) {
            repository.saveSession(session)
            WorkoutServiceBus.notifyHistoryChanged()
        }
        publishState(nowMs)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleEvents(events: List<StateEvent>) {
        if (!repository.loadConfig().hapticEnabled) return
        events.forEach { event ->
            when (event) {
                is StateEvent.FloorMilestone -> haptics.vibrateFloorMilestone()
                StateEvent.ElevatorDetected -> haptics.vibrateElevatorDetected()
                is StateEvent.NewSetStarted -> haptics.vibrateNewSetStarted()
                is StateEvent.SetCompleted -> Unit
            }
        }
    }

    private fun publishState(nowMs: Long) {
        WorkoutServiceBus.publishSnapshot(stateMachine.snapshot(nowMs))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Stepper::WorkoutWakeLock").apply {
            acquire(4 * 60 * 60 * 1000L) // max 4 hours safety timeout
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "爬楼锻炼监控",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "锁屏放口袋时保持传感器持续采集"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val snap = stateMachine.snapshot(System.currentTimeMillis())
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (snap.isPausedManually) "已手动暂停" else snap.phase.label
        val floorsText = String.format("%.1f 层", snap.estimatedTotalFloors)
        val timeText = formatSeconds(snap.activeDurationSeconds)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_stairs)
            .setContentTitle("梯步 · 第 ${snap.currentSetIndex} 组 ($statusText)")
            .setContentText("$floorsText · 有效 $timeText · ${snap.totalSteps} 步")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun formatSeconds(sec: Long): String {
        val m = sec / 60
        val s = sec % 60
        return "%02d:%02d".format(m, s)
    }

    override fun onDestroy() {
        tickJob?.cancel()
        sensorTracker.stop()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "stepper_workout_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.stepper.app.ACTION_START"
        const val ACTION_PAUSE = "com.stepper.app.ACTION_PAUSE"
        const val ACTION_RESUME = "com.stepper.app.ACTION_RESUME"
        const val ACTION_COMPLETE_SET = "com.stepper.app.ACTION_COMPLETE_SET"
        const val ACTION_RELOAD_CONFIG = "com.stepper.app.ACTION_RELOAD_CONFIG"
        const val ACTION_STOP = "com.stepper.app.ACTION_STOP"

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                this.action = action
            }
            if (action == ACTION_START) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
