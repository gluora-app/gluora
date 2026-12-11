package hu.gluko.teszt

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Daily step count from the phone's own step counter.
 *
 * The sensor gives the steps since the phone was switched on; each new reading adds the difference
 * to the current day. After a restart the counter starts again from zero, which is detected and
 * handled. The days are kept in a small file (date -> steps).
 */
object Steps {
    private const val FILE = "lepesek.json"
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()
    private var days = HashMap<String, Int>()
    private var lastRaw = -1f
    private var loaded = false
    private var registered = false
    private var app: Context? = null

    fun hasSensor(c: Context): Boolean =
        c.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun hasPermission(c: Context): Boolean = Build.VERSION.SDK_INT < 29 ||
        c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Start counting (once per process). Called by the services and the app; does nothing when switched off. */
    @Synchronized
    fun start(context: Context) {
        val c = context.applicationContext
        app = c
        load(c)
        if (registered || !Settings.get(c).stepsOn || !hasPermission(c)) return
        val sm = c.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: run { AppLog.i("Lépés: nincs lépésszámláló a telefonban"); return }
        // Batched readings (up to 5 minutes) are enough and save battery.
        registered = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, 5 * 60 * 1_000_000)
        AppLog.i("Lépés: számláló indul (${if (registered) "rendben" else "sikertelen"})")
    }

    /** Ask the phone to hand over the batched readings now, so an open app shows the current count. */
    fun flush(context: Context) {
        start(context)
        if (!registered) return
        context.applicationContext.getSystemService(SensorManager::class.java)?.flush(listener)
    }

    @Synchronized
    fun stop(context: Context) {
        if (!registered) return
        context.applicationContext.getSystemService(SensorManager::class.java)?.unregisterListener(listener)
        registered = false
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) { onRaw(e.values[0]) }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    @Synchronized
    private fun onRaw(raw: Float) {
        val c = app ?: return
        val today = LocalDate.now().toString()
        val add = when {
            lastRaw < 0f -> 0f            // first reading after start: only the reference point
            raw >= lastRaw -> raw - lastRaw
            else -> raw                   // the phone was restarted: the counter began from zero
        }
        if (lastRaw < 0f) AppLog.i("Lépés: első jel a számlálótól")
        lastRaw = raw
        if (add > 0f) days[today] = (days[today] ?: 0) + add.toInt()
        save(c)
        main.post { listeners.toList().forEach { it() } }
        if (add > 0f) GlukoWidget.update(c)
    }

    @Synchronized
    private fun load(c: Context) {
        if (loaded) return
        loaded = true
        val f = File(c.filesDir, FILE)
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            lastRaw = o.optDouble("_raw", -1.0).toFloat()
            o.keys().forEach { k -> if (!k.startsWith("_")) days[k] = o.optInt(k) }
        } catch (_: Exception) {}
    }

    private fun save(c: Context) {
        try {
            val o = JSONObject()
            days.forEach { (k, v) -> o.put(k, v) }
            o.put("_raw", lastRaw.toDouble())
            File(c.filesDir, FILE).writeText(o.toString())
        } catch (_: Exception) {}
    }

    @Synchronized
    fun today(c: Context): Int { load(c.applicationContext); return days[LocalDate.now().toString()] ?: 0 }

    /** The last [n] days, oldest first (days without data count as 0). */
    @Synchronized
    fun lastDays(c: Context, n: Int): List<Pair<LocalDate, Int>> {
        load(c.applicationContext)
        val today = LocalDate.now()
        return (n - 1 downTo 0).map { d -> today.minusDays(d.toLong()).let { it to (days[it.toString()] ?: 0) } }
    }

    /** Days with any data, oldest first. */
    @Synchronized
    fun knownDays(c: Context): Int { load(c.applicationContext); return days.size }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
}
