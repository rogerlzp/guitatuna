package com.luopan.sky.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.angleBetweenDeg
import com.luopan.sky.engine.mulMat3Vec
import com.luopan.sky.engine.normalize
import com.luopan.sky.engine.vecToAzEl
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sqrt

data class GeomagneticRef(
    val declinationDeg: Double,
    val expectedFieldUt: Double,
    val expectedDipDeg: Double,
)

data class SensorSnapshot(
    val gameR: FloatArray?,
    val absR: FloatArray?,
    val angularSpeedDegS: Double,
    val magAccuracy: Int,
    val magFieldUt: Double,
    val rotationFallback: Boolean,
    val headingSource: String = "rotvec",
    val magDipDeg: Double = Double.NaN,
    val hasGyro: Boolean = true,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SensorSnapshot) return false
        return gameR.contentEquals(other.gameR) &&
            absR.contentEquals(other.absR) &&
            angularSpeedDegS == other.angularSpeedDegS &&
            magAccuracy == other.magAccuracy &&
            magFieldUt == other.magFieldUt &&
            rotationFallback == other.rotationFallback &&
            headingSource == other.headingSource &&
            ((magDipDeg.isNaN() && other.magDipDeg.isNaN()) || magDipDeg == other.magDipDeg) &&
            hasGyro == other.hasGyro
    }

    override fun hashCode(): Int {
        var result = gameR?.contentHashCode() ?: 0
        result = 31 * result + (absR?.contentHashCode() ?: 0)
        result = 31 * result + angularSpeedDegS.hashCode()
        result = 31 * result + magAccuracy
        result = 31 * result + magFieldUt.hashCode()
        result = 31 * result + rotationFallback.hashCode()
        result = 31 * result + headingSource.hashCode()
        result = 31 * result + magDipDeg.hashCode()
        result = 31 * result + hasGyro.hashCode()
        return result
    }
}

fun getGeomagneticRef(latDeg: Double, lonDeg: Double, timeUtcMs: Long): GeomagneticRef {
    val field = GeomagneticField(latDeg.toFloat(), lonDeg.toFloat(), 0f, timeUtcMs)
    return GeomagneticRef(
        declinationDeg = field.declination.toDouble(),
        expectedFieldUt = field.fieldStrength.toDouble() / 1000.0,
        expectedDipDeg = field.inclination.toDouble(),
    )
}

fun getDeclinationDeg(latDeg: Double, lonDeg: Double, timeUtcMs: Long): Double =
    getGeomagneticRef(latDeg, lonDeg, timeUtcMs).declinationDeg

