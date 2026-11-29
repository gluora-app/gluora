package hu.gluko.teszt

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File

/** One glucose value on the timeline. source: 'B' = Bluetooth (minute), 'N' = 15 minute history. */
data class Point(val time: Long, val mgdl: Int, val trend: Int, val source: Char) {
    val mmol: Double get() = mgdl / 18.0182
}

/**
 * Stores every value in a text file ("time,mgdl,trend,source" per line), never deleting them
 * (about 40 kB per day), and keeps the last [KEEP_MS] in memory for the chart.
 */
class History private constructor(context: Context) {
    private val file = File(context.filesDir, "ertekek.csv")
    private val points = ArrayList<Point>()
    private val listeners = mutableListOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private var lastSensorMinute = -1

    init {
        load()
    }

    @Synchronized
    private fun load() {
        if (!file.exists()) return
        val from = System.currentTimeMillis() - KEEP_MS
        try {
            file.forEachLine { line ->
                val p = line.split(',')
                if (p.size >= 4) {
                    val t = p[0].toLongOrNull() ?: return@forEachLine
                    if (t >= from) points.add(Point(t, p[1].toInt(), p[2].toInt(), p[3].firstOrNull() ?: 'B'))
                }
            }
        } catch (e: Exception) {
            AppLog.e("előzmények betöltése", e)
        }
        points.sortBy { it.time }
    }

    /** Every stored value, including those older than what is kept in memory (for export). */
    @Synchronized
    fun all(): List<Point> {
        val out = ArrayList<Point>()
        if (!file.exists()) return out
        try {
            file.forEachLine { line ->
                val p = line.split(',')
                if (p.size >= 4) p[0].toLongOrNull()?.let { t -> out.add(Point(t, p[1].toInt(), p[2].toInt(), p[3].firstOrNull() ?: 'B')) }
            }
        } catch (e: Exception) {
            AppLog.e("előzmények olvasása", e)
        }
        out.sortBy { it.time }
        return out
    }

    private fun line(p: Point) = "${p.time},${p.mgdl},${p.trend},${p.source}\n"

    private fun insert(p: Point): Boolean {
        val i = points.binarySearchBy(p.time) { it.time }.let { if (it < 0) -it - 1 else it }
        points.add(i, p)
        try {
            file.appendText(line(p))
        } catch (_: Exception) {
        }
        return true
    }

    /** Is there already a point within [windowMs] of [time]? */
    private fun near(time: Long, windowMs: Long): Boolean {
        val i = points.binarySearchBy(time) { it.time }.let { if (it < 0) -it - 1 else it }
        for (j in maxOf(0, i - 2)..minOf(points.size - 1, i + 1)) {
            if (kotlin.math.abs(points[j].time - time) < windowMs) return true
        }
        return false
    }

    /**
     * Add a processed reading. Returns true if the current value is new (not a
     * repeated frame for the same sensor minute).
     */
    @Synchronized
    fun add(r: Reading, fromBluetooth: Boolean): Boolean {
        var added = false
        var fresh = false
        var filled = 0
        if (r.valid) {
            val sameMinute = fromBluetooth && r.minute == lastSensorMinute
            if (!sameMinute && !near(r.timeMillis, 40_000)) {
                insert(Point(r.timeMillis, r.mgdl, r.trend, 'B'))
                added = true
                fresh = true
            }
            if (fromBluetooth) lastSensorMinute = r.minute
        }
        // Back-fill the last 15 minutes, minute by minute, where the sensor sent raw records.
        if (r.ok && r.trendMinute > 0) {
            for ((m, mgdl) in r.minuteValues) {
                val t = r.timeMillis - (r.trendMinute - m) * 60_000L
                if (t > r.timeMillis - 60_000L) continue
                if (!near(t, 40_000)) {
                    insert(Point(t, mgdl, 0, 'T'))
                    added = true
                    filled++
                }
            }
        }
        // Back-fill from the 15 minute history of this read (up to 8 hours after a scan).
        if (r.ok && r.trendMinute > 0) {
            for ((m, mgdl) in r.quarterValues) {
                val t = r.timeMillis - (r.trendMinute - m) * 60_000L
                if (t > r.timeMillis - 60_000L || t < System.currentTimeMillis() - KEEP_MS) continue
                if (!near(t, 4 * 60_000L)) {
                    insert(Point(t, mgdl, 0, 'N'))
                    added = true
                    filled++
                }
            }
        }
        if (filled > 0) AppLog.i("Előzmény: $filled hiányzó pont pótolva")
        // Back-fill gaps from the 15 minute history the algorithm keeps.
        if (r.ok && r.minute > 0) {
            for (h in r.history) {
                if (h.quality != 0 || h.mgdl !in 39..501 || h.minute <= 0) continue
                val t = r.timeMillis - (r.minute - h.minute) * 60_000L
                if (t > r.timeMillis - 60_000L || t < System.currentTimeMillis() - KEEP_MS) continue
                if (!near(t, 4 * 60_000L)) {
                    insert(Point(t, h.mgdl, 0, 'N'))
                    added = true
                }
            }
        }
        val cut = System.currentTimeMillis() - KEEP_MS
        while (points.isNotEmpty() && points[0].time < cut) points.removeAt(0)
        if (added) main.post { listeners.toList().forEach { it() } }
        return fresh
    }

    @Synchronized
    fun since(from: Long): List<Point> = points.filter { it.time >= from }

    @Synchronized
    fun latest(): Point? = points.lastOrNull()

    /** Change in mmol/L over roughly the last [minutes] minutes, or null. */
    @Synchronized
    fun delta(minutes: Int): Double? {
        val last = points.lastOrNull() ?: return null
        val target = last.time - minutes * 60_000L
        val before = points.lastOrNull { it.time <= target + 60_000L && it.time >= target - 3 * 60_000L } ?: return null
        return last.mmol - before.mmol
    }

    /** Sensor value (mmol/L) within 10 minutes of [time], if any. Looks at all stored values. */
    @Synchronized
    fun valueAt(time: Long): Double? {
        val list: List<Point> = if (points.isNotEmpty() && time >= points[0].time) points else {
            // Older than what is in memory: read the file once and reuse it for a while.
            if (System.currentTimeMillis() - oldLoaded > 10 * 60_000L) { old = all(); oldLoaded = System.currentTimeMillis() }
            old
        }
        if (list.isEmpty()) return null
        val i = list.binarySearchBy(time) { it.time }.let { if (it < 0) -it - 1 else it }
        val best = listOfNotNull(list.getOrNull(i - 1), list.getOrNull(i)).minByOrNull { kotlin.math.abs(it.time - time) } ?: return null
        return if (kotlin.math.abs(best.time - time) <= 10 * 60_000L) best.mmol else null
    }
    private var old: List<Point> = emptyList()
    private var oldLoaded = 0L

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }

    companion object {
        const val KEEP_MS = 14L * 24 * 3600_000L

        @Volatile private var instance: History? = null
        fun get(context: Context): History =
            instance ?: synchronized(this) { instance ?: History(context.applicationContext).also { instance = it } }
    }
}
