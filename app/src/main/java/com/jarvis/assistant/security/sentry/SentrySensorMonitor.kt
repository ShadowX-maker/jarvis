package com.jarvis.assistant.security.sentry

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Battery-safe multi-trigger monitor for Sentry Guard.
 * Sensors and receivers are registered strictly when ARMED (or testing live meter in UI)
 * and unregistered immediately when DISARMED (0% idle battery drain).
 */
class SentrySensorMonitor(
    private val context: Context,
    private val onTrigger: (TriggerReason) -> Unit,
    private val onAccelDelta: (Float) -> Unit
) {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var motionArmed = false
    private var unplugArmed = false
    private var touchArmed = false
    private var thresholdMs2 = SentrySensitivity.MEDIUM.deltaThresholdMs2
    private var baselineGravity = SensorManager.GRAVITY_EARTH
    private var sustainedSinceMs = 0L
    private var wasChargingAtArm = false

    private var sensorRegistered = false
    private var powerReceiverRegistered = false
    private var userPresentRegistered = false

    private val accelListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.values.size < 3) return
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val delta = computeAccelDelta(x, y, z, baselineGravity)
            onAccelDelta(delta)

            if (!motionArmed) return
            val now = System.currentTimeMillis()
            if (delta >= thresholdMs2) {
                if (sustainedSinceMs == 0L) {
                    sustainedSinceMs = now
                } else if (now - sustainedSinceMs >= SUSTAINED_DURATION_MS) {
                    sustainedSinceMs = 0L
                    onTrigger(TriggerReason.MOTION)
                }
            } else {
                // Smooth baseline drift when phone rests calmly
                baselineGravity = baselineGravity * 0.96f + sqrt(x * x + y * y + z * z) * 0.04f
                sustainedSinceMs = 0L
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (unplugArmed && wasChargingAtArm && intent?.action == Intent.ACTION_POWER_DISCONNECTED) {
                onTrigger(TriggerReason.UNPLUGGED)
            }
        }
    }

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (touchArmed && (intent?.action == Intent.ACTION_USER_PRESENT || intent?.action == Intent.ACTION_SCREEN_ON)) {
                onTrigger(TriggerReason.TOUCH)
            }
        }
    }

    fun isCurrentlyCharging(): Boolean {
        val intent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return false
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun startMonitoring(config: SentryConfig, chargingAtArm: Boolean) {
        motionArmed = config.motionEnabled
        unplugArmed = config.unplugEnabled
        touchArmed = config.touchEnabled
        thresholdMs2 = config.sensitivity.deltaThresholdMs2
        wasChargingAtArm = chargingAtArm
        baselineGravity = SensorManager.GRAVITY_EARTH
        sustainedSinceMs = 0L

        if (motionArmed && !sensorRegistered && accel != null) {
            sensorRegistered = sensorManager.registerListener(accelListener, accel, SensorManager.SENSOR_DELAY_UI)
        }
        if (unplugArmed && !powerReceiverRegistered) {
            runCatching {
                appContext.registerReceiver(powerReceiver, IntentFilter(Intent.ACTION_POWER_DISCONNECTED))
                powerReceiverRegistered = true
            }
        }
        if (touchArmed && !userPresentRegistered) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_SCREEN_ON)
                }
                appContext.registerReceiver(userPresentReceiver, filter)
                userPresentRegistered = true
            }
        }
    }

    /** Starts lightweight accelerometer preview strictly for the live UI sensitivity meter. */
    fun startPreviewMeter() {
        if (!sensorRegistered && accel != null) {
            motionArmed = false
            baselineGravity = SensorManager.GRAVITY_EARTH
            sensorRegistered = sensorManager.registerListener(accelListener, accel, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stopAll() {
        motionArmed = false
        unplugArmed = false
        touchArmed = false
        sustainedSinceMs = 0L
        if (sensorRegistered) {
            runCatching { sensorManager.unregisterListener(accelListener) }
            sensorRegistered = false
        }
        if (powerReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(powerReceiver) }
            powerReceiverRegistered = false
        }
        if (userPresentRegistered) {
            runCatching { appContext.unregisterReceiver(userPresentReceiver) }
            userPresentRegistered = false
        }
    }

    companion object {
        const val SUSTAINED_DURATION_MS = 250L

        /** Pure-Kotlin delta magnitude helper safe for JVM unit tests. */
        fun computeAccelDelta(x: Float, y: Float, z: Float, baselineGravity: Float = 9.80665f): Float {
            val mag = sqrt(x * x + y * y + z * z)
            return abs(mag - baselineGravity)
        }
    }
}
