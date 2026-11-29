package hu.gluko.teszt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gluko.teszt.Entry
import hu.gluko.teszt.EntryType
import hu.gluko.teszt.I18n
import hu.gluko.teszt.Kinds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val timeFmt = SimpleDateFormat("HH:mm", Locale.US)

/** Bottom bar: Egyéb, Sport, CH, VC, Inzulin – left to right. */
@Composable
fun EntryBar(onPick: (EntryType) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Palette.Surface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        EntryType.bar.forEach { t ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPick(t) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(EntryIcons.color(t).copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(EntryIcons.of(t), contentDescription = t.title, tint = EntryIcons.color(t), modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(t.title, fontSize = 12.sp, color = Palette.Dim)
            }
        }
    }
}

private fun parseNumber(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.Accent else Palette.SurfaceHigh)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (selected) Palette.Background else Palette.Text,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun field(value: String, onChange: (String) -> Unit, label: String, number: Boolean, modifier: Modifier = Modifier, multiLine: Boolean = false) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = !multiLine, minLines = if (multiLine) 3 else 1,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Faint,
            focusedLabelColor = Palette.Accent, unfocusedLabelColor = Palette.Dim, cursorColor = Palette.Accent,
            focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text,
        ),
        modifier = modifier.fillMaxWidth()
    )
}

/** Sheet for a new entry of [type]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(type: EntryType, onSave: (Entry) -> Unit, onDismiss: () -> Unit) {
    val tx = I18n.t
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var kind by remember {
        mutableStateOf(
            when (type) {
                EntryType.INSULIN -> Kinds.insulin.first()
                EntryType.SPORT -> Kinds.sport.first()
                else -> ""
            }
        )
    }
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }
    val color = EntryIcons.color(type)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Surface) {
        Column(
            Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(EntryIcons.of(type), null, tint = color, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    when (type) {
                        EntryType.NOTE -> tx.titleNote
                        EntryType.CARBS -> tx.titleCarbs
                        EntryType.GLUCOSE -> tx.titleGlucose
                        else -> type.title
                    },
                    style = MaterialTheme.typography.titleLarge
                )
            }

            when (type) {
                EntryType.INSULIN -> {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Kinds.insulin.forEach { k -> Chip(Kinds.label(type, k), k == kind) { kind = k } }
                    }
                    field(amount, { amount = it }, tx.fieldUnits, true)
                }
                EntryType.CARBS -> field(amount, { amount = it }, tx.fieldGrams, true)
                EntryType.GLUCOSE -> field(amount, { amount = it }, tx.fieldGlucose, true)
                EntryType.SPORT -> {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Kinds.sport.forEach { k -> Chip(Kinds.label(type, k), k == kind) { kind = k } }
                    }
                    field(amount, { amount = it }, tx.fieldMinutes, true)
                }
                else -> {}
            }
            field(note, { note = it }, if (type == EntryType.NOTE) tx.fieldNote else tx.fieldNoteOptional, false, multiLine = type == EntryType.NOTE)

            // time: now, or quickly back in time
            Column {
                Text(tx.time + ": " + timeFmt.format(Date(time)), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val now = System.currentTimeMillis()
                    Chip(tx.chipNow, now - time < 60_000) { time = System.currentTimeMillis() }
                    Chip("−5′", false) { time -= 5 * 60_000 }
                    Chip("−15′", false) { time -= 15 * 60_000 }
                    Chip("−1${tx.hourShort}", false) { time -= 60 * 60_000 }
                    Chip("+5′", false) { time = minOf(System.currentTimeMillis(), time + 5 * 60_000) }
                }
            }

            error?.let { Text(it, color = Palette.Low, style = MaterialTheme.typography.bodyMedium) }

            Button(
                onClick = {
                    val v = parseNumber(amount)
                    val problem = when (type) {
                        EntryType.INSULIN -> if (v == null || v <= 0 || v > 100) tx.errUnits else null
                        EntryType.CARBS -> if (v == null || v <= 0 || v > 500) tx.errGrams else null
                        EntryType.GLUCOSE -> if (v == null || v < 1 || v > 35) tx.errGlucose else null
                        EntryType.SPORT -> if (amount.isNotBlank() && (v == null || v <= 0)) tx.errMinutes else null
                        EntryType.NOTE -> if (note.isBlank()) tx.errNote else null
                        EntryType.ALARM -> null
                    }
                    if (problem != null) {
                        error = problem
                    } else {
                        onSave(Entry(System.currentTimeMillis(), time, type, if (type == EntryType.NOTE) null else v, kind, note.trim()))
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)
            ) { Text(tx.save, fontSize = 16.sp) }
        }
    }
}

/** One entry row: coloured icon, text, time, optional extra line and delete button. */
@Composable
fun EntryRow(e: Entry, timeText: String, extra: String?, onDelete: ((Entry) -> Unit)?) {
    val color = if (e.type == EntryType.ALARM) alarmColor(e) else EntryIcons.color(e.type)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(EntryIcons.of(e.type), null, tint = color, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.summary(), style = MaterialTheme.typography.bodyMedium, color = if (e.type == EntryType.ALARM) color else Palette.Text)
            Text(listOfNotNull(timeText, extra).joinToString("  ·  "), fontSize = 12.sp, color = Palette.Dim)
        }
        if (onDelete != null) {
            IconButton(onClick = { onDelete(e) }) {
                Icon(Icons.Filled.Delete, contentDescription = I18n.t.delete, tint = Palette.Faint)
            }
        }
    }
}

fun alarmColor(e: Entry) = when (e.kind) {
    "low", "predict" -> Palette.Low
    "urgent" -> androidx.compose.ui.graphics.Color(0xFFB3261E)
    "high" -> Palette.High
    else -> Palette.Dim
}

/** Entries in the chart window, newest first, with delete. */
@Composable
fun EntryList(entries: List<Entry>, onDelete: ((Entry) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.sortedByDescending { it.time }.forEach { e ->
            EntryRow(e, timeFmt.format(Date(e.time)), null, onDelete)
        }
    }
}
