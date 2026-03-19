package com.example.smartguardian

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

class HealthMonitoringService : Service(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private val handler = Handler(Looper.getMainLooper())

    private var lastMovementTime = System.currentTimeMillis()
    private var lastShakeTime: Long = 0
    private var isFallDetected = false
    private var fallTimestamp: Long = 0

    companion object {
        private const val TAG = "HealthMonitoringService"
        private const val NOTIFICATION_ID = 101
        private const val CHANNEL_ID = "HealthMonitoringChannel"

        // Detection Thresholds
        private const val SEVERE_FALL_THRESHOLD = 35.0f // High-G event (ESS Spike)
        private const val FALL_IMPACT_THRESHOLD = 25.0f
        private const val SHAKE_G_FORCE_THRESHOLD = 2.8f
        private const val MOVEMENT_THRESHOLD = 1.5f
        
        // Timeouts
        private val FALL_INACTIVITY_WAIT_MS = TimeUnit.SECONDS.toMillis(10)
        private val DEFAULT_INACTIVITY_LIMIT_MS = TimeUnit.MINUTES.toMillis(15)
        private val CHARGING_INACTIVITY_LIMIT_MS = TimeUnit.MINUTES.toMillis(60)
        private val SHAKE_DEBOUNCE_MS = TimeUnit.SECONDS.toMillis(3)
    }

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createForegroundNotification())
        
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        
        lastMovementTime = System.currentTimeMillis()
        startPeriodicChecks()
        Log.d(TAG, "Health Monitoring Service has started.")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Health Monitoring", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Ensures Smart Guardian can run in the background to detect emergencies."
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createForegroundNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Smart Guardian is Actively Protecting You")
            .setContentText("Background monitoring is ON. Tap to open the app.")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val magnitude = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
            val currentTime = System.currentTimeMillis()

            // Always check for movement to reset inactivity timer
            if (kotlin.math.abs(magnitude - SensorManager.GRAVITY_EARTH) > MOVEMENT_THRESHOLD) {
                lastMovementTime = currentTime
                if (isFallDetected) {
                    isFallDetected = false // User moved, cancel potential fall alert
                }
            }
            
            // Handle different sensor-based triggers
            checkSevereFall(magnitude)
            checkShake(magnitude, currentTime)
            checkStandardFall(magnitude, currentTime)
        }
    }

    private fun checkSevereFall(magnitude: Float) {
        if (magnitude > SEVERE_FALL_THRESHOLD) {
            Log.d(TAG, "Severe Fall (ESS Spike) Detected! Magnitude: $magnitude")
            triggerEmergency("Severe Fall (ESS Spike)")
        }
    }

    private fun checkShake(magnitude: Float, currentTime: Long) {
        val prefs = getSharedPreferences("SafetySettings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("shakeSOS", true)) return

        val gForce = magnitude / SensorManager.GRAVITY_EARTH
        if (gForce > SHAKE_G_FORCE_THRESHOLD) {
            if (currentTime - lastShakeTime > SHAKE_DEBOUNCE_MS) {
                lastShakeTime = currentTime
                Log.d(TAG, "Shake detected in background! G-Force: $gForce")
                triggerEmergency("Shake SOS")
            }
        }
    }

    private fun checkStandardFall(magnitude: Float, currentTime: Long) {
        val prefs = getSharedPreferences("SafetySettings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("fallDetection", true)) return

        if (!isFallDetected && magnitude > FALL_IMPACT_THRESHOLD) {
            isFallDetected = true
            fallTimestamp = currentTime
            Log.d(TAG, "Potential fall detected, waiting for inactivity. Magnitude: $magnitude")
        }
    }

    private fun startPeriodicChecks() {
        handler.postDelayed(object : Runnable {
            override fun run() {
                checkInactivityConditions()
                // Continue checking every 10 seconds
                handler.postDelayed(this, 10000)
            }
        }, 10000)
    }

    private fun checkInactivityConditions() {
        val currentTime = System.currentTimeMillis()

        // 1. Check for fall followed by no movement
        if (isFallDetected && (currentTime - fallTimestamp > FALL_INACTIVITY_WAIT_MS)) {
            if (shouldTriggerEmergency("Fall Detected")) {
                triggerEmergency("Fall & No Activity")
                isFallDetected = false // Reset after triggering
            }
        }

        // 2. Check for general prolonged inactivity
        val prefs = getSharedPreferences("SafetySettings", Context.MODE_PRIVATE)
        if (prefs.getBoolean("inactivityDetection", true)) {
            val limit = if (isCharging()) CHARGING_INACTIVITY_LIMIT_MS else DEFAULT_INACTIVITY_LIMIT_MS
            if ((currentTime - lastMovementTime) > limit) {
                if (shouldTriggerEmergency("Long Inactivity")) {
                    triggerEmergency("Prolonged Inactivity")
                    lastMovementTime = currentTime // Reset timer to avoid immediate re-trigger
                }
            }
        }
    }

    private fun shouldTriggerEmergency(reason: String): Boolean {
        // Sleep Mode: If enabled and it's sleep hours, don't trigger, just send a silent notification.
        if (isSleepModeEnabled() && isSleepHours()) {
            sendSilentSafetyCheck(reason)
            return false
        }
        return true
    }

    private fun isSleepModeEnabled(): Boolean {
        val prefs = getSharedPreferences("SafetySettings", Context.MODE_PRIVATE)
        return prefs.getBoolean("sleepMode", true)
    }

    private fun isSleepHours(): Boolean {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return hour >= 23 || hour < 6 // 11 PM to 6 AM
    }

    private fun isCharging(): Boolean {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun sendSilentSafetyCheck(reason: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Are you okay?")
            .setContentText("Potential $reason detected. Tap to confirm safety.")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 500, 200, 500))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        
        manager.notify(202, notification)
    }

    private fun triggerEmergency(type: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("TRIGGER_SOS", true)
            putExtra("SOS_TYPE", type)
        }
        startActivity(intent)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        sensorManager.unregisterListener(this)
        handler.removeCallbacksAndMessages(null)
        Log.d(TAG, "Health Monitoring Service stopped.")
    }
}