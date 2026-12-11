package hu.gluko.teszt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

/**
 * PDF report for the doctor (A4): time in ranges, key metrics, the daily pattern (AGP),
 * a table per day and the curves of the last 14 days.
 */
object Report {
    private const val W = 595
    private const val H = 842
    private const val M = 40f

    private val bandColors = intArrayOf(0xFFB3261E.toInt(), 0xFFE05555.toInt(), 0xFF23966F.toInt(), 0xFFE0A030.toInt(), 0xFFE07A2E.toInt())
    private const val TEXT = 0xFF16191E.toInt()
    private const val DIM = 0xFF636B78.toInt()
    private const val LINE = 0xFFD3D7DD.toInt()

    private fun paint(size: Float, color: Int = TEXT, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = width; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }

    fun fileName(days: Int): String =
        "gluko_jelentes_${days}nap_${SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(Date())}.pdf"

    /** Writes the report for the last [days] days to [uri]. Returns a message for the user. */
    fun write(context: Context, uri: Uri, days: Int, lang: Lang = I18n.lang, person: Followed? = null): String =
        I18n.inLanguage(lang) { writeIn(context, uri, days, person) }

    private fun writeIn(context: Context, uri: Uri, days: Int, person: Followed?): String {
        val t = I18n.t
        val now = System.currentTimeMillis()
        val from = now - days * 24 * 3600_000L
        // Own sensor, or a followed person's values (then their name instead of the sensor serial).
        val data = person?.let { Follow.data(context, it) }
        val all = data?.allStored() ?: History.get(context).all()
        val points = all.filter { it.time in from..now }
        val stats = Stats.computeRange(all, from, now, days) ?: return t.notEnough
        val entries = (data?.entries ?: Entries.get(context).all()).filter { it.time in from..now }
        val serial = person?.name ?: (SensorStore.get(context).serial ?: "–")

        val doc = PdfDocument()
        var pageNo = 0
        fun newPage(): PdfDocument.Page {
            pageNo++
            val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            c.drawText("Gluora DiaTrack · ${t.reportTitle}", M, H - 20f, paint(8f, DIM))
            c.drawText("$pageNo", W - M - 10f, H - 20f, paint(8f, DIM))
            return page
        }

        // ---------------- page 1 ----------------
        var page = newPage()
        var c = page.canvas
        val dateFmt = SimpleDateFormat("yyyy.MM.dd.", t.locale)
        c.drawText(t.reportTitle, M, 62f, paint(22f, TEXT, true))
        c.drawText("${dateFmt.format(Date(from))} – ${dateFmt.format(Date(now))} (${t.nDays(days)})", M, 82f, paint(11f, DIM))
        c.drawText("${if (person != null) serial else t.sensorIs(serial)} · ${t.generatedAt} ${SimpleDateFormat("yyyy.MM.dd. HH:mm", t.locale).format(Date(now))}", M, 97f, paint(9f, DIM))

        var y = 125f
        c.drawText(t.inRange, M, y, paint(13f, TEXT, true))
        y += 12f
        // stacked bar, very high on the left as in common CGM reports? keep low → high from left to right
        var x = M
        val barW = W - 2 * M
        for (i in 0..4) {
            val w = (stats.bands[i] * barW).toFloat()
            if (w > 0.2f) c.drawRect(x, y, x + w, y + 16f, fill(bandColors[i]))
            x += w
        }
        y += 34f
        val l = Stats.limits
        val n1 = { v: Double -> I18n.num1(v) }
        val ranges = listOf("< ${n1(l[0])}", "${n1(l[0])}–${n1(l[1] - 0.1)}", "${n1(l[1])}–${n1(10.0)}", "${n1(10.1)}–${n1(13.9)}", "> ${n1(13.9)}")
        for (i in 4 downTo 0) {
            c.drawRect(M, y - 9f, M + 10f, y + 1f, fill(bandColors[i]))
            c.drawText(t.bandNames[i], M + 18f, y, paint(11f))
            c.drawText("${ranges[i]} mmol/L", M + 140f, y, paint(10f, DIM))
            c.drawText("${(stats.bands[i] * 100).roundToInt()}%", M + 270f, y, paint(11f, TEXT, true))
            c.drawText(t.perDay((stats.bands[i] * 24 * 60).roundToInt().toLong()), M + 320f, y, paint(10f, DIM))
            c.drawText(t.bandGoals[i], M + 440f, y, paint(10f, DIM))
            y += 17f
        }

        // metrics
        y += 10f
        val boxes = listOf(
            t.average to "${n1(stats.meanMmol)} mmol/L",
            t.sd to n1(stats.sdMmol),
            t.gmi to String.format(t.locale, "%.1f%% · %d mmol/mol", stats.gmiPercent, stats.gmiMmolMol.roundToInt()),
            t.cv to "${stats.cv.roundToInt()}%",
            t.coverage to "${(stats.coverage * 100).roundToInt()}%",
        )
        val bw = (W - 2 * M - 4 * 8f) / 5
        boxes.forEachIndexed { i, (label, value) ->
            val bx = M + i * (bw + 8f)
            c.drawRoundRect(RectF(bx, y, bx + bw, y + 46f), 6f, 6f, fill(0xFFF1F3F5.toInt()))
            c.drawText(label, bx + 7f, y + 15f, paint(8f, DIM))
            c.drawText(value, bx + 7f, y + 34f, paint(if (value.length > 12) 10f else 13f, TEXT, true))
        }
        y += 70f

        // AGP
        c.drawText(t.agpTitle, M, y, paint(13f, TEXT, true))
        c.drawText(t.agpLegend, M, y + 13f, paint(9f, DIM))
        y += 22f
        drawAgp(c, RectF(M + 22f, y, W - M, y + 230f), points)
        y += 260f
        val note = paint(8f, DIM)
        wrap(t.statsNote + " " + t.reportDisclaimer, W - 2 * M, note).forEach { line -> c.drawText(line, M, y, note); y += 11f }
        doc.finishPage(page)

        // ---------------- daily table ----------------
        val cal = Calendar.getInstance()
        fun dayStart(time: Long): Long {
            cal.timeInMillis = time
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        val dayStarts = ArrayList<Long>()
        var d = dayStart(now)
        while (d + 24 * 3600_000L > from) { dayStarts.add(d); cal.timeInMillis = d; cal.add(Calendar.DAY_OF_YEAR, -1); d = cal.timeInMillis }

        val cols = floatArrayOf(M, M + 95f, M + 150f, M + 210f, M + 300f, M + 370f, M + 450f)
        val heads = listOf(t.colDate, t.inRange, t.average, t.colRange, t.typeCarbs + " (g)", t.typeInsulin + " (${t.unitInsulin})", t.typeAlarm)
        page = newPage(); c = page.canvas
        c.drawText(t.dailyTitle, M, 62f, paint(15f, TEXT, true))
        y = 90f
        fun header() {
            heads.forEachIndexed { i, h -> c.drawText(h, cols[i], y, paint(9f, DIM, true)) }
            y += 6f
            c.drawLine(M, y, W - M, y, stroke(LINE, 1f))
            y += 14f
        }
        header()
        val dayFmt = SimpleDateFormat("MM.dd. EEE", t.locale)
        for (start in dayStarts) {
            if (y > H - 60f) {
                doc.finishPage(page); page = newPage(); c = page.canvas; y = 62f; header()
            }
            val end = start + 24 * 3600_000L
            val ds = Stats.computeRange(all, start, minOf(end, now))
            val dayPts = points.filter { it.time in start until end }
            val dayEntries = entries.filter { it.time in start until end }
            val carbs = dayEntries.filter { it.type == EntryType.CARBS }.sumOf { it.value ?: 0.0 }
            val insulin = dayEntries.filter { it.type == EntryType.INSULIN }.sumOf { it.value ?: 0.0 }
            val alarms = dayEntries.count { it.type == EntryType.ALARM }
            val cells = listOf(
                dayFmt.format(Date(start)),
                ds?.let { "${(it.bands[2] * 100).roundToInt()}%" } ?: "–",
                ds?.let { n1(it.meanMmol) } ?: "–",
                if (dayPts.isEmpty()) "–" else "${n1(dayPts.minOf { it.mmol })}–${n1(dayPts.maxOf { it.mmol })}",
                if (carbs > 0) carbs.roundToInt().toString() else "–",
                if (insulin > 0) Entry.num(insulin) else "–",
                if (alarms > 0) alarms.toString() else "–",
            )
            cells.forEachIndexed { i, v -> c.drawText(v, cols[i], y, paint(10f)) }
            y += 4f
            c.drawLine(M, y, W - M, y, stroke(0xFFEEF0F2.toInt(), 0.6f))
            y += 13f
        }
        doc.finishPage(page)

        // ---------------- daily curves (last 14 days) ----------------
        val curveDays = dayStarts.take(14)
        page = newPage(); c = page.canvas
        c.drawText(t.dailyGraphs, M, 62f, paint(15f, TEXT, true))
        val gw = (W - 2 * M - 16f) / 2
        val gh = 88f
        curveDays.forEachIndexed { i, start ->
            val gx = M + (i % 2) * (gw + 16f)
            val gy = 80f + (i / 2) * (gh + 18f)
            c.drawText(dayFmt.format(Date(start)), gx, gy + 9f, paint(9f, DIM, true))
            drawDay(c, RectF(gx, gy + 14f, gx + gw, gy + gh), start, points, entries)
        }
        doc.finishPage(page)

        // ---------------- weight, blood pressure, steps (own data only) ----------------
        if (person == null) {
            val st = Settings.get(context)
            val ms = Measures.get(context)
            val weights = if (st.weightOn) ms.all(Measure.WEIGHT).filter { it.time in from..now } else emptyList()
            val bps = if (st.bpOn) ms.all(Measure.BP).filter { it.time in from..now } else emptyList()
            val stepDays = if (st.stepsOn) Steps.lastDays(context, days).filter { it.second > 0 } else emptyList()
            if (weights.isNotEmpty() || bps.isNotEmpty() || stepDays.isNotEmpty()) {
                val h = I18n.h
                page = newPage(); c = page.canvas
                c.drawText(h.reportHealth, M, 62f, paint(15f, TEXT, true))
                y = 92f
                val gfmt = SimpleDateFormat("MM.dd. HH:mm", t.locale)
                fun boxes(items: List<Pair<String, String>>) {
                    val bw2 = (W - 2 * M - (items.size - 1) * 8f) / items.size
                    items.forEachIndexed { i, (label, value) ->
                        val bx = M + i * (bw2 + 8f)
                        c.drawRoundRect(RectF(bx, y, bx + bw2, y + 42f), 6f, 6f, fill(0xFFF1F3F5.toInt()))
                        c.drawText(label, bx + 7f, y + 14f, paint(8f, DIM))
                        c.drawText(value, bx + 7f, y + 32f, paint(12f, TEXT, true))
                    }
                    y += 54f
                }
                fun list(lines: List<String>) {
                    // Readings in three columns, newest first; at most what fits.
                    val colW = (W - 2 * M) / 3
                    val rows = minOf((lines.size + 2) / 3, 12)
                    lines.take(rows * 3).forEachIndexed { i, line ->
                        c.drawText(line, M + (i / rows) * colW, y + (i % rows) * 12f, paint(8.5f, DIM))
                    }
                    y += rows * 12f + 16f
                }
                if (weights.isNotEmpty()) {
                    c.drawText(h.pageWeight + " (kg)", M, y, paint(12f, TEXT, true)); y += 10f
                    val first = weights.first(); val last = weights.last()
                    val pct = if (weights.size > 1 && first.a > 0) (last.a - first.a) / first.a * 100 else null
                    val bmi = if (st.heightCm > 0) last.a / Math.pow(st.heightCm / 100.0, 2.0) else null
                    boxes(listOf(
                        h.firstLast to "${n1(first.a)} → ${n1(last.a)}",
                        h.change to (pct?.let { (if (it > 0) "+" else "") + n1(last.a - first.a) + " kg · " + (if (it > 0) "+" else "") + n1(it) + "%" } ?: "–"),
                        h.bmi to (bmi?.let { n1(it) } ?: "–"),
                        h.count to "${weights.size}",
                    ))
                    lineChart(c, RectF(M + 26f, y, W - M, y + 110f), from, now, listOf(weights.map { it.time to it.a } to 0xFF23966F.toInt()), 1)
                    y += 128f
                    list(weights.reversed().map { "${gfmt.format(Date(it.time))}   ${n1(it.a)} kg" })
                }
                if (bps.isNotEmpty()) {
                    if (y > H - 300f) { doc.finishPage(page); page = newPage(); c = page.canvas; y = 62f }
                    c.drawText(h.pageBp + " (mmHg)", M, y, paint(12f, TEXT, true)); y += 10f
                    val pulses = bps.filter { it.c > 0 }.map { it.c }
                    boxes(listOf(
                        h.average to "${bps.map { it.a }.average().roundToInt()}/${bps.map { it.b }.average().roundToInt()}",
                        h.pulseAvg to (if (pulses.isEmpty()) "–" else "${pulses.average().roundToInt()}"),
                        h.under140 to "${(bps.count { it.a < 140 && it.b < 90 } * 100.0 / bps.size).roundToInt()}%",
                        h.count to "${bps.size}",
                    ))
                    lineChart(c, RectF(M + 26f, y, W - M, y + 110f), from, now, listOf(
                        bps.map { it.time to it.a } to 0xFFE07A2E.toInt(),
                        bps.map { it.time to it.b } to 0xFF23966F.toInt(),
                        bps.filter { it.c > 0 }.map { it.time to it.c } to 0xFFA0A6B0.toInt(),
                    ), 0)
                    y += 118f
                    c.drawText("— ${h.systolic}   — ${h.diastolic}   — ${h.pulse}", M + 26f, y, paint(8f, DIM)); y += 16f
                    list(bps.reversed().map { "${gfmt.format(Date(it.time))}   ${it.a.roundToInt()}/${it.b.roundToInt()}" + if (it.c > 0) " · ${it.c.roundToInt()}" else "" })
                }
                if (stepDays.isNotEmpty()) {
                    if (y > H - 110f) { doc.finishPage(page); page = newPage(); c = page.canvas; y = 62f }
                    c.drawText(h.pageSteps, M, y, paint(12f, TEXT, true)); y += 10f
                    val goal = st.stepGoal
                    boxes(listOf(
                        h.stepsAvg to I18n.num0(stepDays.map { it.second }.average().roundToInt()),
                        h.goalLabel to I18n.num0(goal),
                        h.goalDays to "${stepDays.count { it.second >= goal }} / ${stepDays.size}",
                    ))
                }
                doc.finishPage(page)
            }
        }

        return try {
            context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) } ?: return t.openFail
            AppLog.i("PDF jelentés: $days nap, $pageNo oldal")
            t.pdfDone
        } catch (e: Exception) {
            AppLog.e("PDF", e)
            t.openFail
        } finally {
            doc.close()
        }
    }

    /** Simple time chart for the weight and blood pressure readings. */
    private fun lineChart(c: Canvas, r: RectF, from: Long, to: Long, series: List<Pair<List<Pair<Long, Double>>, Int>>, decimals: Int) {
        val all = series.flatMap { it.first }
        if (all.isEmpty()) return
        val lo0 = all.minOf { it.second }; val hi0 = all.maxOf { it.second }
        val pad = ((hi0 - lo0) * 0.15).coerceAtLeast(if (decimals == 0) 5.0 else 0.5)
        val lo = lo0 - pad; val hi = hi0 + pad
        fun x(t: Long) = r.left + r.width() * ((t - from).toFloat() / (to - from).coerceAtLeast(1))
        fun y(v: Double) = (r.bottom - r.height() * ((v - lo) / (hi - lo))).toFloat()
        val label = paint(7.5f, DIM)
        for (k in 0..2) {
            val v = lo + (hi - lo) * (0.15 + 0.35 * k)
            c.drawLine(r.left, y(v), r.right, y(v), stroke(LINE, 0.6f))
            c.drawText(if (decimals == 0) "${v.roundToInt()}" else I18n.num1(v), r.left - 24f, y(v) + 3f, label)
        }
        for ((pts, color) in series) {
            val p = stroke(color, 1.4f)
            for (i in 1 until pts.size) c.drawLine(x(pts[i - 1].first), y(pts[i - 1].second), x(pts[i].first), y(pts[i].second), p)
            pts.forEach { c.drawCircle(x(it.first), y(it.second), 2f, fill(color)) }
        }
    }

    private fun wrap(text: String, width: Float, p: Paint): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (word in text.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(next) > width && line.isNotEmpty()) { out.add(line); line = word } else line = next
        }
        if (line.isNotEmpty()) out.add(line)
        return out
    }

    /** y axis 2..20 mmol/L with the target band, used by both chart kinds. */
    private fun frame(c: Canvas, r: RectF, labels: Boolean): (Double) -> Float {
        val min = 2.0
        val max = 20.0
        val yOf = { v: Double -> r.bottom - ((v.coerceIn(min, max) - min) / (max - min)).toFloat() * r.height() }
        c.drawRect(r.left, yOf(10.0), r.right, yOf(3.9), fill(0xFFE8F5EF.toInt()))
        val grid = stroke(LINE, 0.6f)
        for (g in listOf(3.9, 10.0, 13.9)) c.drawLine(r.left, yOf(g), r.right, yOf(g), grid)
        c.drawRect(r, stroke(LINE, 0.8f))
        if (labels) {
            val p = paint(8f, DIM)
            for (g in listOf(3.9, 10.0, 13.9, 20.0)) {
                val s = I18n.num1(g)
                c.drawText(s, r.left - p.measureText(s) - 4f, yOf(g) + 3f, p)
            }
        }
        return yOf
    }

    /** Ambulatory glucose profile: 5–95% and 25–75% bands and the median for each half hour of the day. */
    private fun drawAgp(c: Canvas, r: RectF, points: List<Point>) {
        val yOf = frame(c, r, true)
        val cal = Calendar.getInstance()
        val bins = Array(48) { ArrayList<Double>() }
        for (p in points) {
            cal.timeInMillis = p.time
            val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            // each value also counts for the neighbouring half hours, which smooths the profile
            val b = minute / 30
            for (k in -1..1) bins[(b + k + 48) % 48].add(p.mmol)
        }
        fun pct(list: List<Double>, q: Double): Double {
            val s = list.sorted()
            val pos = q * (s.size - 1)
            val lo = pos.toInt()
            val hi = minOf(lo + 1, s.size - 1)
            return s[lo] + (s[hi] - s[lo]) * (pos - lo)
        }
        val xOf = { i: Int -> r.left + (i + 0.5f) / 48f * r.width() }
        val valid = (0 until 48).filter { bins[it].size >= 5 }
        if (valid.size >= 2) {
            fun band(qLo: Double, qHi: Double, color: Int) {
                val path = Path()
                valid.forEachIndexed { k, i -> val px = xOf(i); val py = yOf(pct(bins[i], qHi)); if (k == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                valid.reversed().forEach { i -> path.lineTo(xOf(i), yOf(pct(bins[i], qLo))) }
                path.close()
                c.drawPath(path, fill(color))
            }
            band(0.05, 0.95, 0x334A7BD0)
            band(0.25, 0.75, 0x664A7BD0)
            val med = Path()
            valid.forEachIndexed { k, i -> val px = xOf(i); val py = yOf(pct(bins[i], 0.5)); if (k == 0) med.moveTo(px, py) else med.lineTo(px, py) }
            c.drawPath(med, stroke(0xFF1F4E9C.toInt(), 2f))
        }
        val p = paint(8f, DIM)
        for (h in 0..24 step 3) {
            val px = r.left + h / 24f * r.width()
            val s = String.format("%02d:00", h % 24)
            c.drawText(s, (px - p.measureText(s) / 2).coerceIn(r.left, r.right - p.measureText(s)), r.bottom + 12f, p)
        }
    }

    /** One day's curve with markers for carbs, insulin and finger-stick values. */
    private fun drawDay(c: Canvas, r: RectF, start: Long, points: List<Point>, entries: List<Entry>) {
        val yOf = frame(c, r, false)
        val end = start + 24 * 3600_000L
        val xOf = { t: Long -> r.left + ((t - start).toFloat() / (end - start)) * r.width() }
        val day = points.filter { it.time in start until end }.sortedBy { it.time }
        val line = stroke(0xFF1F4E9C.toInt(), 1.2f)
        for (i in 1 until day.size) {
            val a = day[i - 1]; val b = day[i]
            if (b.time - a.time > 20 * 60_000L) continue
            c.drawLine(xOf(a.time), yOf(a.mmol), xOf(b.time), yOf(b.mmol), line)
        }
        for (e in entries) {
            if (e.time !in start until end) continue
            val ex = xOf(e.time)
            when (e.type) {
                EntryType.CARBS -> c.drawCircle(ex, r.bottom - 4f, 2.6f, fill(0xFFD9761E.toInt()))
                EntryType.INSULIN -> c.drawCircle(ex, r.bottom - 4f, 2.6f, fill(0xFF2F6FD0.toInt()))
                EntryType.GLUCOSE -> e.value?.let { c.drawCircle(ex, yOf(it), 2.6f, stroke(TEXT, 1f)) }
                else -> {}
            }
        }
        val p = paint(6.5f, DIM)
        for (h in listOf(6, 12, 18)) {
            val px = r.left + h / 24f * r.width()
            c.drawLine(px, r.top, px, r.bottom, Paint().apply { color = LINE; strokeWidth = 0.4f; pathEffect = DashPathEffect(floatArrayOf(2f, 2f), 0f) })
            c.drawText("$h", px - 3f, r.bottom + 8f, p)
        }
    }
}
