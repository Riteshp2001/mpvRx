// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.view.View
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer

/** Phone motion supplies the pose only while the player is in the foreground. */
internal class HeadTrackingSender : DefaultLifecycleObserver {
  private var owner: LifecycleOwner? = null
  private var manager: SensorManager? = null
  private var worker: Handler? = null
  private var stream: PoseStream? = null

  fun attach(view: View) {
    val nextOwner = view.findViewTreeLifecycleOwner() ?: return
    if (owner == nextOwner) return
    detach()
    manager = view.context.getSystemService(SensorManager::class.java)
    owner = nextOwner
    nextOwner.lifecycle.addObserver(this)
  }

  fun detach() {
    owner?.lifecycle?.removeObserver(this)
    owner = null
    stop()
    manager = null
  }

  override fun onResume(owner: LifecycleOwner) {
    if (worker != null) return
    val sensors = manager ?: return
    val sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: return
    val thread = HandlerThread("Omniphony pose").apply { start() }
    val handler = Handler(thread.looper)
    val nextStream = PoseStream(sensors)
    worker = handler
    stream = nextStream
    handler.post { nextStream.start(sensor, handler) }
  }

  override fun onPause(owner: LifecycleOwner) = stop()

  override fun onDestroy(owner: LifecycleOwner) = detach()

  private fun stop() {
    val handler = worker ?: return
    val previous = stream
    worker = null
    stream = null
    handler.post {
      previous?.close()
      handler.looper.quitSafely()
    }
  }

  // The socket, sensor callbacks and packet buffer all belong to the same worker thread.
  private class PoseStream(
    private val sensors: SensorManager,
  ) : SensorEventListener {
    private val rotation = FloatArray(4)
    private var reference: FloatArray? = null
    private var socket: DatagramSocket? = null
    private val packetBytes = run {
      val address = Omniphony.HEAD_TRACKING_ADDRESS.toByteArray(Charsets.US_ASCII)
      val addressSize = (address.size + 4) and -4
      val typeTagSize = 8 // ",ffff", NUL, and padding to a four-byte boundary.
      ByteBuffer.allocate(addressSize + typeTagSize + 4 * Float.SIZE_BYTES).apply {
        put(address)
        position(addressSize)
        put(",ffff".toByteArray(Charsets.US_ASCII))
        position(addressSize + typeTagSize)
      }
    }
    private val payloadOffset = packetBytes.position()
    private val packet = DatagramPacket(
      packetBytes.array(),
      packetBytes.capacity(),
      InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)),
      Omniphony.HEAD_TRACKING_PORT,
    )

    fun start(sensor: Sensor, handler: Handler) {
      socket = runCatching { DatagramSocket() }.getOrNull() ?: return
      if (!sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, handler)) close()
    }

    fun close() {
      sensors.unregisterListener(this)
      socket?.close()
      socket = null
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
      val destination = socket ?: return
      if (event.values.size < 3) return
      SensorManager.getQuaternionFromVector(rotation, event.values)
      val origin = reference ?: rotation.copyOf().also { reference = it }
      // Recenter on the first foreground pose: conjugate(origin) * rotation, sent as XYZW.
      val (w, x, y, z) = rotation
      val (rw, rx, ry, rz) = origin
      packetBytes.position(payloadOffset)
      packetBytes.putFloat(rw * x - rx * w - ry * z + rz * y)
      packetBytes.putFloat(rw * y + rx * z - ry * w - rz * x)
      packetBytes.putFloat(rw * z - rx * y + ry * x - rz * w)
      packetBytes.putFloat(rw * w + rx * x + ry * y + rz * z)
      try {
        destination.send(packet)
      } catch (_: IOException) {
        // The local engine can stop between tracks; the next pose can be sent after it reopens.
      }
    }
  }

  companion object {
    fun isSupported(context: Context): Boolean =
      context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
  }
}