class OrientationTracker(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lock = Any()

    @Volatile
    private var running = false

    private var gameR: FloatArray? = null
    private var absR: FloatArray? = null
    private var angularSpeedDegS = 0.0
    private var magAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
    private var magFieldUt = 0.0
    private var magDipDeg = Double.NaN
    private var rotationFallback = false
    private var hasGravitySensor = false

    private var prevGameR: FloatArray? = null
    private var prevGameRTimeNs: Long = 0L
    private var hasGyro = false
    private var hasRotVecAbs = false
    private var hasGameListener = false
    private var headingSource = "rotvec"

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    private val gameRotMatrix = FloatArray(9)
    private val absRotMatrix = FloatArray(9)
    private val fallbackRotMatrix = FloatArray(9)

    private val gameListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 4) return
            SensorManager.getRotationMatrixFromVector(gameRotMatrix, event.values)
            val copy = gameRotMatrix.copyOf()
            synchronized(lock) {
                val now = event.timestamp
                if (prevGameR != null && prevGameRTimeNs > 0L && !hasGyro) {
                    val dtSec = (now - prevGameRTimeNs) / 1_000_000_000.0
                    if (dtSec > 1e-4) {
                        angularSpeedDegS = estimateAngularSpeedDegS(prevGameR!!, copy, dtSec)
                    }
                }
                prevGameR = copy
                prevGameRTimeNs = now
                gameR = copy
                if (rotationFallback && !hasRotVecAbs && !hasGeomagnetic) {
                    absR = copy
                    headingSource = "gyro_only"
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val absListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 4) return
            SensorManager.getRotationMatrixFromVector(absRotMatrix, event.values)
            synchronized(lock) {
                hasRotVecAbs = true
                absR = absRotMatrix.copyOf()
                headingSource = "rotvec"
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val gravityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3) return
            synchronized(lock) {
                gravity[0] = event.values[0]
                gravity[1] = event.values[1]
                gravity[2] = event.values[2]
                hasGravity = true
                updateMagDipLocked()
                updateAccelMagFallbackLocked()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val accelListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3 || hasGravitySensor) return
            synchronized(lock) {
                if (!hasGravity) {
                    gravity[0] = event.values[0]
                    gravity[1] = event.values[1]
                    gravity[2] = event.values[2]
                    hasGravity = true
                } else {
                    gravity[0] = 0.8f * gravity[0] + 0.2f * event.values[0]
                    gravity[1] = 0.8f * gravity[1] + 0.2f * event.values[1]
                    gravity[2] = 0.8f * gravity[2] + 0.2f * event.values[2]
                }
                updateMagDipLocked()
                updateAccelMagFallbackLocked()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val magneticListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3) return
            val x = event.values[0].toDouble()
            val y = event.values[1].toDouble()
            val z = event.values[2].toDouble()
            synchronized(lock) {
                magAccuracy = event.accuracy
                geomagnetic[0] = event.values[0]
                geomagnetic[1] = event.values[1]
                geomagnetic[2] = event.values[2]
                hasGeomagnetic = true
                magFieldUt = sqrt(x * x + y * y + z * z)
                updateMagDipLocked()
                updateAccelMagFallbackLocked()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            synchronized(lock) {
                magAccuracy = accuracy
            }
        }
    }

    private val gyroListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3) return
            val wx = event.values[0].toDouble()
            val wy = event.values[1].toDouble()
            val wz = event.values[2].toDouble()
            val radPerSec = sqrt(wx * wx + wy * wy + wz * wz)
            val degPerSec = radPerSec * 180.0 / PI
            synchronized(lock) {
                angularSpeedDegS = degPerSec
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val registeredListeners = mutableListOf<Pair<SensorEventListener, Sensor>>()

    private fun updateMagDipLocked() {
        if (!hasGravity || !hasGeomagnetic) return
        val gx = gravity[0].toDouble()
        val gy = gravity[1].toDouble()
        val gz = gravity[2].toDouble()
        val gNorm = sqrt(gx * gx + gy * gy + gz * gz)
        if (gNorm < 1e-3 || magFieldUt < 1e-3) return
        val bx = geomagnetic[0].toDouble()
        val by = geomagnetic[1].toDouble()
        val bz = geomagnetic[2].toDouble()
        val dot = (gx * bx + gy * by + gz * bz) / (gNorm * magFieldUt)
        magDipDeg = asin((-dot).coerceIn(-1.0, 1.0)) * 180.0 / PI
    }

    private fun updateAccelMagFallbackLocked() {
        if (hasRotVecAbs || !hasGravity || !hasGeomagnetic) return
        if (SensorManager.getRotationMatrix(fallbackRotMatrix, null, gravity, geomagnetic)) {
            val copy = fallbackRotMatrix.copyOf()
            absR = copy
            if (!hasGameListener) gameR = copy
            headingSource = "accel+mag"
        }
    }

    fun start() {
        if (running) return
        synchronized(lock) {
            gameR = null
            absR = null
            angularSpeedDegS = 0.0
            magAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
            magFieldUt = 0.0
            magDipDeg = Double.NaN
            prevGameR = null
            prevGameRTimeNs = 0L
            hasRotVecAbs = false
            hasGameListener = false
            hasGravity = false
            hasGeomagnetic = false
            headingSource = "rotvec"
        }
        registeredListeners.clear()

        val gameSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        rotationFallback = gameSensor == null
        val absSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (absSensor != null) {
            register(absListener, absSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        val gameTarget = gameSensor ?: absSensor
        hasGameListener = gameTarget != null
        if (gameTarget != null) {
            register(gameListener, gameTarget, SensorManager.SENSOR_DELAY_GAME)
        }

        val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        hasGravitySensor = gravitySensor != null
        if (gravitySensor != null) {
            register(gravityListener, gravitySensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (accelSensor != null) {
                register(accelListener, accelSensor, SensorManager.SENSOR_DELAY_UI)
            }
        }

        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (magSensor != null) {
            register(magneticListener, magSensor, SensorManager.SENSOR_DELAY_GAME)
        }

        val gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        hasGyro = gyroSensor != null
        if (gyroSensor != null) {
            register(gyroListener, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        }

        running = true
    }

    fun stop() {
        if (!running) return
        for ((listener, sensor) in registeredListeners) {
            sensorManager.unregisterListener(listener, sensor)
        }
        registeredListeners.clear()
        running = false
    }

    fun snapshot(): SensorSnapshot = synchronized(lock) {
        SensorSnapshot(
            gameR = gameR?.copyOf(),
            absR = absR?.copyOf(),
            angularSpeedDegS = angularSpeedDegS,
            magAccuracy = magAccuracy,
            magFieldUt = magFieldUt,
            rotationFallback = rotationFallback,
            headingSource = headingSource,
            magDipDeg = magDipDeg,
            hasGyro = hasGyro,
        )
    }

    private fun register(listener: SensorEventListener, sensor: Sensor, delay: Int) {
        sensorManager.registerListener(listener, sensor, delay)
        registeredListeners.add(listener to sensor)
    }

    private fun estimateAngularSpeedDegS(prev: FloatArray, curr: FloatArray, dtSec: Double): Double {
        val f0 = normalize(mulMat3Vec(prev, Vec3(0.0, 0.0, -1.0)))
        val f1 = normalize(mulMat3Vec(curr, Vec3(0.0, 0.0, -1.0)))
        val deltaDeg = angleBetweenDeg(f0, f1)
        return deltaDeg / dtSec
    }
}