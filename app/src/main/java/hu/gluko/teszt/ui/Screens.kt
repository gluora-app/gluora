package hu.gluko.teszt.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gluko.teszt.Conn
import hu.gluko.teszt.Entry
import hu.gluko.teszt.EntryType
import hu.gluko.teszt.I18n
import hu.gluko.teszt.h
import hu.gluko.teszt.Lang
import hu.gluko.teszt.Point
import hu.gluko.teszt.x
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything the main screen shows, gathered by the activity. */
class MainState(
    val latest: Point?,
    val now: Long,
    val delta15: Double?,
    val connection: Conn,
    val live: Boolean,
    val points: List<Point>,
    val day: List<Point>,
    val hours: Int,
    val low: Double,
    val high: Double,
    val targetLow: Double,
    val targetHigh: Double,
    val minutesLeft: Long?,
    val message: String?,
    val hasSensor: Boolean,
    val entries: List<Entry>,
    /** Title in the header: "Gluora" or the followed person's name. */
    val title: String = "Gluora",
    /** Viewing someone else's values: no entry bar, connection text of the follow. */
    val readOnly: Boolean = false,
    val statusText: String? = null,
    /** Choices at the top when this phone follows someone: channel (null = own) to label. */
    val views: List<Pair<String?, String>> = emptyList(),
    val viewing: String? = null,
    /** Text of an empty chart (own sensor: scan it; followed person: no data yet). */
    val noDataText: String? = null,
    /** Sensor about to end (or ended): shown as a coloured strip; [sensorEnded] makes it red. */
    val sensorNotice: String? = null,
    val sensorEnded: Boolean = false,
)

private fun fmt1(v: Double) = I18n.num1(v)

private fun arrow(trend: Int) = when (trend) {
    1 -> "↓"; 2 -> "↘"; 3 -> "→"; 4 -> "↗"; 5 -> "↑"; else -> ""
}

private fun ago(t: Long, now: Long): String {
    val m = ((now - t) / 60_000L).toInt()
    val tx = I18n.t
    return when {
        m < 1 -> tx.now
        m < 60 -> tx.minAgo(m)
        m < 24 * 60 -> tx.hoursAgo(m / 60)
        else -> tx.daysAgo(m / (24 * 60))
    }
}

@Composable
internal fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Palette.Surface)
            .padding(20.dp)
    ) { content() }
}

@Composable
internal fun Pill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.Accent else Palette.SurfaceHigh)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (selected) Palette.Background else Palette.Dim,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
    )
}

// ------------------------------------------------------------------ main

@Composable
fun MainScreen(
    s: MainState,
    onHours: (Int) -> Unit,
    onSettings: () -> Unit,
    onDiary: () -> Unit,
    onPick: (EntryType) -> Unit,
    onDelete: (Entry) -> Unit,
    onStats: () -> Unit,
    onShare: () -> Unit = {},
    onView: (String?) -> Unit = {},
) {
    val config = LocalConfiguration.current
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tx = I18n.t
    Column(Modifier.fillMaxSize().background(Palette.Background)) {
        if (landscape) {
            // Wide: value and stats on the left, a large chart on the right.
            val chartHeight = (config.screenHeightDp - 190).coerceAtLeast(160).dp
            Row(
                Modifier.weight(1f).fillMaxWidth().statusBarsPadding().displayCutoutPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    Modifier.weight(0.36f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Header(s, onSettings, onShare, onDiary, onView)
                    ValueCard(s, compact = true)
                    StatsRow(s, onStats)
                    SensorNotice(s)
                    s.message?.let { Card { Text(it, style = MaterialTheme.typography.bodyMedium) } }
                }
                Column(
                    Modifier.weight(0.64f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ChartCard(s, onHours, chartHeight)
                    EntriesCard(s, onDelete)
                }
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Header(s, onSettings, onShare, onDiary, onView)
                SensorNotice(s)
                ValueCard(s, compact = false)
                ChartCard(s, onHours, 220.dp)
                StatsRow(s, onStats)
                EntriesCard(s, onDelete)
                s.message?.let { Card { Text(it, style = MaterialTheme.typography.bodyMedium) } }
                if (!s.readOnly) Text(
                    if (s.hasSensor) tx.scanHint else tx.startHint,
                    color = Palette.Dim, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), textAlign = TextAlign.Center
                )
            }
        }
        if (!s.readOnly) EntryBar(onPick)
    }
}

