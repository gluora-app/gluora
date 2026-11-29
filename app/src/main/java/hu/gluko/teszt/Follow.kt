package hu.gluko.teszt

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A person this phone follows. */
data class Followed(val channel: String, val key: String, val name: String)

/** What this phone knows about a followed person. */
class FollowData(val person: Followed, private val file: File) {
    val points = ArrayList<Point>()
    /** Their diary, kept here too (the server only has the last 48 hours). */
    var entries: List<Entry> = emptyList()
        private set
    private val entryFile = File(file.parentFile, file.nameWithoutExtension + "_naplo.json")
    /** When the patient's phone last reported (even without a new value). */
    var seen = 0L
    var minutesLeft: Long? = null
    var revoked = false
    var online = false

    init {
        if (file.exists()) try {
            val from = System.currentTimeMillis() - History.KEEP_MS
            file.forEachLine { line ->
                val p = line.split(',')
                if (p.size >= 4) {
                    val t = p[0].toLongOrNull() ?: return@forEachLine
                    if (t >= from) points.add(Point(t, p[1].toInt(), p[2].toInt(), p[3].firstOrNull() ?: 'B'))
                }
            }
            points.sortBy { it.time }
        } catch (e: Exception) { AppLog.e("követett előzmény", e) }
        if (entryFile.exists()) try {
            val arr = JSONArray(entryFile.readText())
            entries = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Entry::fromJson) }
        } catch (_: Exception) {}
    }

    /** The latest 48 hours of entries from the server: replaces that window, older ones stay. */
    @Synchronized
    fun setRecent(recent: List<Entry>, from: Long) {
        val older = entries.filter { it.time < from && recent.none { r -> r.id == it.id } }
        entries = (older + recent).sortedBy { it.time }
        try {
            val arr = JSONArray()
            entries.forEach { arr.put(it.toJson()) }
            entryFile.writeText(arr.toString())
        } catch (_: Exception) {}
    }

    @Synchronized
    fun add(list: List<Point>): Boolean {
        var added = false
        val sb = StringBuilder()
        for (p in list) {
            val i = points.binarySearchBy(p.time) { it.time }
            if (i >= 0) continue
            points.add(-i - 1, p)
            sb.append("${p.time},${p.mgdl},${p.trend},${p.source}\n")
            added = true
        }
        if (sb.isNotEmpty()) try { file.appendText(sb.toString()) } catch (_: Exception) {}
        val cut = System.currentTimeMillis() - History.KEEP_MS
        while (points.isNotEmpty() && points[0].time < cut) points.removeAt(0)
        return added
    }

    @Synchronized fun since(from: Long): List<Point> = points.filter { it.time >= from }
    @Synchronized fun latest(): Point? = points.lastOrNull()
    @Synchronized fun all(): List<Point> = ArrayList(points)

    /** Every value ever received (the file), for statistics and reports longer than what is in memory. */
    @Synchronized
    fun allStored(): List<Point> {
        val out = HashMap<Long, Point>()
        if (file.exists()) try {
            file.forEachLine { line ->
                val p = line.split(',')
                if (p.size >= 4) p[0].toLongOrNull()?.let { t -> out[t] = Point(t, p[1].toInt(), p[2].toInt(), p[3].firstOrNull() ?: 'B') }
            }
        } catch (_: Exception) {}
        points.forEach { out[it.time] = it }
        return out.values.sortedBy { it.time }
    }

    /** Value (mmol/L) within 10 minutes of [time], for the diary. */
    @Synchronized
    fun valueAt(time: Long): Double? {
        val i = points.binarySearchBy(time) { it.time }.let { if (it < 0) -it - 1 else it }
        val best = listOfNotNull(points.getOrNull(i - 1), points.getOrNull(i)).minByOrNull { kotlin.math.abs(it.time - time) } ?: return null
        return if (kotlin.math.abs(best.time - time) <= 10 * 60_000L) best.mmol else null
    }

    @Synchronized
    fun delta(minutes: Int): Double? {
        val last = points.lastOrNull() ?: return null
        val target = last.time - minutes * 60_000L
        val before = points.lastOrNull { it.time <= target + 60_000L && it.time >= target - 6 * 60_000L } ?: return null
        return last.mmol - before.mmol
    }

    fun deleteFile() { try { file.delete(); entryFile.delete() } catch (_: Exception) {} }
}

/** Follower side: the people this phone follows and their latest data. */
object Follow {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()
    private val data = HashMap<String, FollowData>()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("kovetes", Context.MODE_PRIVATE)

    @Synchronized
    fun people(c: Context): List<Followed> {
        val arr = try { JSONArray(prefs(c).getString("people", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { Followed(it.optString("channel"), it.optString("key"), it.optString("name")) }
        }
    }

    @Synchronized
    private fun save(c: Context, list: List<Followed>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("channel", it.channel).put("key", it.key).put("name", it.name)) }
        prefs(c).edit().putString("people", arr.toString()).apply()
    }

    /** Read a "gluko://follow?…" link (from the QR code or pasted text). */
    fun parse(text: String): Followed? {
        // Either https://…/f#c=…&k=…&n=… or gluko://follow?c=…
        val web = listOf(LINK_HOST).map { "https://$it/f#" }.firstNotNullOfOrNull { base ->
            text.indexOf(base).takeIf { it >= 0 }?.let { it + base.length }
        }
        val start = text.indexOf("gluko://follow?")
        val link = when {
            web != null -> "gluko://follow?" + text.substring(web).split(' ', '\n', '\t').first()
            start >= 0 -> text.substring(start).split(' ', '\n', '\t').first()
            else -> return null
        }
        return try {
            val u = Uri.parse(link)
            val ch = u.getQueryParameter("c") ?: return null
            val key = u.getQueryParameter("k") ?: return null
            if (ch.length < 16 || key.length < 40) return null
            Followed(ch, key, u.getQueryParameter("n")?.ifBlank { null } ?: "Gluora")
        } catch (_: Exception) {
            null
        }
    }

    fun add(c: Context, p: Followed) {
        synchronized(this) { save(c, people(c).filter { it.channel != p.channel } + p) }
        AppLog.i("Követés hozzáadva: ${p.name}")
        FollowService.start(c)
        changed()
    }

    fun remove(c: Context, channel: String) {
        // Tell the patient's phone, so the follower also disappears from their list.
        val app = c.applicationContext
        Thread { Relay.db(app, "PUT", "s/$channel/gone", "true") }.start()
        synchronized(this) {
            save(c, people(c).filter { it.channel != channel })
            data.remove(channel)?.deleteFile()
        }
        AppLog.i("Követés törölve")
        if (people(c).isEmpty()) FollowService.stop(c) else FollowService.start(c)
        changed()
    }

    @Synchronized
    fun data(c: Context, p: Followed): FollowData =
        data.getOrPut(p.channel) { FollowData(p, File(c.applicationContext.filesDir, "kovetett_${p.channel}.csv")) }

    fun changed() = main.post { listeners.toList().forEach { it() } }
    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
}
