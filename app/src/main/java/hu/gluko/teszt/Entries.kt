package hu.gluko.teszt

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File

/** Kinds of diary entries. The first five are the bottom bar (left to right); ALARM is written by the app. */
enum class EntryType {
    NOTE, SPORT, CARBS, GLUCOSE, INSULIN, ALARM;

    val title: String get() = I18n.t.let { t ->
        when (this) {
            NOTE -> t.typeNote; SPORT -> t.typeSport; CARBS -> t.typeCarbs
            GLUCOSE -> t.typeGlucose; INSULIN -> t.typeInsulin; ALARM -> t.typeAlarm
        }
    }

    companion object {
        // Sport is kept for old entries; new ones go under "other".
        val bar = listOf(NOTE, CARBS, GLUCOSE, INSULIN)
    }
}

/** Language independent keys for insulin and sport kinds, in the order of the translated lists. */
object Kinds {
    val insulin = listOf("rapid", "basal")
    val sport = listOf("walk", "run", "bike", "workout", "swim", "other")
    val alarm = listOf("low", "high", "loss")

    fun label(type: EntryType, key: String): String {
        val t = I18n.t
        return when (type) {
            EntryType.INSULIN -> insulin.indexOf(key).let { if (it >= 0) t.insulinKinds[it] else key }
            EntryType.SPORT -> sport.indexOf(key).let { if (it >= 0) t.sportKinds[it] else key }
            else -> key
        }
    }
}

/**
 * One diary entry.
 * value: insulin units / carbs grams / glucose mmol/L / sport minutes / alarm value (mmol/L, or minutes for loss).
 * kind: a key from [Kinds] (older entries may hold free text).
 */
data class Entry(
    val id: Long,
    val time: Long,
    val type: EntryType,
    val value: Double?,
    val kind: String = "",
    val note: String = "",
) {
    fun summary(): String {
        val t = I18n.t
        val v = value
        val n = if (note.isNotBlank()) " – $note" else ""
        val k = Kinds.label(type, kind)
        return when (type) {
            EntryType.INSULIN -> "${num(v)} ${t.unitInsulin} ${k.ifBlank { t.typeInsulin }}$n"
            EntryType.CARBS -> "${num(v)} ${t.gCarbs}$n"
            EntryType.GLUCOSE -> "${num(v)} ${t.mmolGlucose}$n"
            EntryType.SPORT -> listOf(k.ifBlank { t.typeSport }, v?.let { "${num(it)} ${t.minutes}" } ?: "").filter { it.isNotBlank() }.joinToString(", ") + n
            EntryType.NOTE -> note.ifBlank { t.noteDefault }
            EntryType.ALARM -> when (kind) {
                "low" -> t.alarmLow(I18n.num1(v ?: 0.0))
                "urgent" -> t.alarmUrgent(I18n.num1(v ?: 0.0))
                "predict" -> t.predictShort + ": " + I18n.num1(v ?: 0.0) + " mmol/L"
                "high" -> t.alarmHigh(I18n.num1(v ?: 0.0))
                else -> t.alarmLoss((v ?: 0.0).toLong())
            }
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("time", time); put("type", type.name)
        if (value != null) put("value", value)
        put("kind", kind); put("note", note)
    }

    companion object {
        fun num(v: Double?): String {
            if (v == null) return ""
            return if (v == Math.floor(v)) v.toLong().toString() else I18n.num1(v)
        }

        fun fromJson(o: JSONObject): Entry? = try {
            Entry(
                id = o.getLong("id"),
                time = o.getLong("time"),
                type = EntryType.valueOf(o.getString("type")),
                value = if (o.has("value")) o.getDouble("value") else null,
                kind = o.optString("kind", ""),
                note = o.optString("note", ""),
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** All diary entries, kept in one JSON-lines file. */
class Entries private constructor(context: Context) {
    private val file = File(context.filesDir, "bejegyzesek.jsonl")
    private val list = ArrayList<Entry>()
    private val listeners = mutableListOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    init {
        if (file.exists()) {
            try {
                file.forEachLine { l -> if (l.isNotBlank()) Entry.fromJson(JSONObject(l))?.let { list.add(it) } }
            } catch (e: Exception) {
                AppLog.e("bejegyzések betöltése", e)
            }
        }
        list.sortBy { it.time }
    }

    private fun save() {
        try {
            val tmp = File(file.parentFile, "bejegyzesek.tmp")
            tmp.bufferedWriter().use { w -> list.forEach { w.write(it.toJson().toString()); w.write("\n") } }
            tmp.renameTo(file)
        } catch (e: Exception) {
            AppLog.e("bejegyzések mentése", e)
        }
        main.post { listeners.toList().forEach { it() } }
    }

    @Synchronized
    fun add(e: Entry) {
        list.add(e)
        list.sortBy { it.time }
        save()
        AppLog.i("Bejegyzés: ${e.type.name} – ${e.summary()}")
    }

    @Synchronized
    fun remove(id: Long) {
        if (list.removeAll { it.id == id }) save()
    }

    @Synchronized
    fun since(from: Long): List<Entry> = list.filter { it.time >= from }

    @Synchronized
    fun all(): List<Entry> = ArrayList(list)

    /** Re-read the file, after a restore. */
    @Synchronized
    fun reload() {
        list.clear()
        if (file.exists()) file.forEachLine { l -> if (l.isNotBlank()) Entry.fromJson(JSONObject(l))?.let { list.add(it) } }
        list.sortBy { it.time }
    }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }

    companion object {
        @Volatile private var instance: Entries? = null
        fun get(context: Context): Entries =
            instance ?: synchronized(this) { instance ?: Entries(context.applicationContext).also { instance = it } }
    }
}
