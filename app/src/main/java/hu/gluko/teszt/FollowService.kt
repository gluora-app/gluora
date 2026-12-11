package hu.gluko.teszt

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder

/**
 * Follower side: keeps a live connection to the channel of every followed person, stores their
 * values and raises this phone's own alarms for them.
 */
class FollowService : Service() {
    companion object {
        private const val NOTIF_ID = 20
        private const val ACTION_STOP = "hu.gluko.teszt.FOLLOW_STOP"

        fun start(context: Context) {
            if (!Relay.configured || Follow.people(context).isEmpty()) return
            val i = Intent(context, FollowService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            } catch (e: Exception) { AppLog.e("követés indítása", e) }
        }

        fun stop(context: Context) {
            try { context.startService(Intent(context, FollowService::class.java).setAction(ACTION_STOP)) } catch (_: Exception) {}
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val workers = HashMap<String, Thread>()
    private val connections = HashMap<String, HttpURLConnection>()
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLog.init(this)
        Settings.get(this)
        Alerts.createChannels(this)
        Steps.start(this)
        val n = notification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
        if (intent?.action == ACTION_STOP || Follow.people(this).isEmpty()) {
            running = false
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        syncWorkers()
        main.removeCallbacks(ticker)
        main.post(ticker)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacks(ticker)
        synchronized(connections) { connections.values.forEach { try { it.disconnect() } catch (_: Exception) {} } }
        super.onDestroy()
    }

    /** One worker thread per followed person; stop the ones no longer followed. */
    private fun syncWorkers() {
        val people = Follow.people(this)
        val channels = people.map { it.channel }.toSet()
        synchronized(workers) {
            workers.keys.filter { it !in channels }.forEach { ch ->
                workers.remove(ch)
                synchronized(connections) { connections.remove(ch)?.let { try { it.disconnect() } catch (_: Exception) {} } }
            }
            for (p in people) {
                if (workers[p.channel]?.isAlive == true) continue
                val t = Thread({ work(p) }, "kovetes")
                workers[p.channel] = t
                t.start()
            }
        }
    }

    private fun stillFollowed(p: Followed) = running && Follow.people(this).any { it.channel == p.channel }

    private fun work(p: Followed) {
        val d = Follow.data(this, p)
        var wait = 3_000L
        AppLog.i("Követés indul: ${p.name}")
        while (stillFollowed(p) && !d.revoked) {
            val (code, owner) = Relay.db(this, "GET", "s/${p.channel}/owner")
            if (code == 200 && owner.trim() == "null") {
                revoked(p, d)
                break
            }
            if (code != 200) {
                if (d.online) { d.online = false; Follow.changed() }
                sleep(wait); wait = (wait * 2).coerceAtMost(60_000L)
                continue
            }
            catchUp(p, d)
            d.online = true
            Follow.changed()
            val result = Relay.stream(this, "s/${p.channel}/last", { !stillFollowed(p) },
                { c -> synchronized(connections) { connections[p.channel] = c } }) { event, data ->
                if (event == "put" || event == "patch") onLast(p, d, data)
            }
            synchronized(connections) { connections.remove(p.channel) }
            d.online = false
            Follow.changed()
            if (result == 200) wait = 3_000L else { wait = (wait * 2).coerceAtMost(60_000L) }
            sleep(wait)
        }
        AppLog.i("Követés vége: ${p.name}")
    }

    private fun sleep(ms: Long) = try { Thread.sleep(ms) } catch (_: InterruptedException) {}

    /** Values missed while offline (up to 24 hours) and the diary entries. */
    private fun catchUp(p: Followed, d: FollowData) {
        val now = System.currentTimeMillis()
        val from = maxOf((d.latest()?.time ?: 0L) + 60_000L, now - 24 * 3600_000L) / 60_000L
        val q = "orderBy=" + URLEncoder.encode("\"\$key\"", "UTF-8") + "&startAt=" + URLEncoder.encode("\"$from\"", "UTF-8")
        val (code, body) = Relay.db(this, "GET", "s/${p.channel}/v", query = q)
        if (code == 200 && body.trim() != "null") try {
            val o = JSONObject(body)
            val list = ArrayList<Point>()
            o.keys().forEach { k -> Relay.decrypt(p.key, o.optString(k))?.let { parsePoint(it)?.let(list::add) } }
            if (d.add(list)) {
                AppLog.i("Követés: ${p.name} – ${list.size} érték letöltve")
                newValues(p, d)
            }
        } catch (e: Exception) { AppLog.e("követés letöltés", e) }
        loadEntries(p, d)
    }

    private fun loadEntries(p: Followed, d: FollowData) {
        val (code, body) = Relay.db(this, "GET", "s/${p.channel}/e")
        if (code != 200) return
        val text = body.trim().removeSurrounding("\"")
        if (text == "null") return
        val plain = Relay.decrypt(p.key, text) ?: return
        try {
            val arr = JSONArray(plain)
            d.setRecent((0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Entry::fromJson) },
                System.currentTimeMillis() - 48 * 3600_000L)
            Follow.changed()
        } catch (_: Exception) {}
    }

    private fun parsePoint(s: String): Point? {
        val f = s.split(',')
        if (f.size < 4) return null
        val t = f[0].toLongOrNull() ?: return null
        return Point(t, f[1].toIntOrNull() ?: return null, f[2].toIntOrNull() ?: 0, f[3].firstOrNull() ?: 'B')
    }

    /** A new "last" batch from the patient's phone. */
    private fun onLast(p: Followed, d: FollowData, data: String) {
        try {
            val o = JSONObject(data)
            if (o.optString("path") != "/") return
            if (o.isNull("data")) {
                // The whole channel was deleted: check once more, then stop.
                val (code, owner) = Relay.db(this, "GET", "s/${p.channel}/owner")
                if (code == 200 && owner.trim() == "null") revoked(p, d)
                return
            }
            val plain = Relay.decrypt(p.key, o.optString("data")) ?: return
            val batch = JSONObject(plain)
            val arr = batch.optJSONArray("p") ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONArray(i)?.let { a -> Point(a.getLong(0), a.getInt(1), a.optInt(2), a.optString(3, "B").firstOrNull() ?: 'B') }
            }
            batch.optJSONObject("st")?.let { st ->
                d.seen = st.optLong("t")
                d.minutesLeft = st.optLong("left", -1L).takeIf { it >= 0 }
            }
            if (batch.has("e")) loadEntries(p, d)
            if (d.add(list)) newValues(p, d)
            Follow.changed()
        } catch (e: Exception) {
            AppLog.e("követés adat", e)
        }
    }

