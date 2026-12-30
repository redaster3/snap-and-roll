package com.mobilecourse.snaproll.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.mobilecourse.snaproll.domain.model.OrientationReading
import com.mobilecourse.snaproll.domain.repository.SensorRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Hardware orientation source implementing Course Lectures 01 & 17:
 *  - Uses TYPE_ROTATION_VECTOR (EKF sensor fusion) when available,
 *    with automatic fallback to Accelerometer + Magnetometer TRIAD algorithm.
 *  - Applies exponential low-pass filtering (alpha = 0.18f) to suppress jitter/noise.
 */
class OrientationSensorDataSource(context: Context) : SensorRepository {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    override fun observeOrientation(): Flow<OrientationReading> = callbackFlow {
        val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        val rotationMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)

        var filteredAzimuth = 0f
        var filteredPitch = 0f
        var filteredRoll = 0f
        val alpha = 0.18f
        var hasInit = false

        fun emitMatrix() {
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            val rawAzimuth = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
            val rawPitch = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
            val rawRoll = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()

            if (!hasInit) {
                filteredAzimuth = rawAzimuth
                filteredPitch = rawPitch
                filteredRoll = rawRoll
                hasInit = true
            } else {
                // Shortest-angle smoothing for azimuth around 0/360 boundary
                var deltaAz = rawAzimuth - filteredAzimuth
                if (deltaAz > 180f) deltaAz -= 360f
                if (deltaAz < -180f) deltaAz += 360f
                filteredAzimuth = (filteredAzimuth + alpha * deltaAz + 360f) % 360f
                filteredPitch += alpha * (rawPitch - filteredPitch)
                filteredRoll += alpha * (rawRoll - filteredRoll)
            }

            trySend(
                OrientationReading(
                    azimuthDeg = filteredAzimuth,
                    pitchDeg = filteredPitch,
                    rollDeg = filteredRoll,
                    rotationMatrix = rotationMatrix.copyOf()
                )
            )
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        emitMatrix()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        if (SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                            emitMatrix()
                        } else {
                            // Even without magnetometer (e.g., emulator), estimate tilt from gravity vector
                            val ax = event.values[0]
                            val ay = event.values[1]
                            val az = event.values[2].coerceAtLeast(0.1f)
                            val pitch = Math.toDegrees(kotlin.math.atan2(ay.toDouble(), az.toDouble())).toFloat()
                            val roll = Math.toDegrees(kotlin.math.atan2(-ax.toDouble(), az.toDouble())).toFloat()
                            filteredPitch += alpha * (pitch - filteredPitch)
                            filteredRoll += alpha * (roll - filteredRoll)
                            trySend(OrientationReading(filteredAzimuth, filteredPitch, filteredRoll, rotationMatrix.copyOf()))
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotationVector != null) {
            sensorManager.registerListener(listener, rotationVector, SensorManager.SENSOR_DELAY_GAME)
        } else {
            accelSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            magSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }
}
