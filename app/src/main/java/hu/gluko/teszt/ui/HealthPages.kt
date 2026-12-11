package hu.gluko.teszt.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gluko.teszt.I18n
import hu.gluko.teszt.Measure
import hu.gluko.teszt.h
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import kotlin.math.roundToInt

// ------------------------------------------------------------------ pager

/** The main screen's pages, swiped sideways: steps ← glucose → weight → blood pressure. */
@Composable
fun HomePager(pages: List<String>, start: String, page: @Composable (String) -> Unit) {
    if (pages.size <= 1) { page(start); return }
    val state = rememberPagerState(initialPage = pages.indexOf(start).coerceAtLeast(0)) { pages.size }
    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        HorizontalPager(state = state, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { i -> page(pages[i]) }
        // Dots: which page is shown. Above the entry bar on the glucose page.
        val bottom = if (pages[state.currentPage] == "glucose") 86.dp else 18.dp
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            pages.indices.forEach { i ->
                Box(Modifier.size(if (i == state.currentPage) 8.dp else 6.dp).clip(CircleShape)
                    .background(if (i == state.currentPage) Palette.Accent else Palette.Faint))
            }
        }
    }
}

@Composable
private fun PageHeader(title: String, onSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = I18n.t.settings, tint = Palette.Dim) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun PageColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Background).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) { content() }
}

@Composable
private fun RowScope.Box3(title: String, value: String, sub: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Palette.Surface)
            .let { if (onClick != null) it.clickable { onClick() } else it }.padding(14.dp)
    ) {
        Text(title, color = Palette.Dim, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Text(sub, color = Palette.Dim, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)
    ) { Text(I18n.h.add, style = MaterialTheme.typography.titleMedium) }
}

private fun dayTime(t: Long): String =
    DateTimeFormatter.ofPattern("MMM d. HH:mm", I18n.t.locale).format(Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()))

private fun dayOnly(t: Long): String =
    DateTimeFormatter.ofPattern("MMM d.", I18n.t.locale).format(Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()))

// ------------------------------------------------------------------ steps

class StepsState(
    val today: Int, val goal: Int, val days: List<Pair<LocalDate, Int>>,
    val hasSensor: Boolean, val hasPermission: Boolean,
    /** Estimated length of one step in metres (from the height, or an average). */
    val strideM: Double = 0.75,
) {
    fun km(steps: Int): String = I18n.num1(steps * strideM / 1000)
}

@Composable
fun StepsPage(s: StepsState, onAllow: () -> Unit, onGoal: (Int) -> Unit, onSettings: () -> Unit) {
    val h = I18n.h
    PageColumn {
        PageHeader(h.pageSteps, onSettings)
        when {
            !s.hasSensor -> Card { Text(h.noStepSensor, style = MaterialTheme.typography.bodyLarge) }
            !s.hasPermission -> Card {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(h.stepsNoPerm, style = MaterialTheme.typography.bodyLarge)
                    Text(h.stepsStart, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                    AddButtonText(h.allow, onAllow)
                }
            }
        }
        // Today and progress to the goal
        Card {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(h.today, color = Palette.Dim, style = MaterialTheme.typography.labelMedium)
                Text(I18n.num0(s.today), fontSize = 64.sp, color = if (s.today >= s.goal) Palette.Accent else Palette.Text)
                Text("${h.steps} · ≈ ${s.km(s.today)} km", color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                val share = (s.today.toFloat() / s.goal.coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Palette.SurfaceHigh)) {
                    Box(Modifier.fillMaxWidth(share).height(10.dp).clip(RoundedCornerShape(50)).background(Palette.Accent))
                }
                Spacer(Modifier.height(8.dp))
                Text(if (s.today >= s.goal) h.goalReached else h.stepsLeft(s.goal - s.today),
                    color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }
        // The last 14 days with the goal line
        Card { StepBars(s.days.takeLast(14), s.goal, 170.dp) }
        val last7 = s.days.takeLast(7).map { it.second }
        val last30 = s.days.takeLast(30).map { it.second }
        val known30 = last30.filter { it > 0 }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box3(h.avg7, I18n.num0(last7.average().roundToInt()), "${h.steps} · ≈ ${s.km(last7.average().roundToInt())} km")
            Box3(h.avg30, I18n.num0(last30.average().roundToInt()), "${h.steps} · ≈ ${s.km(last30.average().roundToInt())} km")
            val pct = if (known30.isEmpty()) "–" else "${(known30.count { it >= s.goal } * 100.0 / known30.size).roundToInt()}%"
            Box3(h.goalDays, pct, h.days30)
        }
        Text(h.kmNote, color = Palette.Faint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
        // Daily minimum
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.goalLabel, style = MaterialTheme.typography.titleMedium)
                    Text(h.goal(s.goal) + " · ≈ ${s.km(s.goal)} km", color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                }
                StepPill("−") { onGoal((s.goal - 500).coerceAtLeast(500)) }
                Spacer(Modifier.width(8.dp))
                StepPill("+") { onGoal((s.goal + 500).coerceAtMost(50_000)) }
            }
        }
    }
}

