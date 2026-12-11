package hu.gluko.teszt

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home screen widget: current value, trend arrow, time of the value and the last 3 hours. */
class GlukoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        private const val TEXT = 0xFFECEEF2.toInt()
        private const val DIM = 0xFF8C929E.toInt()
        private const val LOW = 0xFFF06E6E.toInt()
        private const val HIGH = 0xFFF0BE5A.toInt()
        private const val ACCENT = 0xFF5EC4A0.toInt()

        private fun arrow(t: Int) = when (t) { 1 -> "↓"; 2 -> "↘"; 3 -> "→"; 4 -> "↗"; 5 -> "↑"; else -> "" }

        fun update(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, GlukoWidget::class.java))
                if (ids.isEmpty()) return
                // Each widget shows its own choice: this phone's sensor or a followed person.
                for (id in ids) manager.updateAppWidget(id, build(context, personOf(context, id)))
            } catch (e: Exception) {
                AppLog.e("widget", e)
            }
        }

        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("widgetek", Context.MODE_PRIVATE)

        /** Remember whose values widget [id] shows (null = own sensor). */
        fun setPerson(context: Context, id: Int, channel: String?) {
            prefs(context).edit().putString("w$id", channel ?: "").apply()
        }

        private fun personOf(context: Context, id: Int): Followed? {
            val ch = prefs(context).getString("w$id", "") ?: ""
            if (ch.isEmpty()) {
                // A phone only following shows the first followed person by default.
                return if (Settings.get(context).usesSensor) null else Follow.people(context).firstOrNull()
            }
            return Follow.people(context).firstOrNull { it.channel == ch }
        }

        private fun build(context: Context, person: Followed?): RemoteViews {
            val s = person?.let { Settings.forPerson(context, it.channel) } ?: Settings.get(context)
            val data = person?.let { Follow.data(context, it) }
            val now = System.currentTimeMillis()
            val latest = data?.latest() ?: if (person == null) History.get(context).latest() else null
            val v = RemoteViews(context.packageName, R.layout.widget)
            if (person != null) {
                v.setViewVisibility(R.id.widget_name, android.view.View.VISIBLE)
                v.setTextViewText(R.id.widget_name, person.name)
            } else v.setViewVisibility(R.id.widget_name, android.view.View.GONE)
            val stale = latest == null || now - latest.time > 15 * 60_000L
            if (latest == null) {
                v.setTextViewText(R.id.widget_value, "–")
                v.setTextViewText(R.id.widget_arrow, "")
                v.setTextViewText(R.id.widget_time, "–")
            } else {
                val color = when {
                    stale -> DIM
                    latest.mmol < s.low -> LOW
                    latest.mmol > s.high -> HIGH
                    else -> TEXT
                }
                v.setTextViewText(R.id.widget_value, I18n.num1(latest.mmol))
                v.setTextColor(R.id.widget_value, color)
                v.setTextViewText(R.id.widget_arrow, if (stale) "" else arrow(latest.trend))
                v.setTextColor(R.id.widget_arrow, color)
                val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(latest.time))
                v.setTextViewText(R.id.widget_time, if (stale) "$time · ${I18n.t.old}" else "$time · mmol/L")
            }
            val recent = data?.since(now - 3 * 3600_000L) ?: History.get(context).since(now - 3 * 3600_000L)
            v.setImageViewBitmap(R.id.widget_chart, chart(recent, now, s))
            // Today's steps on widgets showing this phone's own values: in the time line, since a small
            // widget has no room for one more line (it would be cut off).
            val own = Settings.get(context)
            v.setViewVisibility(R.id.widget_steps, android.view.View.GONE)
            if (person == null && own.stepsOn && Steps.hasPermission(context) && Steps.hasSensor(context)) {
                val steps = Steps.today(context)
                val time = if (latest == null) "–" else SimpleDateFormat("HH:mm", Locale.US).format(Date(latest.time)) +
                    if (stale) " · ${I18n.t.old}" else ""
                val part = I18n.h.stepsShort(steps)
                val text = android.text.SpannableString("$time · $part")
                text.setSpan(android.text.style.ForegroundColorSpan(if (steps >= own.stepGoal) ACCENT else DIM),
                    text.length - part.length, text.length, 0)
                v.setTextViewText(R.id.widget_time, text)
            }
            // Tapping opens the app on the same person.
            val open = PendingIntent.getActivity(
                context, 1 + (person?.channel?.hashCode() ?: 0) % 1000,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_VIEW, person?.channel ?: ""),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        /** Small 3 hour curve with the target band. */
        fun chart(points: List<Point>, now: Long, s: Settings): Bitmap {
            val w = 420
            val h = 160
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val from = now - 3 * 3600_000L
            val maxV = maxOf(13.0, (points.maxOfOrNull { it.mmol } ?: 0.0) + 1.0)
            val minV = 2.0
            fun x(t: Long) = w * ((t - from).toFloat() / (now - from))
            fun y(v: Double) = (h * (1 - (v.coerceIn(minV, maxV) - minV) / (maxV - minV))).toFloat()

            val band = Paint().apply { color = Color.argb(28, 94, 196, 160) }
            c.drawRect(0f, y(s.targetHigh), w.toFloat(), y(s.targetLow), band)
            val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = 2f; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
            }
            dash.color = Color.argb(150, 240, 110, 110); c.drawLine(0f, y(s.low), w.toFloat(), y(s.low), dash)
            dash.color = Color.argb(150, 240, 190, 90); c.drawLine(0f, y(s.high), w.toFloat(), y(s.high), dash)

            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 5f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
            for (i in 1 until points.size) {
                val a = points[i - 1]; val b = points[i]
                if (b.time - a.time > 20 * 60_000L) continue
                line.color = when { b.mmol < s.low -> LOW; b.mmol > s.high -> HIGH; else -> ACCENT }
                c.drawLine(x(a.time), y(a.mmol), x(b.time), y(b.mmol), line)
            }
            points.lastOrNull()?.let { p ->
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = when { p.mmol < s.low -> LOW; p.mmol > s.high -> HIGH; else -> TEXT } }
                c.drawCircle(x(p.time).coerceAtMost(w - 7f), y(p.mmol), 7f, dot)
            }
            return bmp
        }
    }
}
