package hu.gluko.teszt

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File

/** One manual measurement: body weight (kg in [a]) or blood pressure (systolic [a], diastolic [b], pulse [c]). */
data class Measure(
    val id: Long,
    val time: Long,
    val kind: String,   // WEIGHT or BP
    val a: Double,
    val b: Double = 0.0,
    val c: Double = 0.0,
    val note: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("time", time).put("kind", kind)
        .put("a", a).put("b", b).put("c", c).put("note", note)

    companion object {
        const val WEIGHT = "weight"
        const val BP = "bp"

        fun fromJson(o: JSONObject) = Measure(
            o.optLong("id"), o.optLong("time"), o.optString("kind"),
            o.optDouble("a", 0.0), o.optDouble("b", 0.0), o.optDouble("c", 0.0), o.optString("note")
        )
    }
}

/**
 * Weight and blood pressure diary, kept apart from the glucose diary: it stays on this phone and is
 * not sent to followers. Switching a module off only hides it; the data stays here.
 */
class Measures private constructor(private val file: File) {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()
    private val items = ArrayList<Measure>()

    init {
        if (file.exists()) try {
            file.forEachLine { line -> if (line.isNotBlank()) items.add(Measure.fromJson(JSONObject(line))) }
            items.sortBy { it.time }
        } catch (e: Exception) { AppLog.e("mérések betöltése", e) }
    }

    @Synchronized fun all(kind: String): List<Measure> = items.filter { it.kind == kind }

    @Synchronized fun latest(kind: String): Measure? = items.lastOrNull { it.kind == kind }

    /** Add a new measurement, or replace one with the same id (editing). */
    @Synchronized
    fun put(m: Measure) {
        items.removeAll { it.id == m.id }
        items.add(m)
        items.sortBy { it.time }
        save()
    }

    @Synchronized
    fun remove(id: Long) {
        items.removeAll { it.id == id }
        save()
    }

    private fun save() {
        try { file.writeText(items.joinToString("\n") { it.toJson().toString() }) } catch (e: Exception) { AppLog.e("mérések mentése", e) }
        main.post { listeners.toList().forEach { it() } }
    }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }

    companion object {
        @Volatile private var instance: Measures? = null
        fun get(c: Context): Measures = instance ?: synchronized(this) {
            instance ?: Measures(File(c.applicationContext.filesDir, "meresek.jsonl")).also { instance = it }
        }
    }
}