@Composable
private fun AddButtonText(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)
    ) { Text(text) }
}

@Composable
private fun StepPill(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Palette.SurfaceHigh).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(label, style = MaterialTheme.typography.titleLarge) }
}

@Composable
private fun StepBars(days: List<Pair<LocalDate, Int>>, goal: Int, height: Dp) {
    val accent = Palette.Accent; val dim = Palette.Faint; val text = Palette.Dim
    Canvas(Modifier.fillMaxWidth().height(height)) {
        if (days.isEmpty()) return@Canvas
        val labelH = 18.dp.toPx()
        val chartH = size.height - labelH
        val max = (days.maxOf { it.second }.coerceAtLeast(goal) * 1.12f).coerceAtLeast(1f)
        val slot = size.width / days.size
        val bw = slot * 0.62f
        val paint = android.graphics.Paint().apply { color = text.toArgb(); textSize = 10.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        days.forEachIndexed { i, (d, v) ->
            val x = i * slot + (slot - bw) / 2
            val bh = chartH * v / max
            drawRoundRect(if (v >= goal) accent else dim, Offset(x, chartH - bh), androidx.compose.ui.geometry.Size(bw, bh),
                androidx.compose.ui.geometry.CornerRadius(bw / 3, bw / 3))
            if (i % 2 == days.size % 2 || i == days.lastIndex) drawContext.canvas.nativeCanvas.drawText("${d.dayOfMonth}", x + bw / 2, size.height - 3.dp.toPx(), paint)
        }
        val gy = chartH - chartH * goal / max
        drawLine(text, Offset(0f, gy), Offset(size.width, gy), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    }
}

// ------------------------------------------------------------------ weight

class MeasureState(val items: List<Measure>, val rangeDays: Int, val heightCm: Int, val now: Long)

private val RANGE_DAYS = listOf(30, 90, 365, 0)

private fun inRange(s: MeasureState) = if (s.rangeDays == 0) s.items else s.items.filter { it.time >= s.now - s.rangeDays * 86_400_000L }

@Composable
private fun RangePills(rangeDays: Int, onRange: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RANGE_DAYS.forEachIndexed { i, d -> Pill(I18n.h.ranges[i], d == rangeDays, Modifier.weight(1f)) { onRange(d) } }
    }
}

@Composable
fun WeightPage(s: MeasureState, onAdd: () -> Unit, onEdit: (Measure) -> Unit, onRange: (Int) -> Unit,
               onHeight: () -> Unit, onSettings: () -> Unit) {
    val h = I18n.h
    val shown = inRange(s)
    val latest = s.items.lastOrNull()
    PageColumn {
        PageHeader(h.pageWeight, onSettings)
        Card {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (latest == null) Text(h.noWeight, color = Palette.Dim, textAlign = TextAlign.Center)
                else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(I18n.num1(latest.a), fontSize = 64.sp)
                        Text(" kg", color = Palette.Dim, fontSize = 22.sp, modifier = Modifier.padding(bottom = 12.dp))
                    }
                    Text("${h.latest}: ${dayTime(latest.time)}", color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RangePills(s.rangeDays, onRange)
                LineChart(listOf(shown.map { it.time to it.a } to Palette.Accent), s.now, s.rangeDays, 190.dp, decimals = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val first = shown.firstOrNull()
            val change = if (first != null && latest != null && first.a > 0 && shown.size > 1)
                (latest.a - first.a) / first.a * 100 else null
            Box3(h.change, change?.let { (if (it > 0) "+" else "") + I18n.num1(it) + "%" } ?: "–", h.inRange)
            val bmi = if (latest != null && s.heightCm > 0) latest.a / Math.pow(s.heightCm / 100.0, 2.0) else null
            Box3(h.bmi, bmi?.let { I18n.num1(it) } ?: "–", if (s.heightCm > 0) "${s.heightCm} cm" else h.heightAsk, onHeight)
            Box3(h.average, if (shown.isEmpty()) "–" else I18n.num1(shown.map { it.a }.average()), "kg · ${h.inRange}")
        }
        AddButton(onAdd)
        History(s.items.reversed().take(30), { "${I18n.num1(it.a)} kg" }, onEdit)
    }
}

// ------------------------------------------------------------------ blood pressure

@Composable
fun BpPage(s: MeasureState, onAdd: () -> Unit, onEdit: (Measure) -> Unit, onRange: (Int) -> Unit, onSettings: () -> Unit) {
    val h = I18n.h
    val shown = inRange(s)
    val latest = s.items.lastOrNull()
    PageColumn {
        PageHeader(h.pageBp, onSettings)
        Card {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (latest == null) Text(h.noBp, color = Palette.Dim, textAlign = TextAlign.Center)
                else {
                    Text("${latest.a.roundToInt()}/${latest.b.roundToInt()}", fontSize = 60.sp, color = bpColor(latest))
                    Text("mmHg" + if (latest.c > 0) " · ${h.pulse} ${latest.c.roundToInt()}" else "", color = Palette.Dim,
                        style = MaterialTheme.typography.bodyLarge)
                    Text("${h.latest}: ${dayTime(latest.time)}", color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RangePills(s.rangeDays, onRange)
                LineChart(
                    listOf(
                        shown.map { it.time to it.a } to Palette.High,
                        shown.map { it.time to it.b } to Palette.Accent,
                        shown.filter { it.c > 0 }.map { it.time to it.c } to Palette.Faint,
                    ), s.now, s.rangeDays, 200.dp, decimals = 0
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Legend(Palette.High, h.systolic); Legend(Palette.Accent, h.diastolic); Legend(Palette.Faint, h.pulse)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val week = s.items.filter { it.time >= s.now - 7 * 86_400_000L }
            Box3(h.avg7, if (week.isEmpty()) "–" else "${week.map { it.a }.average().roundToInt()}/${week.map { it.b }.average().roundToInt()}", "mmHg")
            val pulses = shown.filter { it.c > 0 }.map { it.c }
            Box3(h.pulseAvg, if (pulses.isEmpty()) "–" else "${pulses.average().roundToInt()}", "/min · ${h.inRange}")
            Box3(h.under140, if (shown.isEmpty()) "–" else "${(shown.count { it.a < 140 && it.b < 90 } * 100.0 / shown.size).roundToInt()}%", h.inRange)
        }
        AddButton(onAdd)
        History(s.items.reversed().take(30), { "${it.a.roundToInt()}/${it.b.roundToInt()}" + if (it.c > 0) " · ${it.c.roundToInt()}" else "" }, onEdit)
    }
}

/** Colour by the usual European categories, for orientation only. */
private fun bpColor(m: Measure): Color = when {
    m.a >= 140 || m.b >= 90 -> Palette.Low
    m.a >= 130 || m.b >= 85 -> Palette.High
    else -> Palette.Text
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Palette.Dim, fontSize = 12.sp)
    }
}

@Composable
private fun History(items: List<Measure>, label: (Measure) -> String, onEdit: (Measure) -> Unit) {
    if (items.isEmpty()) return
    Card {
        Column {
            Text(I18n.h.history, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            items.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable { onEdit(m) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayTime(m.time), color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
                    Text(label(m), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    if (m.note.isNotBlank()) Text(m.note, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ chart

/** Simple time chart: one or more lines over the chosen span, value labels on the left. */
@Composable
private fun LineChart(series: List<Pair<List<Pair<Long, Double>>, Color>>, now: Long, rangeDays: Int, height: Dp, decimals: Int) {
    val dim = Palette.Dim; val faint = Palette.SurfaceHigh
    val all = series.flatMap { it.first }
    if (all.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) { Text("–", color = Palette.Dim) }
        return
    }
    val from = if (rangeDays == 0) all.minOf { it.first } else now - rangeDays * 86_400_000L
    val to = if (rangeDays == 0) maxOf(all.maxOf { it.first }, from + 86_400_000L) else now
    val lo0 = all.minOf { it.second }; val hi0 = all.maxOf { it.second }
    val pad = ((hi0 - lo0) * 0.15).coerceAtLeast(if (decimals == 0) 5.0 else 0.5)
    val lo = lo0 - pad; val hi = hi0 + pad
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val left = 34.dp.toPx(); val bottom = 18.dp.toPx()
        val w = size.width - left; val hh = size.height - bottom
        fun x(t: Long) = left + w * ((t - from).toFloat() / (to - from).coerceAtLeast(1))
        fun y(v: Double) = (hh - hh * ((v - lo) / (hi - lo))).toFloat()
        val paint = android.graphics.Paint().apply { color = dim.toArgb(); textSize = 10.sp.toPx(); isAntiAlias = true }
        // Three grid lines with values
        for (k in 0..2) {
            val v = lo + (hi - lo) * (0.15 + 0.35 * k)
            drawLine(faint, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val label = if (decimals == 0) "${v.roundToInt()}" else I18n.num1(v)
            drawContext.canvas.nativeCanvas.drawText(label, 0f, y(v) + 4.dp.toPx(), paint)
        }
        // Dates at both ends
        paint.textAlign = android.graphics.Paint.Align.LEFT
        drawContext.canvas.nativeCanvas.drawText(dayOnly(from), left, size.height - 3.dp.toPx(), paint)
        paint.textAlign = android.graphics.Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(dayOnly(to), size.width, size.height - 3.dp.toPx(), paint)
        for ((pts, color) in series) drawSeries(pts.filter { it.first in from..to }, color, ::x, ::y)
    }
}

private fun DrawScope.drawSeries(pts: List<Pair<Long, Double>>, color: Color, x: (Long) -> Float, y: (Double) -> Float) {
    for (i in 1 until pts.size) {
        drawLine(color, Offset(x(pts[i - 1].first), y(pts[i - 1].second)), Offset(x(pts[i].first), y(pts[i].second)), 2.5.dp.toPx())
    }
    pts.forEach { drawCircle(color, 3.5.dp.toPx(), Offset(x(it.first), y(it.second))) }
}

// ------------------------------------------------------------------ dialogs

@Composable
private fun numberFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text,
    focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Dim,
    focusedLabelColor = Palette.Accent, unfocusedLabelColor = Palette.Dim, cursorColor = Palette.Accent,
)

@Composable
private fun NumberField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }.take(6)) },
        label = { Text(label) }, singleLine = true, colors = numberFieldColors(), modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

private fun parse(s: String): Double? = s.replace(',', '.').toDoubleOrNull()

private fun plain(v: Double, decimals: Int): String =
    if (v == 0.0) "" else if (decimals == 0) "${v.roundToInt()}" else I18n.num1(v)

/** New or edited weight / blood pressure entry. [existing] null = new one. */
@Composable
fun MeasureDialog(kind: String, existing: Measure?, onSave: (Measure) -> Unit, onDelete: (Long) -> Unit, onDismiss: () -> Unit) {
    val h = I18n.h
    val ctx = LocalContext.current
    val bp = kind == Measure.BP
    var a by remember { mutableStateOf(existing?.let { plain(it.a, if (bp) 0 else 1) } ?: "") }
    var b by remember { mutableStateOf(existing?.let { plain(it.b, 0) } ?: "") }
    var c by remember { mutableStateOf(existing?.let { plain(it.c, 0) } ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var time by remember { mutableStateOf(existing?.time ?: System.currentTimeMillis()) }
    var error by remember { mutableStateOf(false) }

    fun pickTime() {
        val cal = Calendar.getInstance().apply { timeInMillis = time }
        DatePickerDialog(ctx, { _, y, m, d ->
            TimePickerDialog(ctx, { _, hh, mm ->
                time = Calendar.getInstance().apply { set(y, m, d, hh, mm, 0) }.timeInMillis
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (bp) h.pageBp else h.pageWeight) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (bp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(a, h.systolic, { a = it }, Modifier.weight(1f))
                        NumberField(b, h.diastolic, { b = it }, Modifier.weight(1f))
                    }
                    NumberField(c, h.pulse, { c = it }, Modifier.fillMaxWidth())
                } else NumberField(a, "kg", { a = it }, Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it.take(60) }, label = { Text(h.note) }, singleLine = true,
                    colors = numberFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Surface).clickable { pickTime() }
                    .padding(14.dp)) {
                    Text(h.time, color = Palette.Dim, modifier = Modifier.weight(1f))
                    Text(dayTime(time), color = Palette.Accent)
                }
                if (error) Text(h.badValue, color = Palette.Low)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val va = parse(a); val vb = parse(b) ?: 0.0; val vc = parse(c) ?: 0.0
                val ok = if (bp) va != null && va in 50.0..260.0 && vb in 30.0..160.0 && (vc == 0.0 || vc in 25.0..230.0)
                         else va != null && va in 20.0..350.0
                if (!ok) { error = true; return@TextButton }
                onSave(Measure(existing?.id ?: System.currentTimeMillis(), time, kind, va!!, vb, vc, note.trim()))
            }) { Text(h.save, color = Palette.Accent) }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onDelete(existing.id) }) { Text(h.delete, color = Palette.Low) }
                TextButton(onClick = onDismiss) { Text(I18n.t.cancel, color = Palette.Text) }
            }
        },
        containerColor = Palette.SurfaceHigh,
    )
}

/** Height for the BMI. */
@Composable
fun HeightDialog(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    val h = I18n.h
    var v by remember { mutableStateOf(if (current > 0) "$current" else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(h.height) },
        text = { NumberField(v, h.height, { v = it.filter { ch -> ch.isDigit() } }, Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(onClick = { v.toIntOrNull()?.takeIf { it in 80..250 }?.let(onSave) }) { Text(h.save, color = Palette.Accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(I18n.t.cancel, color = Palette.Text) } },
        containerColor = Palette.SurfaceHigh,
    )
}
