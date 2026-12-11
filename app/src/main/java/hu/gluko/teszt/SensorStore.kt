package hu.gluko.teszt

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import java.io.File

/** Everything the app remembers about the current sensor. */
class SensorStore private constructor(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("sensor", Context.MODE_PRIVATE)

    var serial: String?
        get() = prefs.getString("serial", null)
        private set(v) = prefs.edit().putString("serial", v).apply()
    val uid: ByteArray? get() = prefs.getString("uid", null)?.unhex()
    val info: ByteArray? get() = prefs.getString("info", null)?.unhex()
    val generation: Int get() = prefs.getInt("gen", -1)

    /** Bluetooth name the sensor advertises: "ABBOTT" + serial without the "E007-" prefix. */
    val bleName: String? get() = serial?.let { if (it.length > 5) "ABBOTT" + it.substring(5) else null }

    // --- streaming credentials, set when this app switched Bluetooth on via NFC ---
    val streamingEnabled: Boolean get() = prefs.getBoolean("streaming", false)
    val enableCode: Int get() = prefs.getInt("code", 0)
    val address: String? get() = prefs.getString("address", null)
    val provisioning: ByteArray? get() = prefs.getString("prov", null)?.unhex()
    /** Patch info read when Bluetooth was switched on. Libre 2 Plus changes its last two
     *  bytes on every scan, and the BLE login key must use the ones from that moment. */
    val blueInfo: ByteArray? get() = prefs.getString("blueInfo", null)?.unhex()

    var enableOnNextScan: Boolean
        get() = prefs.getBoolean("enableNext", false)
        set(v) = prefs.edit().putBoolean("enableNext", v).apply()

    /** Remember sensor age from the last scan, to show the days left. */
    fun setSensorAge(ageMinutes: Int, wearMinutes: Int) {
        if (ageMinutes < 0 || wearMinutes <= 0) return
        prefs.edit().putLong("ageAt", System.currentTimeMillis()).putInt("age", ageMinutes).putInt("wear", wearMinutes).apply()
    }

    /** Minutes of sensor life left, or null if unknown. */
    val minutesLeft: Long? get() {
        if (!prefs.contains("ageAt")) return null
        val age = prefs.getInt("age", 0) + (System.currentTimeMillis() - prefs.getLong("ageAt", 0)) / 60_000L
        return prefs.getInt("wear", 0) - age
    }

    /** Which sensor change reminder (1 = 24 h, 2 = 2 h, 3 = ended) was already shown for a sensor. */
    fun reminderStage(serial: String): Int = prefs.getInt("remind_$serial", 0)
    fun setReminderStage(serial: String, stage: Int) = prefs.edit().putInt("remind_$serial", stage).apply()

    /** The sensor-end alarm of this sensor was silenced. */
    fun endAcknowledged(serial: String): Boolean = prefs.getBoolean("endAck_$serial", false)
    fun setEndAcknowledged(serial: String) = prefs.edit().putBoolean("endAck_$serial", true).apply()

    /** Time of the last value received over Bluetooth. */
    var lastBle: Long
        get() = prefs.getLong("lastBle", 0L)
        set(v) = prefs.edit().putLong("lastBle", v).apply()

    var liveWanted: Boolean
        get() = prefs.getBoolean("liveWanted", false)
        set(v) = prefs.edit().putBoolean("liveWanted", v).apply()

    @Synchronized
    fun nextUnlockCount(): Int {
        val c = prefs.getInt("unlock", 0)
        prefs.edit().putInt("unlock", c + 1).commit()
        return c
    }

    /** Remember a scanned sensor. A different sensor resets all saved state. */
    @Synchronized
    fun setSensor(uid: ByteArray, info: ByteArray, serial: String, gen: Int) {
        if (this.serial != serial) {
            prefs.edit().clear().putBoolean("enableNext", enableOnNextScan).apply()
            stateFile.delete()
            AppLog.i("Új szenzor: $serial (generáció $gen)")
        }
        prefs.edit().putString("uid", uid.hex()).putString("info", info.hex())
            .putString("serial", serial).putInt("gen", gen).apply()
    }

    @Synchronized
    fun setStreamingGen1(code: Int, info: ByteArray, address: ByteArray?) {
        prefs.edit().putBoolean("streaming", true).putInt("code", code).putInt("unlock", 0)
            .putString("blueInfo", info.hex())
            .putString("address", address?.let { macOf(it) }).remove("prov").commit()
    }

    @Synchronized
    fun setStreamingGen2(provisioning: ByteArray, address: ByteArray?) {
        prefs.edit().putBoolean("streaming", true).putString("prov", provisioning.hex())
            .putString("address", address?.let { macOf(it) }).commit()
    }

    private val stateFile get() = File(context.filesDir, "algstate.bin")

    @Synchronized
    fun state(): ByteArray? = stateFile.takeIf { it.exists() }?.readBytes()

    @Synchronized
    fun saveState(state: ByteArray) {
        val tmp = File(context.filesDir, "algstate.tmp")
        tmp.writeBytes(state)
        tmp.renameTo(stateFile)
    }

    // --- latest reading, shared with the screen ---
    @Volatile var last: Reading? = null
        private set
    @Volatile var connection: Conn = Conn.NONE
        private set

    private val listeners = mutableListOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun publish(r: Reading) {
        if (r.valid) {
            last = r
            prefs.edit().putInt("lastMgdl", r.mgdl).putInt("lastTrend", r.trend)
                .putLong("lastTime", r.timeMillis).apply()
        }
        notifyListeners()
    }

    fun setConnection(s: Conn) {
        connection = s
        notifyListeners()
    }

    val lastSaved: Triple<Int, Int, Long>? get() =
        if (prefs.contains("lastMgdl")) Triple(prefs.getInt("lastMgdl", 0), prefs.getInt("lastTrend", 0), prefs.getLong("lastTime", 0))
        else null

    private fun notifyListeners() = main.post { listeners.toList().forEach { it() } }
    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }

    companion object {
        @Volatile private var instance: SensorStore? = null
        fun get(context: Context): SensorStore =
            instance ?: synchronized(this) { instance ?: SensorStore(context.applicationContext).also { instance = it } }

        /** The NFC reply holds the address least significant byte first. */
        fun macOf(a: ByteArray): String? =
            if (a.size < 6) null else (5 downTo 0).joinToString(":") { "%02X".format(a[it].toInt() and 0xff) }
    }
}