/** Coloured strip when the sensor ends within 24 hours (amber) or has ended (red). */
@Composable
private fun SensorNotice(s: MainState) {
    val text = s.sensorNotice ?: return
    val color = if (s.sensorEnded) Palette.Low else Palette.High
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Text(text, color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Settings on the left, app name (or the followed person) in the middle, sharing and diary on the right. */
@Composable
private fun Header(s: MainState, onSettings: () -> Unit, onShare: () -> Unit, onDiary: () -> Unit, onView: (String?) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = I18n.t.settings, tint = Palette.Dim)
            }
            Spacer(Modifier.width(48.dp))
            Text(s.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = I18n.x.shareTitle, tint = Palette.Dim)
            }
            IconButton(onClick = onDiary) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = I18n.t.diary, tint = Palette.Dim)
            }
        }
        if (s.views.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center) {
                s.views.forEach { (ch, label) -> Pill(label, ch == s.viewing, Modifier.padding(horizontal = 3.dp)) { onView(ch) } }
            }
        }
    }
}

@Composable
private fun ValueCard(s: MainState, compact: Boolean) {
    val tx = I18n.t
    Card {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val p = s.latest
            val stale = p == null || s.now - p.time > 15 * 60_000L
            val color = if (p == null || stale) Palette.Dim else rangeColor(p.mmol, s.low, s.high)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (p == null) "–" else fmt1(p.mmol),
                    fontSize = if (compact) 64.sp else 88.sp, fontWeight = FontWeight.Light, color = color, letterSpacing = (-2).sp
                )
                if (p != null && !stale && arrow(p.trend).isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(arrow(p.trend), fontSize = if (compact) 42.sp else 56.sp, color = color, fontWeight = FontWeight.Light)
                }
            }
            Text("mmol/L", color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            val parts = mutableListOf<String>()
            if (p != null) parts += ago(p.time, s.now)
            s.delta15?.let { d ->
                parts += if (abs(d) >= 0.05) (if (d > 0) "+" else "−") + fmt1(abs(d)) + " " + tx.per15 else tx.unchanged15
            }
            if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Palette.SurfaceHigh).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.live) Palette.Accent else Palette.Dim))
                Spacer(Modifier.width(8.dp))
                Text(s.statusText ?: tx.conn(s.connection), style = MaterialTheme.typography.labelMedium, color = if (s.live) Palette.Accent else Palette.Dim)
            }
        }
    }
}

@Composable
private fun ChartCard(s: MainState, onHours: (Int) -> Unit, height: Dp) {
    val tx = I18n.t
    Card {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tx.chart, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                listOf(1, 3, 6, 12, 24).forEach { hrs ->
                    Pill("$hrs${tx.hourShort}", hrs == s.hours, Modifier.padding(start = 6.dp)) { onHours(hrs) }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (s.points.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
                    Text(s.noDataText ?: tx.noData, color = Palette.Dim, textAlign = TextAlign.Center)
                }
            } else {
                GlucoseChart(
                    s.points, s.hours, s.now, s.low, s.high, s.targetLow, s.targetHigh,
                    Modifier.fillMaxWidth().height(height), s.entries
                )
            }
        }
    }
}

@Composable
private fun StatsRow(s: MainState, onStats: () -> Unit) {
    val tx = I18n.t
    Row(Modifier.clip(RoundedCornerShape(20.dp)).clickable { onStats() }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val inRange = if (s.day.isEmpty()) null
            else s.day.count { it.mmol >= s.targetLow && it.mmol <= s.targetHigh } * 100.0 / s.day.size
        Stat(tx.inRange, inRange?.let { "${it.roundToInt()}%" } ?: "–", tx.last24h)
        Stat(tx.average, if (s.day.isEmpty()) "–" else fmt1(s.day.map { it.mmol }.average()), tx.last24hUnit)
        val left = s.minutesLeft
        Stat(
            tx.sensor,
            when {
                left == null -> "–"
                left <= 0 -> tx.expired
                left >= 24 * 60 -> tx.days(left / (24 * 60))
                else -> tx.hours(left / 60)
            },
            tx.remaining
        )
    }
}