    private fun newValues(p: Followed, d: FollowData) {
        val last = d.latest() ?: return
        if (System.currentTimeMillis() - last.time < 15 * 60_000L) Alerts.checkFollow(this, p, last)
        GlukoWidget.update(this)
        main.post { refreshNotification() }
    }

    private fun revoked(p: Followed, d: FollowData) {
        if (d.revoked) return
        d.revoked = true
        d.online = false
        AppLog.i("Követés: ${p.name} visszavonta a hozzáférést")
        Alerts.followRevoked(this, p)
        Follow.changed()
    }

    /** Once a minute: no-data alarms and the "x minutes ago" text. */
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.currentTimeMillis()
            for (p in Follow.people(this@FollowService)) {
                val d = Follow.data(this@FollowService, p)
                if (d.revoked) continue
                val last = d.latest()?.time ?: continue
                Alerts.checkFollowLoss(this@FollowService, p, (now - last) / 60_000L)
            }
            syncWorkers()
            refreshNotification()
            main.postDelayed(this, 60_000L)
        }
    }

    private fun refreshNotification() {
        try { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification()) } catch (_: Exception) {}
    }

    private fun notification(): Notification {
        val x = I18n.x
        val now = System.currentTimeMillis()
        val lines = Follow.people(this).map { p ->
            val d = Follow.data(this, p)
            val last = d.latest()
            when {
                d.revoked -> "${p.name}: ${x.revokedShort}"
                last == null -> "${p.name}: –"
                else -> {
                    val m = ((now - last.time) / 60_000L).toInt()
                    "${p.name}: ${I18n.num1(last.mmol)} ${arrowOf(last.trend)}  (${if (m < 1) I18n.t.now else I18n.t.minAgo(m)})"
                }
            }
        }
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = lines.joinToString("\n").ifBlank { x.following }
        return Notification.Builder(this, Alerts.LIVE_CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(lines.firstOrNull() ?: x.following)
            .setContentText(if (lines.size > 1) lines.drop(1).joinToString(" · ") else x.following)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .build()
    }
}

fun arrowOf(trend: Int) = when (trend) { 1 -> "↓"; 2 -> "↘"; 3 -> "→"; 4 -> "↗"; 5 -> "↑"; else -> "" }
