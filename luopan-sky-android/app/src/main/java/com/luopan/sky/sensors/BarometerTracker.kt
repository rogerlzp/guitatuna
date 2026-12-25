package com.luopan.sky.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.luopan.sky.engine.FloorEstimate
import com.luopan.sky.engine.estimateFloorFromPressure

class BarometerTracker(context: Context) {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val pressureSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    @Volatile
    private var running = false

    private val recentHpa = ArrayDeque<Double>(MAX_SAMPLES)

    val hasBarometer: Boolean
        get() = pressureSensor != null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type != Sensor.TYPE_PRESSURE || event.values.isEmpty()) return
            synchronized(lock) {
                if (recentHpa.size >= MAX_SAMPLES) recentHpa.removeFirst()
                recentHpa.addLast(event.values[0].toDouble())
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        val sensor = pressureSensor ?: return
        if (running) return
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        running = true
    }

    fun stop() {
        if (!running) return
        sensorManager.unregisterListener(listener)
        running = false
    }

    fun smoothedPressureHpa(): Double? {
        synchronized(lock) {
            if (recentHpa.isEmpty()) return null
            return recentHpa.sum() / recentHpa.size
        }
    }

    fun markGroundFloor(): Boolean {
        val hpa = smoothedPressureHpa() ?: return false
        prefs.edit()
            .putFloat(KEY_BASE_HPA, hpa.toFloat())
            .putLong(KEY_BASE_TS_MS, System.currentTimeMillis())
            .apply()
        return true
    }

    fun clearGroundMark() {
        prefs.edit()
            .remove(KEY_BASE_HPA)
            .remove(KEY_BASE_TS_MS)
            .apply()
    }

    fun hasValidGroundMark(): Boolean {
        val ts = prefs.getLong(KEY_BASE_TS_MS, 0L)
        if (ts <= 0L) return false
        return System.currentTimeMillis() - ts <= MARK_VALID_MS
    }

    fun currentEstimate(): FloorEstimate? {
        if (!hasValidGroundMark()) return null
        val base = prefs.getFloat(KEY_BASE_HPA, 0f).toDouble()
        val current = smoothedPressureHpa() ?: return null
        if (base <= 0.0) return null
        return estimateFloorFromPressure(base, current, baseFloor = 1)
    }

    companion object {
        private const val PREFS_NAME = "sky_beta_prefs"
        private const val KEY_BASE_HPA = "baro_base_hpa"
        private const val KEY_BASE_TS_MS = "baro_base_ts_ms"
        private const val MARK_VALID_MS = 7_200_000L
        private const val MAX_SAMPLES = 10
    }
}