@Composable
private fun EntriesCard(s: MainState, onDelete: (Entry) -> Unit) {
    val list = s.entries.filter { it.type != EntryType.ALARM }
    if (list.isEmpty()) return
    Card {
        Column {
            Text(I18n.t.entriesTitle(s.hours), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            // Someone else's entries can only be deleted by them.
            EntryList(list, if (s.readOnly) null else onDelete)
        }
    }
}

@Composable
private fun RowScope.Stat(title: String, value: String, sub: String) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Surface)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Text(title, color = Palette.Dim, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Normal, maxLines = 1)
        Text(sub, color = Palette.Dim, fontSize = 11.sp, maxLines = 1)
    }
}

// ------------------------------------------------------------------ diary

/**
 * The user's diary: own entries and alarms, grouped by day, newest first,
 * each with the sensor value at that time. Filter by type at the top.
 */
@Composable
fun DiaryScreen(entries: List<Entry>, sensorAt: (Long) -> Double?, onDelete: ((Entry) -> Unit)?, whose: String? = null, back: () -> Unit) {
    val tx = I18n.t
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = entries.filter { filter == null || it.type.name == filter }.sortedByDescending { it.time }
    val dayFmt = SimpleDateFormat(tx.dayPattern, tx.locale)
    val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    val cal = Calendar.getInstance()
    fun dayKey(t: Long): Int { cal.timeInMillis = t; return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR) }
    val today = dayKey(System.currentTimeMillis())
    val yesterday = dayKey(System.currentTimeMillis() - 24 * 3600_000L)
    val groups = shown.groupBy { dayKey(it.time) }.toList()

    Column(Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding().padding(horizontal = 14.dp)) {
        TopBar(if (whose != null) "${tx.diary} – $whose" else tx.diary, back)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            Pill(tx.filterAll, filter == null, Modifier.padding(end = 6.dp)) { filter = null }
            (EntryType.bar + EntryType.ALARM).forEach { t ->
                Pill(t.title, filter == t.name, Modifier.padding(end = 6.dp)) { filter = if (filter == t.name) null else t.name }
            }
        }
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tx.diaryEmpty, color = Palette.Dim)
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(groups, key = { it.first }) { (key, list) ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.Surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    val title = when (key) {
                        today -> tx.today
                        yesterday -> tx.yesterday
                        else -> dayFmt.format(Date(list.first().time)).replaceFirstChar { it.uppercase(tx.locale) }
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
                    list.forEach { e ->
                        val sv = if (e.type == EntryType.ALARM) null else sensorAt(e.time)?.let { tx.sensorAt(fmt1(it)) }
                        EntryRow(e, timeFmt.format(Date(e.time)), sv, if (e.type == EntryType.ALARM || onDelete == null) null else onDelete)
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

// ------------------------------------------------------------------ settings

class SettingsState(
    val mode: Int, val usesSensor: Boolean,
    /** Whose alarm limits are shown: choices (null = own) and the current one. */
    val alarmViews: List<Pair<String?, String>>, val alarmFor: String?, val alarmName: String?,
    val low: Double, val high: Double, val targetLow: Double, val targetHigh: Double,
    val lowOn: Boolean, val highOn: Boolean, val lossOn: Boolean, val lossMinutes: Int, val repeatMinutes: Int,
    val connection: Conn, val streamingEnabled: Boolean, val autoTakeOver: Boolean,
    val batteryOk: Boolean, val sensor: String?, val version: String,
    val headphone: Boolean,
    val loudAlarm: Boolean,
    val liveNotif: Boolean,
    val overrideSilent: Boolean,
    val vibrateOnly: Boolean,
    val watchMinutes: Int,
    val urgentOn: Boolean, val urgentLow: Double, val predictOn: Boolean, val predictMinutes: Int,
    val snoozeOn: Boolean, val nightOn: Boolean, val nightStart: Int, val nightEnd: Int,
    val nightLow: Double, val nightHigh: Double,
    val alarmSeconds: Int,
    val theme: Int,
    val language: Int,
    val stepsOn: Boolean = true, val weightOn: Boolean = true, val bpOn: Boolean = true, val heightCm: Int = 0,
)

class SettingsActions(
    val setMode: (Int) -> Unit, val setAlarmFor: (String?) -> Unit, val privacy: () -> Unit,
    val setLow: (Double) -> Unit, val setHigh: (Double) -> Unit,
    val setTargetLow: (Double) -> Unit, val setTargetHigh: (Double) -> Unit,
    val setLowOn: (Boolean) -> Unit, val setHighOn: (Boolean) -> Unit, val setLossOn: (Boolean) -> Unit,
    val setLossMinutes: (Int) -> Unit, val setRepeatMinutes: (Int) -> Unit,
    val startLive: () -> Unit, val stopLive: () -> Unit, val setAutoTakeOver: (Boolean) -> Unit,
    val battery: () -> Unit, val openLog: () -> Unit, val shareLog: () -> Unit, val back: () -> Unit,
    val soundSettings: () -> Unit, val testAlarm: () -> Unit, val setHeadphone: (Boolean) -> Unit,
    val setLoudAlarm: (Boolean) -> Unit, val setLiveNotif: (Boolean) -> Unit, val setOverrideSilent: (Boolean) -> Unit,
    val setVibrateOnly: (Boolean) -> Unit, val support: () -> Unit,
    val setWatchMinutes: (Int) -> Unit,
    val setUrgentOn: (Boolean) -> Unit, val setUrgentLow: (Double) -> Unit, val setPredictOn: (Boolean) -> Unit,
    val setPredictMinutes: (Int) -> Unit, val setSnoozeOn: (Boolean) -> Unit, val setNightOn: (Boolean) -> Unit,
    val setNightStart: (Int) -> Unit, val setNightEnd: (Int) -> Unit, val setNightLow: (Double) -> Unit, val setNightHigh: (Double) -> Unit, val setAlarmSeconds: (Int) -> Unit, val chooseSound: () -> Unit,
    val setTheme: (Int) -> Unit, val setLanguage: (Int) -> Unit,
    val exportCsv: () -> Unit, val backup: () -> Unit, val restore: () -> Unit,
    val setModule: (String, Boolean) -> Unit = { _, _ -> }, val editHeight: () -> Unit = {},
)

@Composable
internal fun TopBar(title: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = I18n.t.back) }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun Section(title: String) {
    Text(
        title.uppercase(I18n.t.locale), color = Palette.Accent, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp)
    )
}

@Composable
internal fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Palette.Background, checkedTrackColor = Palette.Accent)
        )
    }
}

