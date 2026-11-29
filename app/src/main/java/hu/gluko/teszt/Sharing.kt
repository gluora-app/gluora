package hu.gluko.teszt

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Someone who follows this phone's values. Each follower has an own channel and key, so each can be removed alone. */
data class Follower(val name: String, val channel: String, val key: String, val created: Long, var sent: Long, var lastPush: Long, var pruned: Long)

/**
 * Patient side of following: sends the values (every 5 minutes, at once when low), diary entries and
 * sensor status, encrypted, to every follower's channel on the relay.
 */
/** Web address of the follow links (a static page that only forwards to the app). */
const val LINK_HOST = "gluora-app.github.io"
const val LINK_BASE = "https://$LINK_HOST/f"


object Sharing {
    private const val PUSH_EVERY = 5 * 60_000L
    private const val KEEP = 24 * 3600_000L
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var entriesDirty = true
    @Volatile private var started = false
    private var app: Context? = null

    fun init(context: Context) {
        if (started) return
        started = true
        val c = context.applicationContext
        app = c
        Entries.get(c).listen { entriesDirty = true; push(c) }
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("megosztas", Context.MODE_PRIVATE)

    @Synchronized
    fun followers(c: Context): List<Follower> {
        val arr = try { JSONArray(prefs(c).getString("followers", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Follower(o.optString("name"), o.optString("channel"), o.optString("key"), o.optLong("created"),
                o.optLong("sent"), o.optLong("lastPush"), o.optLong("pruned"))
        }
    }

    @Synchronized
    private fun save(c: Context, list: List<Follower>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().put("name", f.name).put("channel", f.channel).put("key", f.key).put("created", f.created)
                .put("sent", f.sent).put("lastPush", f.lastPush).put("pruned", f.pruned))
        }
        prefs(c).edit().putString("followers", arr.toString()).apply()
    }

    private fun pendingDeletes(c: Context): MutableSet<String> =
        prefs(c).getStringSet("toDelete", emptySet())!!.toMutableSet()

    /** The link inside the QR code: channel, key and the name shown to the follower. */
    fun link(c: Context, f: Follower): String {
        val name = Settings.get(c).shareName.ifBlank { "Gluora" }
        // An https link is clickable in every messenger; Android opens it straight in Gluora (App Links).
        // The code is after "#", so it never reaches the web server.
        return "$LINK_BASE#c=${f.channel}&k=${f.key}&n=${Uri.encode(name)}"
    }

    /**
     * Create a follower and send the last 24 hours to the new channel. Blocking (network).
     * Returns the new follower, or null with an error text.
     */
    fun addFollower(c: Context, name: String): Pair<Follower?, String?> {
        val x = I18n.x
        if (!Relay.configured) return null to x.notReady
        val uid = Relay.uid(c) ?: return null to x.noNetwork
        val f = Follower(name.trim().ifBlank { "?" }, Relay.newChannel(), Relay.newKey(), System.currentTimeMillis(), 0L, 0L, 0L)
        val (code, body) = Relay.db(c, "PUT", "s/${f.channel}", JSONObject().put("owner", uid).toString())
        if (code !in 200..299) {
            AppLog.i("Követő létrehozása sikertelen ($code) ${body.take(160)}")
            return null to (if (code == -1) x.noNetwork else x.serverError(code))
        }
        f.sent = System.currentTimeMillis() - KEEP
        f.pruned = f.sent
        synchronized(this) { save(c, followers(c) + f) }
        AppLog.i("Követő hozzáadva: ${f.name}")
        entriesDirty = true
        pushNow(c, force = true)
        return f to null
    }

    /** Remove a follower: the channel is deleted on the server, the follower's app shows that access ended. */
    fun removeFollower(c: Context, channel: String) {
        synchronized(this) {
            save(c, followers(c).filter { it.channel != channel })
            prefs(c).edit().putStringSet("toDelete", pendingDeletes(c) + channel).apply()
        }
        AppLog.i("Követő törölve")
        worker.execute { deletePending(c) }
    }

    private fun deletePending(c: Context) {
        val left = pendingDeletes(c)
        if (left.isEmpty()) return
        for (ch in left.toList()) {
            val (code, _) = Relay.db(c, "DELETE", "s/$ch")
            if (code in 200..299) left.remove(ch)
        }
        prefs(c).edit().putStringSet("toDelete", left).apply()
    }

    /** Called after new values, entries, and about once a minute. Sends only when due. */
    fun push(c: Context) {
        if (!Relay.configured) return
        worker.execute { try { send(c.applicationContext, false) } catch (e: Exception) { AppLog.e("megosztás", e) } }
    }

    private fun pushNow(c: Context, force: Boolean) {
        try { send(c.applicationContext, force) } catch (e: Exception) { AppLog.e("megosztás", e) }
    }

    private fun send(c: Context, force: Boolean) {
        deletePending(c)
        val list = followers(c)
        if (list.isEmpty()) return
        val now = System.currentTimeMillis()
        val history = History.get(c)
        val latest = history.latest()
        val s = Settings.get(c)
        // Low or high values go out at once, so followers' alarms are not 5 minutes late.
        val urgent = latest != null && now - latest.time < 10 * 60_000L && (latest.mmol < 5.0 || latest.mmol > s.high)
        val entriesJson = if (entriesDirty) {
            val arr = JSONArray()
            Entries.get(c).since(now - 48 * 3600_000L).forEach { arr.put(it.toJson()) }
            arr.toString()
        } else null
        var changed = false
        var allOk = true
        for (f in list) {
            val newPoints = history.since(maxOf(f.sent + 1, now - KEEP))
            val due = force || entriesJson != null || now - f.lastPush >= PUSH_EVERY - 15_000L ||
                (urgent && newPoints.isNotEmpty())
            if (!due) continue
            // The follower stopped following on their phone: remove them here too.
            val (gc, gone) = Relay.db(c, "GET", "s/${f.channel}/gone")
            if (gc == 200 && gone.trim() == "true") {
                AppLog.i("Megosztás: ${f.name} abbahagyta a követést")
                removeFollower(c, f.channel)
                continue
            }
            val body = JSONObject()
            val batch = JSONArray()
            for (p in newPoints) {
                val v = "${p.mgdl},${p.trend},${p.source}"
                body.put("v/${p.time / 60_000L}", Relay.encrypt(f.key, "${p.time},$v"))
                if (p.time > now - 3 * 3600_000L) batch.put(JSONArray().put(p.time).put(p.mgdl).put(p.trend).put(p.source.toString()))
            }
            val store = SensorStore.get(c)
            val status = JSONObject()
                .put("n", s.shareName.ifBlank { "Gluora" })
                .put("t", now)
                .put("left", store.minutesLeft ?: -1L)
                .put("conn", store.connection.name)
            val last = JSONObject().put("p", batch).put("st", status)
            if (entriesJson != null) {
                body.put("e", Relay.encrypt(f.key, entriesJson))
                last.put("e", 1)
            }
            body.put("last", Relay.encrypt(f.key, last.toString()))
            // Values older than 24 hours are removed (about once an hour).
            if (now - f.pruned > 3600_000L) {
                history.since(f.pruned).filter { it.time < now - KEEP }.forEach { body.put("v/${it.time / 60_000L}", JSONObject.NULL) }
                f.pruned = now - KEEP
            }
            val (code, text) = Relay.db(c, "PATCH", "s/${f.channel}", body.toString())
            if (code in 200..299) {
                newPoints.lastOrNull()?.let { f.sent = it.time }
                f.lastPush = now
                changed = true
            } else {
                allOk = false
                AppLog.i("Megosztás: küldés sikertelen ${f.name} ($code) ${text.take(120)}")
            }
        }
        if (entriesJson != null && allOk) entriesDirty = false
        if (changed) synchronized(this) {
            // Keep followers added or removed meanwhile.
            val sent = list.associateBy { it.channel }
            save(c, followers(c).map { cur -> sent[cur.channel] ?: cur })
        }
    }
}
