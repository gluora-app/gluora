package hu.gluko.teszt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.Stroke
import hu.gluko.teszt.Entry
import hu.gluko.teszt.EntryType
import hu.gluko.teszt.Point
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * Glucose curve for the last [hours] hours.
 * Target band, dashed alarm lines, line coloured by range, and the latest point highlighted.
 */
@Composable
fun GlucoseChart(
    points: List<Point>,
    hours: Int,
    now: Long,
    low: Double,
    high: Double,
    targetLow: Double,
    targetHigh: Double,
    modifier: Modifier = Modifier,
    entries: List<Entry> = emptyList(),
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Palette.Dim, fontSize = 11.sp)
    val fmt = SimpleDateFormat("HH:mm", Locale.US)

    Canvas(modifier) {
        val left = 30.dp.toPx()
        val bottom = 22.dp.toPx()
        val top = 6.dp.toPx()
        val right = 8.dp.toPx()
        val w = size.width - left - right
        val h = size.height - top - bottom
        val from = now - hours * 3600_000L

        val maxValue = points.maxOfOrNull { it.mmol } ?: 0.0
        val yMax = max(15.0, ceil((maxValue + 1.0) / 3.0) * 3.0)
        val yMin = 2.0
        fun x(t: Long) = left + w * ((t - from).toFloat() / (now - from).toFloat())
        fun y(v: Double) = top + h * (1f - ((v.coerceIn(yMin, yMax) - yMin) / (yMax - yMin)).toFloat())

        // target band
        drawRect(
            color = Palette.Accent.copy(alpha = 0.08f),
            topLeft = Offset(left, y(targetHigh)),
            size = Size(w, y(targetLow) - y(targetHigh)),
        )

        // horizontal grid + labels
        var g = 3.0
        while (g <= yMax) {
            val yy = y(g)
            drawLine(Palette.Faint.copy(alpha = 0.5f), Offset(left, yy), Offset(left + w, yy), strokeWidth = 1f)
            val t = measurer.measure(g.toInt().toString(), labelStyle)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), yy - t.size.height / 2f))
            g += 3.0
        }

        // alarm lines
        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
        drawLine(Palette.Low.copy(alpha = 0.7f), Offset(left, y(low)), Offset(left + w, y(low)), 1.5.dp.toPx(), pathEffect = dash)
        drawLine(Palette.High.copy(alpha = 0.7f), Offset(left, y(high)), Offset(left + w, y(high)), 1.5.dp.toPx(), pathEffect = dash)

        // time labels on whole hours
        val step = when {
            hours <= 3 -> 1
            hours <= 6 -> 2
            hours <= 12 -> 3
            else -> 6
        }
        val cal = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.HOUR_OF_DAY, 1)
        }
        while (cal.timeInMillis < now) {
            if (cal.get(Calendar.HOUR_OF_DAY) % step == 0) {
                val xx = x(cal.timeInMillis)
                drawLine(Palette.Faint.copy(alpha = 0.35f), Offset(xx, top), Offset(xx, top + h), strokeWidth = 1f)
                val t = measurer.measure(fmt.format(Date(cal.timeInMillis)), labelStyle)
                val lx = (xx - t.size.width / 2f).coerceIn(left, left + w - t.size.width)
                drawText(t, topLeft = Offset(lx, top + h + 4.dp.toPx()))
            }
            cal.add(Calendar.HOUR_OF_DAY, 1)
        }

        // curve: segments coloured by range, broken over gaps longer than 20 minutes
        val visible = points.filter { it.time >= from - 15 * 60_000L && it.time <= now }
        val stroke = 2.5.dp.toPx()
        for (i in 1 until visible.size) {
            val a = visible[i - 1]
            val b = visible[i]
            if (b.time - a.time > 20 * 60_000L || b.time <= from) continue
            // A segment starting before the window is cut at the window's left edge.
            val (sx, sy) = if (a.time < from) {
                val f = (from - a.time).toFloat() / (b.time - a.time)
                left to y(a.mmol + (b.mmol - a.mmol) * f)
            } else x(a.time) to y(a.mmol)
            drawLine(
                color = rangeColor(b.mmol, low, high).copy(alpha = 0.95f),
                start = Offset(sx, sy),
                end = Offset(x(b.time), y(b.mmol)),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        if (visible.size == 1 && visible[0].time >= from) {
            val p = visible[0]
            drawCircle(rangeColor(p.mmol, low, high), 2.5.dp.toPx(), Offset(x(p.time), y(p.mmol)))
        }
        // diary entries: finger-stick glucose as a ring at its value, the rest as dots along the bottom
        for (e in entries) {
            if (e.time < from || e.time > now || e.type == EntryType.ALARM) continue
            val ex = x(e.time)
            val col = EntryIcons.color(e.type)
            if (e.type == EntryType.GLUCOSE && e.value != null) {
                val c = Offset(ex, y(e.value))
                drawCircle(Palette.Background, 5.dp.toPx(), c)
                drawCircle(col, 5.dp.toPx(), c, style = Stroke(2.dp.toPx()))
            } else {
                val by = top + h - 7.dp.toPx()
                drawLine(col.copy(alpha = 0.22f), Offset(ex, top), Offset(ex, by), strokeWidth = 1.5.dp.toPx())
                drawCircle(col, 4.5.dp.toPx(), Offset(ex, by))
            }
        }

        visible.lastOrNull()?.let { p ->
            val c = Offset(x(p.time), y(p.mmol))
            val col = rangeColor(p.mmol, low, high)
            drawCircle(col.copy(alpha = 0.18f), 9.dp.toPx(), c)
            drawCircle(col, 4.5.dp.toPx(), c)
        }
    }
}