@Composable
private fun Stepper(text: String, value: String, enabled: Boolean = true, minus: () -> Unit, plus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = if (enabled) Palette.Text else Palette.Dim, style = MaterialTheme.typography.bodyLarge)
        StepButton("−", enabled, minus)
        Text(value, Modifier.width(72.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Palette.Text else Palette.Dim)
        StepButton("+", enabled, plus)
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Palette.SurfaceHigh)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 20.sp, color = if (enabled) Palette.Text else Palette.Dim) }
}

private fun r1(v: Double) = (v * 10).roundToInt() / 10.0

@Composable
private fun Choice(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.chunked(3).forEachIndexed { row, chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEachIndexed { j, label ->
                    val i = row * 3 + j
                    val sel = selected == i
                    Text(
                        label,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) Palette.Accent else Palette.SurfaceHigh)
                            .clickable { onPick(i) }
                            .padding(vertical = 10.dp),
                        color = if (sel) Palette.Background else Palette.Text,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun SettingsScreen(s: SettingsState, a: SettingsActions) {
    val tx = I18n.t
    Column(
        Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TopBar(tx.settings, a.back)
        val x = I18n.x

        Section(x.secUse)
        Card { Choice(x.modeNames, (s.mode - 1).coerceIn(0, 2)) { a.setMode(it + 1) } }

        Section(if (s.alarmName != null) "${tx.secAlarms} – ${s.alarmName}" else tx.secAlarms)
        if (s.alarmViews.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Text(x.alarmsFor, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                s.alarmViews.forEach { (ch, label) -> Pill(label, ch == s.alarmFor, Modifier.padding(end = 6.dp)) { a.setAlarmFor(ch) } }
            }
        }
        Card {
            Column {
                SwitchRow(tx.lowValue, s.lowOn, a.setLowOn)
                Stepper(tx.lowLimit, fmt1(s.low), s.lowOn,
                    { a.setLow(r1((s.low - 0.1).coerceAtLeast(2.5))) }, { a.setLow(r1((s.low + 0.1).coerceAtMost(s.high - 1.0))) })
                Spacer(Modifier.height(8.dp))
                SwitchRow(tx.highValue, s.highOn, a.setHighOn)
                Stepper(tx.highLimit, fmt1(s.high), s.highOn,
                    { a.setHigh(r1((s.high - 0.1).coerceAtLeast(s.low + 1.0))) }, { a.setHigh(r1((s.high + 0.1).coerceAtMost(25.0))) })
                Spacer(Modifier.height(8.dp))
                SwitchRow(tx.signalLoss, s.lossOn, a.setLossOn)
                Stepper(tx.afterMinutes, "${s.lossMinutes}", s.lossOn,
                    { a.setLossMinutes((s.lossMinutes - 5).coerceAtLeast(10)) }, { a.setLossMinutes((s.lossMinutes + 5).coerceAtMost(120)) })
                Spacer(Modifier.height(8.dp))
                Stepper(tx.repeatMinutes, "${s.repeatMinutes}", true,
                    { a.setRepeatMinutes((s.repeatMinutes - 5).coerceAtLeast(5)) }, { a.setRepeatMinutes((s.repeatMinutes + 5).coerceAtMost(120)) })
            }
        }
        Card {
            Column {
                Text(tx.secExtra, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                SwitchRow(tx.urgentValue, s.urgentOn, a.setUrgentOn)
                Stepper(tx.urgentLimit, fmt1(s.urgentLow), s.urgentOn,
                    { a.setUrgentLow(r1((s.urgentLow - 0.1).coerceAtLeast(2.2))) }, { a.setUrgentLow(r1((s.urgentLow + 0.1).coerceAtMost(s.low))) })
                Text(tx.urgentNote, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                // The predictive alarm needs the sensor's rate of change: only for the own sensor.
                if (s.alarmFor == null) {
                SwitchRow(tx.predictLabel, s.predictOn, a.setPredictOn)
                Stepper(tx.predictAhead, "${s.predictMinutes}", s.predictOn,
                    { a.setPredictMinutes((s.predictMinutes - 5).coerceAtLeast(10)) }, { a.setPredictMinutes((s.predictMinutes + 5).coerceAtMost(45)) })
                Spacer(Modifier.height(10.dp))
                }
                SwitchRow(tx.snoozeLabel, s.snoozeOn, a.setSnoozeOn)
                Spacer(Modifier.height(10.dp))
                SwitchRow(tx.nightLabel, s.nightOn, a.setNightOn)
                val hm = { m: Int -> String.format("%02d:%02d", m / 60, m % 60) }
                Stepper(tx.nightFrom, hm(s.nightStart), s.nightOn,
                    { a.setNightStart((s.nightStart - 30 + 1440) % 1440) }, { a.setNightStart((s.nightStart + 30) % 1440) })
                Stepper(tx.nightTo, hm(s.nightEnd), s.nightOn,
                    { a.setNightEnd((s.nightEnd - 30 + 1440) % 1440) }, { a.setNightEnd((s.nightEnd + 30) % 1440) })
                Stepper(tx.nightLowLabel, fmt1(s.nightLow), s.nightOn,
                    { a.setNightLow(r1((s.nightLow - 0.1).coerceAtLeast(2.5))) }, { a.setNightLow(r1((s.nightLow + 0.1).coerceAtMost(s.nightHigh - 1.0))) })
                Stepper(tx.nightHighLabel, fmt1(s.nightHigh), s.nightOn,
                    { a.setNightHigh(r1((s.nightHigh - 0.1).coerceAtLeast(s.nightLow + 1.0))) }, { a.setNightHigh(r1((s.nightHigh + 0.1).coerceAtMost(25.0))) })
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tx.soundTitle, style = MaterialTheme.typography.titleMedium)
                Text(tx.soundText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                SwitchRow(I18n.x.vibrateOnly, s.vibrateOnly, a.setVibrateOnly)
                if (s.vibrateOnly) Text(I18n.x.vibrateOnlyText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                SwitchRow(tx.loudAlarm, s.loudAlarm, a.setLoudAlarm)
                SwitchRow(tx.overrideSilent, s.overrideSilent, a.setOverrideSilent)
                SwitchRow(tx.headphone, s.headphone, a.setHeadphone)
                Stepper(tx.alarmSeconds, "${s.alarmSeconds}", true,
                    { a.setAlarmSeconds((s.alarmSeconds - 15).coerceAtLeast(15)) }, { a.setAlarmSeconds((s.alarmSeconds + 15).coerceAtMost(300)) })
                OutlinedButton(onClick = a.chooseSound, modifier = Modifier.fillMaxWidth()) { Text(tx.chooseSound, color = Palette.Text) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = a.soundSettings, modifier = Modifier.weight(1f)) { Text(tx.soundButton, color = Palette.Text) }
                    OutlinedButton(onClick = a.testAlarm, modifier = Modifier.weight(1f)) { Text(tx.testButton, color = Palette.Text) }
                }
            }
        }
        Text(tx.libreNote, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp))

        Section(if (s.alarmName != null) "${tx.secChart} – ${s.alarmName}" else tx.secChart)
        Card {
            Column {
                Stepper(tx.targetLow, fmt1(s.targetLow), true,
                    { a.setTargetLow(r1((s.targetLow - 0.1).coerceAtLeast(2.5))) }, { a.setTargetLow(r1((s.targetLow + 0.1).coerceAtMost(s.targetHigh - 1.0))) })
                Stepper(tx.targetHigh, fmt1(s.targetHigh), true,
                    { a.setTargetHigh(r1((s.targetHigh - 0.1).coerceAtLeast(s.targetLow + 1.0))) }, { a.setTargetHigh(r1((s.targetHigh + 0.1).coerceAtMost(20.0))) })
            }
        }

        if (s.usesSensor) {
        Section(tx.secSensor)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.sensor?.let { tx.sensorIs(it) } ?: tx.noSensor, style = MaterialTheme.typography.bodyMedium)
                Text(tx.stateIs(tx.conn(s.connection)), color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = a.startLive, enabled = s.streamingEnabled, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)) {
                        Text(tx.liveButton)
                    }
                    OutlinedButton(onClick = a.stopLive, modifier = Modifier.weight(1f)) { Text(tx.stopButton, color = Palette.Text) }
                }
                if (!s.batteryOk) {
                    OutlinedButton(onClick = a.battery, modifier = Modifier.fillMaxWidth()) { Text(tx.battery, color = Palette.High) }
                }
                SwitchRow(tx.takeOver, s.autoTakeOver, a.setAutoTakeOver)
                Text(tx.takeOverText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Section(tx.secWatch)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val opts = listOf(0, 1, 5, 15, 30, 60)
                Choice(opts.map { tx.watchLabel(it) }, opts.indexOf(s.watchMinutes).coerceAtLeast(0)) { a.setWatchMinutes(opts[it]) }
                Text(tx.watchText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }

        }

        Section(tx.secLook)
        Card { Choice(tx.themeNames, s.theme, a.setTheme) }
        Card {
            Column {
                SwitchRow(tx.liveNotif, s.liveNotif, a.setLiveNotif)
                Text(tx.liveNotifText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }


        Section(I18n.h.secModules)
        Card {
            Column {
                SwitchRow(I18n.h.pageSteps, s.stepsOn) { a.setModule("steps", it) }
                SwitchRow(I18n.h.pageWeight, s.weightOn) { a.setModule("weight", it) }
                SwitchRow(I18n.h.pageBp, s.bpOn) { a.setModule("bp", it) }
                Row(Modifier.fillMaxWidth().clickable { a.editHeight() }.padding(vertical = 10.dp)) {
                    Text(I18n.h.height, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(if (s.heightCm > 0) "${s.heightCm}" else "–", color = Palette.Accent, style = MaterialTheme.typography.bodyLarge)
                }
                Text(I18n.h.modulesText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Section(tx.secLanguage)
        Card { Choice(listOf(tx.langAuto) + Lang.entries.map { it.label }, s.language, a.setLanguage) }

        Section(tx.secData)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tx.dataText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = a.exportCsv, modifier = Modifier.fillMaxWidth()) { Text(tx.export, color = Palette.Text) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = a.backup, modifier = Modifier.weight(1f)) { Text(tx.backup, color = Palette.Text) }
                    OutlinedButton(onClick = a.restore, modifier = Modifier.weight(1f)) { Text(tx.restore, color = Palette.Text) }
                }
            }
        }

        Section(tx.secDiag)
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = a.openLog, modifier = Modifier.weight(1f)) { Text(tx.open, color = Palette.Text) }
                OutlinedButton(onClick = a.shareLog, modifier = Modifier.weight(1f)) { Text(tx.send, color = Palette.Text) }
            }
        }

        Text(tx.footer(s.version), color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(4.dp, 12.dp))
    }
}

