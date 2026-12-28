package app.dixit

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import app.dixit.core.control.AirMotion
import app.dixit.core.control.PadAction

/** Mouvements du téléphone, lus seulement entre [start] et [stop]. */
class AirSensors(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val gyroscope = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val motion = AirMotion()
    private var listener: SensorEventListener? = null

    val available = gyroscope != null && accelerometer != null

    /** [onMove] est appelé sur le fil principal. */
    fun start(onMove: (PadAction.Move) -> Unit) {
        stop()
        if (!available) return
        motion.reset()
        var last = 0L
        val next = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) return motion.gravity(x, y, z)
                val seconds = (event.timestamp - last) / 1e9f
                last = event.timestamp
                if (seconds in 0f..MAX_GAP) motion.rotate(x, y, z, seconds, SystemClock.uptimeMillis())?.let(onMove)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        listener = next
        manager.registerListener(next, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        manager.registerListener(next, gyroscope, SensorManager.SENSOR_DELAY_GAME)
    }

    /** Fige le curseur un instant, au début d'un appui. */
    fun freeze() = motion.freeze(SystemClock.uptimeMillis())

    fun stop() {
        listener?.let(manager::unregisterListener)
        listener = null
    }

    private companion object {
        const val MAX_GAP = 0.1f
    }
}
