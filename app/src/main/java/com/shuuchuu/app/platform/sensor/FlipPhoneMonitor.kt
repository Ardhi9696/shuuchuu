package com.shuuchuu.app.platform.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import com.shuuchuu.app.domain.oslogic.FlipEvent
import com.shuuchuu.app.domain.oslogic.FlipGraceTracker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Monitor posisi telungkup (BR-15): Sensor TYPE_GRAVITY dengan
 * fallback TYPE_ACCELEROMETER + low-pass filter. Hanya aktif saat
 * toggle Flip Phone menyala di OFFLINE_REST/COOLDOWN; peristiwa grace
 * diteruskan ke [onFlipEvent] (getar peringatan / tandai tidak bersih).
 */
@Singleton
class FlipPhoneMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) : SensorEventListener {

    private val tracker = FlipGraceTracker()
    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null

    /** Proximity near; null bila sensor tidak tersedia/belum sampel. */
    @Volatile
    var isProximityNear: Boolean? = null
        private set
    private var usingAccelerometer = false
    private val filtered = FloatArray(3)
    private var hasFilteredSample = false

    @Volatile
    var onFlipEvent: ((FlipEvent) -> Unit)? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    /** Sampel telungkup terakhir; null sebelum sampel pertama. */
    @Volatile
    var isFaceDown: Boolean? = null
        private set

    val graceExpired: Boolean get() = tracker.expired
    val isLifted: Boolean get() = tracker.isLifted

    fun remainingGraceMs(): Long? =
        tracker.remainingGraceMs(SystemClock.elapsedRealtime())

    fun start() {
        runCatching { startUnsafe() }
            .onFailure { Log.e(TAG, "Start sensor flip gagal (degradasi)", it) }
    }

    private fun startUnsafe() {
        if (isRunning) return
        val manager = context.getSystemService(SensorManager::class.java)
        if (manager == null) {
            Log.w(TAG, "SensorManager tidak tersedia; flip phone nonaktif")
            return
        }
        val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravity ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null) {
            Log.w(TAG, "Sensor gravitasi/akselerometer tidak ada; flip phone nonaktif")
            return
        }
        usingAccelerometer = gravity == null
        proximitySensor = manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        isProximityNear = null
        hasFilteredSample = false
        tracker.reset()
        isFaceDown = null
        sensorManager = manager
        val registered = manager.registerListener(
            this,
            sensor,
            SensorManager.SENSOR_DELAY_NORMAL,
        )
        if (!registered) {
            Log.w(TAG, "Registrasi sensor flip gagal")
            sensorManager = null
            return
        }
        proximitySensor?.let { proximity ->
            val ok = manager.registerListener(
                this, proximity, SensorManager.SENSOR_DELAY_NORMAL,
            )
            if (!ok) {
                Log.w(TAG, "Registrasi proximity gagal; fallback face-down")
                isProximityNear = null
            }
        }
        isRunning = true
    }

    fun stop() {
        if (!isRunning) return
        runCatching { sensorManager?.unregisterListener(this) }
            .onFailure { Log.w(TAG, "Unregister sensor gagal", it) }
        sensorManager = null
        proximitySensor = null
        isProximityNear = null
        isRunning = false
        tracker.reset()
    }

    /** Reset untuk fase kunci berikutnya tanpa melepas sensor. */
    fun resetPhase() {
        tracker.reset()
    }

    override fun onSensorChanged(event: SensorEvent) {
        runCatching { onSensorChangedUnsafe(event) }
            .onFailure { Log.w(TAG, "Sampel sensor gagal", it) }
    }

    private fun onSensorChangedUnsafe(event: SensorEvent) {
        if (event.values.size < 3 &&
            event.sensor.type != Sensor.TYPE_PROXIMITY
        ) {
            return
        }
        if (event.sensor.type == Sensor.TYPE_PROXIMITY) {
            if (event.values.isEmpty()) return
            isProximityNear = event.values[0] < event.sensor.maximumRange
            return
        }
        val (x, y, z) = if (usingAccelerometer) {
            // Low-pass sederhana untuk memisahkan gravitasi dari gerak.
            if (!hasFilteredSample) {
                event.values.copyInto(filtered)
                hasFilteredSample = true
            } else {
                for (i in 0..2) {
                    filtered[i] = filtered[i] * 0.8f + event.values[i] * 0.2f
                }
            }
            Triple(filtered[0], filtered[1], filtered[2])
        } else {
            Triple(event.values[0], event.values[1], event.values[2])
        }
        val faceDown = FlipGraceTracker.isFaceDown(x, y, z)
        isFaceDown = faceDown
        val flipEvent = tracker.onSample(faceDown, SystemClock.elapsedRealtime())
        if (flipEvent != FlipEvent.NONE) {
            runCatching { onFlipEvent?.invoke(flipEvent) }
                .onFailure { Log.e(TAG, "Callback flip gagal", it) }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Akurasi sensor tidak mengubah keputusan grace.
    }

    private companion object {
        const val TAG = "FlipPhoneMonitor"
    }
}