// ------------------------------------------------------------------ diagnostic log

@Composable
fun LogScreen(lines: List<String>, back: () -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    Column(Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding().padding(horizontal = 12.dp)) {
        TopBar(I18n.t.diagTitle, back)
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            items(lines) { l ->
                Text(l, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Palette.Dim, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ statistics

private val bandColors get() = listOf(
    androidx.compose.ui.graphics.Color(0xFFB3261E), Palette.Low, Palette.Accent, Palette.High,
    androidx.compose.ui.graphics.Color(0xFFE07A2E),
)

/** Whether a band's share meets the consensus goal (index as in [hu.gluko.teszt.Stats.bands]). */
private fun goalMet(i: Int, share: Double): Boolean = when (i) {
    0 -> share < 0.01; 1 -> share < 0.04; 2 -> share > 0.70; 3 -> share < 0.25; else -> share < 0.05
}

/**
 * Time in ranges (five bands), mean, GMI, CV and data coverage for 7 / 14 / 30 / 90 days.
 * [stats] is null while it is being computed.
 */
@Composable
fun StatsScreen(stats: Map<Int, hu.gluko.teszt.Stats?>?, whose: String?, appLang: Lang, onPdf: (Int, Lang) -> Unit, back: () -> Unit) {
    val tx = I18n.t
    var days by rememberSaveable { mutableStateOf(14) }
    // The report can be in another language than the app (e.g. for a doctor abroad).
    var pdfLang by rememberSaveable { mutableStateOf(appLang) }
    Column(
        Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopBar(if (whose != null) "${tx.stats} – $whose" else tx.stats, back)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 14, 30, 90).forEach { d -> Pill(tx.nDays(d), d == days, Modifier.weight(1f)) { days = d } }
        }
        if (stats == null) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { Text("…", color = Palette.Dim) }
            return@Column
        }
        val s = stats[days]
        if (s == null) {
            Card { Text(tx.notEnough, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium) }
            return@Column
        }

        // time in ranges
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tx.inRange, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp))) {
                    for (i in 4 downTo 0) {
                        val w = s.bands[i].toFloat()
                        if (w > 0.001f) Box(Modifier.weight(w).fillMaxHeight().background(bandColors[i]))
                    }
                }
                val l = hu.gluko.teszt.Stats.limits
                val ranges = listOf(
                    "< ${fmt1(l[0])}", "${fmt1(l[0])}–${fmt1(l[1] - 0.1)}", "${fmt1(l[1])}–${fmt1(10.0)}",
                    "${fmt1(10.1)}–${fmt1(13.9)}", "> ${fmt1(13.9)}",
                )
                for (i in 4 downTo 0) {
                    val share = s.bands[i]
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(bandColors[i]))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tx.bandNames[i], style = MaterialTheme.typography.bodyMedium)
                            Text("${ranges[i]} mmol/L · ${tx.bandGoals[i]}", fontSize = 11.sp, color = Palette.Dim)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${(share * 100).roundToInt()}%", fontSize = 20.sp,
                                color = if (goalMet(i, share)) Palette.Text else Palette.High
                            )
                            Text(tx.perDay((share * 24 * 60).roundToInt().toLong()), fontSize = 11.sp, color = Palette.Dim)
                        }
                    }
                }
            }
        }

        // other metrics
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(tx.average, fmt1(s.meanMmol), "mmol/L · ${tx.sd} ${fmt1(s.sdMmol)}")
            Stat(tx.gmi, String.format(tx.locale, "%.1f%%", s.gmiPercent), "${s.gmiMmolMol.roundToInt()} mmol/mol")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(tx.cv, "${s.cv.roundToInt()}%", tx.cvGoal)
            Stat(tx.coverage, "${(s.coverage * 100).roundToInt()}%", tx.fromDays(((s.totalMinutes + 12 * 60) / (24 * 60)).coerceAtLeast(1)))
        }
        Button(
            onClick = { onPdf(days, pdfLang) }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)
        ) { Text(tx.pdfButton(days)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(I18n.x.pdfLanguage, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 4.dp))
            Lang.entries.forEach { l -> Pill(l.code.uppercase(), l == pdfLang, Modifier.weight(1f)) { pdfLang = l } }
        }
        Text(tx.statsNote, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(4.dp, 4.dp, 4.dp, 16.dp))
    }
}
