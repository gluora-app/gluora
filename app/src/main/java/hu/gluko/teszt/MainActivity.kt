package hu.gluko.teszt

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.media.RingtoneManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.key
import hu.gluko.teszt.ui.DarkColors
import hu.gluko.teszt.ui.LightColors
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import hu.gluko.teszt.ui.DiaryScreen
import hu.gluko.teszt.ui.StatsScreen
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import hu.gluko.teszt.ui.EntrySheet
import hu.gluko.teszt.ui.GlukoTheme
import hu.gluko.teszt.ui.Palette
import hu.gluko.teszt.ui.LogScreen
import hu.gluko.teszt.ui.MainScreen
import hu.gluko.teszt.ui.HomePager
import hu.gluko.teszt.ui.StepsPage
import hu.gluko.teszt.ui.StepsState
import hu.gluko.teszt.ui.WeightPage
import hu.gluko.teszt.ui.BpPage
import hu.gluko.teszt.ui.MeasureState
import hu.gluko.teszt.ui.MeasureDialog
import hu.gluko.teszt.ui.HeightDialog
import hu.gluko.teszt.ui.MainState
import hu.gluko.teszt.ui.SettingsActions
import hu.gluko.teszt.ui.SettingsScreen
import hu.gluko.teszt.ui.SettingsState
import kotlinx.coroutines.delay
import android.content.ClipboardManager
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import hu.gluko.teszt.ui.FollowRow
import hu.gluko.teszt.ui.ModeChooser
import hu.gluko.teszt.ui.ShareActions
import hu.gluko.teszt.ui.ShareScreen
import hu.gluko.teszt.ui.ShareState

/** Where the "support development" button leads (PayPal, Revolut, Ko-fi…); empty = "coming soon". */
const val SUPPORT_URL = ""
const val PRIVACY_URL = "https://gluora-app.github.io/adatvedelem/"

class MainActivity : ComponentActivity() {
    companion object {
        /** Opened from a widget: show this channel ("" = own sensor). */
        const val EXTRA_VIEW = "nezet"
    }

    private lateinit var store: SensorStore
    private lateinit var history: History
    private lateinit var settings: Settings
    private lateinit var entries: Entries
    private lateinit var measures: Measures
    private var nfc: NfcAdapter? = null

    /** Bumped whenever something changes; the screen re-reads everything. */
    private val tick = mutableIntStateOf(0)
    private val message = mutableStateOf<String?>(null)
    private val themeMode = mutableIntStateOf(0)
    private val language = mutableIntStateOf(0)

    private val refresh: () -> Unit = { tick.intValue++ }

    /** Whose values the main screen shows: null = this phone's own sensor, otherwise a followed channel. */
    private val viewing = mutableStateOf<String?>(null)
    private val shareBusy = mutableStateOf(false)
    private val qr = mutableStateOf<Pair<Follower, Bitmap>?>(null)
    private val goScreen = mutableStateOf<String?>(null)
    private val askHeight = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppLog.init(this)
        store = SensorStore.get(this)
        history = History.get(this)
        settings = Settings.get(this)
        entries = Entries.get(this)
        measures = Measures.get(this)
        themeMode.intValue = settings.theme
        language.intValue = settings.language
        BleService.createChannels(this)
        nfc = NfcAdapter.getDefaultAdapter(this)
        askPermissions()
        if (settings.usesSensor && store.liveWanted && store.streamingEnabled) BleService.start(this)
        Sharing.init(this)
        Sharing.push(this)
        FollowService.start(this)
        Steps.start(this)
        viewing.value = getPreferences(MODE_PRIVATE).getString("viewing", null)
        handleLink(intent)

        setContent {
            var screen by rememberSaveable { mutableStateOf("main") }
            var adding by remember { mutableStateOf<EntryType?>(null) }
            var deleting by remember { mutableStateOf<Entry?>(null) }
            var restoreAsk by remember { mutableStateOf(false) }
            var measuring by remember { mutableStateOf<Pair<String, Measure?>?>(null) }
            val stepsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) { Steps.start(this); refresh() }
            }
            goScreen.value?.let { screen = it; goScreen.value = null }
            val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { res ->
                res.contents?.let { followCode(it) }
            }

            val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
                if (uri != null) toast(Backup.exportCsv(this, uri))
            }
            val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                if (uri != null) toast(Backup.backup(this, uri))
            }
            var pdfDays by remember { mutableIntStateOf(14) }
            var pdfLang by remember { mutableStateOf(I18n.lang) }
            var pdfPerson by remember { mutableStateOf<Followed?>(null) }
            val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
                if (uri != null) {
                    val days = pdfDays
                    val lang = pdfLang
                    val person = pdfPerson
                    toast("…")
                    Thread {
                        val m = Report.write(this, uri, days, lang, person)
                        runOnUiThread { toast(m) }
                    }.start()
                }
            }
            val soundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                @Suppress("DEPRECATION")
                val picked = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                if (res.resultCode == RESULT_OK && picked != null) { settings.alarmUri = picked.toString(); refresh() }
            }
            val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    val err = Backup.restore(this, uri)
                    if (err != null) toast(err) else restartApp()
                }
            }

            val mode = themeMode.intValue
            val systemDark = isSystemInDarkTheme()
            val dark = when (mode) { 1 -> false; 2 -> true; else -> systemDark }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            val lang = language.intValue
            key(dark, lang) {
                GlukoTheme(if (dark) DarkColors else LightColors) {
                    // Reading the counter makes this whole screen redraw when it changes.
                    tick.intValue
                    LaunchedEffect(Unit) {
                        while (true) { delay(30_000); tick.intValue++ }
                    }
                    DisposableEffect(Unit) {
                        store.listen(refresh); history.listen(refresh); AppLog.listen(refresh); entries.listen(refresh); Follow.listen(refresh)
                        measures.listen(refresh); Steps.listen(refresh)
                        onDispose { store.unlisten(refresh); history.unlisten(refresh); AppLog.unlisten(refresh); entries.unlisten(refresh); Follow.unlisten(refresh); measures.unlisten(refresh); Steps.unlisten(refresh) }
                    }
                    BackHandler(enabled = screen != "main") { screen = if (screen == "log") "settings" else "main" }
                    when (screen) {
                        "settings" -> SettingsScreen(settingsState(), settingsActions(
                            back = { screen = "main" }, openLog = { screen = "log" },
                            exportCsv = { exportLauncher.launch(Backup.csvName()) },
                            backup = { backupLauncher.launch(Backup.backupName()) },
                            restore = { restoreAsk = true },
                            chooseSound = {
                                val current = settings.alarmUri?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                soundLauncher.launch(
                                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
                                )
                            },
                        ))
                        "share" -> ShareScreen(shareState(), shareActions(
                            back = { screen = "main" },
                            scan = {
                                scanLauncher.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt(I18n.x.scanPrompt).setBeepEnabled(false).setOrientationLocked(false))
                            },
                        ))
                        "log" -> LogScreen(AppLog.text().split('\n').filter { it.isNotBlank() }) { screen = "settings" }
                        "stats" -> {
                            // Statistics of whoever the main screen shows: own sensor or a followed person.
                            val person = shownPerson()
                            val stats by produceState<Map<Int, Stats?>?>(null, person?.channel) {
                                value = withContext(Dispatchers.Default) {
                                    val all = person?.let { Follow.data(this@MainActivity, it).allStored() } ?: history.all()
                                    listOf(7, 14, 30, 90).associateWith { Stats.compute(all, it) }
                                }
                            }
                            StatsScreen(stats, person?.name, I18n.lang,
                                onPdf = { d, l -> pdfDays = d; pdfLang = l; pdfPerson = person; pdfLauncher.launch(Report.fileName(d)) }) { screen = "main" }
                        }
                        "diary" -> {
                            val person = shownPerson()
                            if (person != null) {
                                val d = Follow.data(this, person)
                                // Someone else's diary: read only.
                                DiaryScreen(d.entries, { d.valueAt(it) }, null, person.name) { screen = "main" }
                            } else DiaryScreen(entries.all(), { history.valueAt(it) }, { deleting = it }) { screen = "main" }
                        }
                        else -> HomePager(homePages(), "glucose") { page ->
                            when (page) {
                                "steps" -> StepsPage(
                                    StepsState(Steps.today(this), settings.stepGoal, Steps.lastDays(this, 30),
                                        Steps.hasSensor(this), Steps.hasPermission(this),
                                        if (settings.heightCm > 0) settings.heightCm * 0.00415 else 0.75),
                                    onAllow = { stepsPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION) },
                                    onGoal = { settings.stepGoal = it; refresh(); GlukoWidget.update(this) },
                                    onSettings = { screen = "settings" },
                                )
                                "weight" -> WeightPage(
                                    MeasureState(measures.all(Measure.WEIGHT), settings.measureDays, settings.heightCm, System.currentTimeMillis()),
                                    onAdd = { measuring = Measure.WEIGHT to null },
                                    onEdit = { measuring = Measure.WEIGHT to it },
                                    onRange = { settings.measureDays = it; refresh() },
                                    onHeight = { askHeight.value = true },
                                    onSettings = { screen = "settings" },
                                )
                                "bp" -> BpPage(
                                    MeasureState(measures.all(Measure.BP), settings.measureDays, settings.heightCm, System.currentTimeMillis()),
                                    onAdd = { measuring = Measure.BP to null },
                                    onEdit = { measuring = Measure.BP to it },
                                    onRange = { settings.measureDays = it; refresh() },
                                    onSettings = { screen = "settings" },
                                )
                                else -> MainScreen(
                                    mainState(),
                                    onHours = { settings.chartHours = it; refresh() },
                                    onSettings = { screen = "settings" },
                                    onDiary = { screen = "diary" },
                                    onStats = { screen = "stats" },
                                    onShare = { screen = "share" },
                                    onView = { ch -> viewing.value = ch; getPreferences(MODE_PRIVATE).edit().putString("viewing", ch).apply(); refresh() },
                                    onPick = { adding = it },
                                    onDelete = { deleting = it },
                                )
                            }
                        }
                    }
                    measuring?.let { (kind, m) ->
                        MeasureDialog(kind, m,
                            onSave = { measures.put(it); measuring = null; if (kind == Measure.WEIGHT && settings.heightCm == 0 && measures.all(Measure.WEIGHT).size == 1) askHeight.value = true },
                            onDelete = { measures.remove(it); measuring = null },
                            onDismiss = { measuring = null })
                    }
                    if (askHeight.value) {
                        HeightDialog(settings.heightCm, onSave = { settings.heightCm = it; askHeight.value = false; refresh() }, onDismiss = { askHeight.value = false })
                    }
                    adding?.let { type ->
                        EntrySheet(
                            type,
                            onSave = { e -> entries.add(e); adding = null },
                            onDismiss = { adding = null }
                        )
                    }
                    deleting?.let { e ->
                        AlertDialog(
                            onDismissRequest = { deleting = null },
                            title = { Text(I18n.t.deleteQ) },
                            text = { Text(e.summary()) },
                            confirmButton = { TextButton(onClick = { entries.remove(e.id); deleting = null }) { Text(I18n.t.delete, color = Palette.Low) } },
                            dismissButton = { TextButton(onClick = { deleting = null }) { Text(I18n.t.cancel, color = Palette.Text) } },
                            containerColor = Palette.SurfaceHigh,
                        )
                    }
                    if (settings.mode == 0) ModeChooser { setMode(it) }
                    if (restoreAsk) {
                        AlertDialog(
                            onDismissRequest = { restoreAsk = false },
                            title = { Text(I18n.t.restoreQ) },
                            text = { Text(I18n.t.restoreText) },
                            confirmButton = {
                                TextButton(onClick = { restoreAsk = false; restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }) {
                                    Text(I18n.t.chooseFile, color = Palette.Accent)
                                }
                            },
                            dismissButton = { TextButton(onClick = { restoreAsk = false }) { Text(I18n.t.cancel, color = Palette.Text) } },
                            containerColor = Palette.SurfaceHigh,
                        )
                    }
                }
            }
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    /** Start fresh after a restore, so every part re-reads the restored files. */
    private fun restartApp() {
        toast(I18n.t.restored)
        val i = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (i != null) startActivity(i)
        Runtime.getRuntime().exit(0)
    }

    /** Pages of the main screen, swiped sideways. Steps, weight and blood pressure are this phone owner's own,
     *  so they are hidden while a followed person's glucose is shown on a phone that has its own sensor. */
    private fun homePages(): List<String> {
        val own = shownPerson() == null || !settings.usesSensor
        val pages = ArrayList<String>()
        if (own && settings.stepsOn) pages += "steps"
        pages += "glucose"
        if (own && settings.weightOn) pages += "weight"
        if (own && settings.bpOn) pages += "bp"
        return pages
    }

    /** The followed person shown on the main screen, if any. */
    private fun shownPerson(): Followed? {
        val people = Follow.people(this)
        if (people.isEmpty()) return null
        viewing.value?.let { ch -> people.firstOrNull { it.channel == ch }?.let { return it } }
        // A phone only following (or without a sensor yet) shows the first followed person.
        return if (!settings.usesSensor || (viewing.value == null && store.serial == null)) people.first() else null
    }

    private fun views(): List<Pair<String?, String>> {
        val people = Follow.people(this)
        if (people.isEmpty()) return emptyList()
        val own = if (settings.usesSensor) listOf<Pair<String?, String>>(null to I18n.x.me) else emptyList()
        return own + people.map { it.channel to it.name }
    }

    private fun mainState(): MainState {
        val now = System.currentTimeMillis()
        val hours = settings.chartHours
        shownPerson()?.let { p ->
            val d = Follow.data(this, p)
            val a = Settings.forPerson(this, p.channel)
            val latest = d.latest()
            val x = I18n.x
            val status = when {
                d.revoked -> x.revokedShort
                d.online -> x.followLive
                else -> x.followWaiting
            }
            return MainState(
                latest = latest, now = now, delta15 = d.delta(15), connection = Conn.LIVE,
                live = d.online && latest != null && now - latest.time < 10 * 60_000L,
                points = d.since(now - hours * 3600_000L - 15 * 60_000L), day = d.since(now - 24 * 3600_000L),
                hours = hours, low = a.low, high = a.high,
                targetLow = a.targetLow, targetHigh = a.targetHigh,
                minutesLeft = d.minutesLeft?.let { it - (now - d.seen) / 60_000L },
                message = if (d.revoked) x.revokedHint else null, hasSensor = true,
                noDataText = x.noFollowData,
                entries = d.entries.filter { it.time >= now - hours * 3600_000L },
                title = p.name, readOnly = true, statusText = status, views = views(), viewing = p.channel,
            )
        }
        if (!settings.usesSensor) {
            // Only following, but nobody yet: explain how to start.
            return MainState(null, now, null, Conn.NONE, false, emptyList(), emptyList(), hours, settings.low, settings.high,
                settings.targetLow, settings.targetHigh, null, I18n.x.followHint, true, emptyList(),
                readOnly = true, statusText = I18n.x.followWaiting)
        }
        val latest = history.latest()
        val live = store.connection == Conn.LIVE && latest != null && now - latest.time < 5 * 60_000L
        return MainState(
            latest = latest,
            now = now,
            delta15 = history.delta(15),
            connection = store.connection,
            live = live,
            points = history.since(now - hours * 3600_000L - 15 * 60_000L),
            day = history.since(now - 24 * 3600_000L),
            hours = hours,
            low = settings.low,
            high = settings.high,
            targetLow = settings.targetLow,
            targetHigh = settings.targetHigh,
            minutesLeft = store.minutesLeft,
            message = message.value,
            hasSensor = store.serial != null,
            entries = entries.since(now - hours * 3600_000L),
            views = views(),
            viewing = null,
            sensorNotice = store.minutesLeft?.let { left ->
                when {
                    store.serial == null -> null
                    left <= 0 -> I18n.x.sensorEndedNow
                    left <= 24 * 60 -> I18n.x.sensorEndsIn(left / 60, left % 60)
                    else -> null
                }
            },
            sensorEnded = (store.minutesLeft ?: 1L) <= 0L && store.serial != null,
        )
    }

    // ---------------- sharing ----------------

    private fun shareState(): ShareState {
        val now = System.currentTimeMillis()
        val x = I18n.x
        return ShareState(
            name = settings.shareName,
            followers = Sharing.followers(this),
            following = Follow.people(this).map { p ->
                val d = Follow.data(this, p)
                val last = d.latest()
                val status = when {
                    d.revoked -> x.revokedShort
                    last == null -> if (d.online) x.followLive else x.followWaiting
                    else -> {
                        val m = ((now - last.time) / 60_000L).toInt()
                        "${I18n.num1(last.mmol)} ${arrowOf(last.trend)}  ·  ${if (m < 1) I18n.t.now else I18n.t.minAgo(m)}"
                    }
                }
                FollowRow(p, status)
            },
            followAlarms = settings.followAlarms,
            busy = shareBusy.value,
            qr = qr.value,
            showOwn = settings.usesSensor,
            showFollow = settings.usesFollow || Follow.people(this).isNotEmpty(),
        )
    }

    private fun shareActions(back: () -> Unit, scan: () -> Unit) = ShareActions(
        back = back,
        setName = { settings.shareName = it.trim() },
        addFollower = { name ->
            if (settings.shareName.isBlank()) toast(I18n.x.yourName) else {
            shareBusy.value = true
            Thread {
                val (f, err) = Sharing.addFollower(this, name)
                runOnUiThread {
                    shareBusy.value = false
                    if (f != null) qr.value = f to qrBitmap(Sharing.link(this, f)) else toast(err ?: "?")
                    refresh()
                }
            }.start()
            }
        },
        showQr = { f -> qr.value = f to qrBitmap(Sharing.link(this, f)) },
        closeQr = { qr.value = null },
        sendLink = { f ->
            val text = I18n.x.shareMessage(settings.shareName.ifBlank { "Gluora" }, Sharing.link(this, f))
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), I18n.t.send))
        },
        removeFollower = { f -> Sharing.removeFollower(this, f.channel); refresh() },
        scan = scan,
        paste = {
            val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
            val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this).toString() else ""
            followCode(text)
        },
        removeFollow = { p -> Follow.remove(this, p.channel); if (viewing.value == p.channel) viewing.value = null; refresh() },
        setFollowAlarms = { settings.followAlarms = it; refresh() },
        support = { support() },
        alarmsOf = { p -> alarmFor.value = p.channel; goScreen.value = "settings"; refresh() },
    )

    private fun qrBitmap(link: String): Bitmap = BarcodeEncoder().encodeBitmap(link, BarcodeFormat.QR_CODE, 640, 640)

    /** A follow code from the scanner, the clipboard or a tapped link. */
    private fun followCode(text: String) {
        val p = Follow.parse(text)
        if (p == null) { toast(I18n.x.badCode); return }
        if (!Relay.configured) { toast(I18n.x.notReady); return }
        // A phone cannot follow itself (its own code scanned or tapped by mistake).
        if (Sharing.followers(this).any { it.channel == p.channel }) { toast(I18n.x.ownCode); return }
        // Following someone while set to "own sensor only": now it is both.
        if (settings.mode == 1) settings.mode = 3
        Follow.add(this, p)
        // Following needs to run in the background too, like the sensor connection.
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) askBattery()
        viewing.value = p.channel
        getPreferences(MODE_PRIVATE).edit().putString("viewing", p.channel).apply()
        toast(I18n.x.addedFollow(p.name))
        goScreen.value = "main"
        refresh()
    }

    private fun handleLink(i: Intent?) {
        i?.getStringExtra(EXTRA_VIEW)?.let { ch ->
            viewing.value = ch.ifEmpty { null }
            getPreferences(MODE_PRIVATE).edit().putString("viewing", viewing.value).apply()
            goScreen.value = "main"
        }
        val data = i?.data ?: return
        if (data.scheme == "gluko" || data.host == LINK_HOST) followCode(data.toString())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    fun openPrivacy() {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) } catch (_: Exception) {}
    }

    private fun support() {
        if (SUPPORT_URL.isBlank()) { toast(I18n.x.supportSoon); return }
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL))) } catch (_: Exception) {}
    }

    /** Whose alarm limits the settings screen edits: null = this phone's own sensor. */
    private val alarmFor = mutableStateOf<String?>(null)

    private fun alarmPerson(): Followed? {
        val people = Follow.people(this)
        alarmFor.value?.let { ch -> people.firstOrNull { it.channel == ch }?.let { return it } }
        return if (settings.usesSensor) null else people.firstOrNull()
    }

    /** Change how the app is used; the sensor connection stops when only following. */
    private fun setMode(m: Int) {
        settings.mode = m
        if (!settings.usesSensor) BleService.stop(this)
        else if (store.liveWanted && store.streamingEnabled) BleService.start(this)
        viewing.value = null
        alarmFor.value = null
        askPermissions()
        refresh()
    }

    private val al: Settings get() = alarmPerson()?.let { Settings.forPerson(this, it.channel) } ?: settings

    private fun alarmViews(): List<Pair<String?, String>> {
        val people = Follow.people(this)
        val own = if (settings.usesSensor) listOf<Pair<String?, String>>(null to I18n.x.me) else emptyList()
        return own + people.map { it.channel to it.name }
    }

    private fun settingsState() = SettingsState(
        mode = settings.mode, usesSensor = settings.usesSensor,
        alarmViews = alarmViews(), alarmFor = alarmPerson()?.channel, alarmName = alarmPerson()?.name,
        low = al.low, high = al.high, targetLow = al.targetLow, targetHigh = al.targetHigh,
        lowOn = al.lowAlarm, highOn = al.highAlarm, lossOn = al.lossAlarm,
        lossMinutes = al.lossMinutes, repeatMinutes = al.repeatMinutes,
        connection = store.connection, streamingEnabled = store.streamingEnabled, autoTakeOver = settings.autoTakeOver,
        batteryOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
        sensor = store.serial, version = versionName(),
        headphone = settings.headphoneAlarm,
        loudAlarm = settings.loudAlarm,
        liveNotif = settings.liveNotification,
        overrideSilent = settings.overrideSilent,
        vibrateOnly = settings.vibrateOnly,
        watchMinutes = settings.watchMinutes,
        urgentOn = al.urgentLowOn, urgentLow = al.urgentLow, predictOn = settings.predictOn,
        predictMinutes = settings.predictMinutes, snoozeOn = settings.snoozeButtons, nightOn = al.nightOn,
        nightStart = al.nightStart, nightEnd = al.nightEnd, nightLow = al.nightLow, nightHigh = al.nightHigh,
        alarmSeconds = settings.alarmSeconds,
        theme = settings.theme,
        language = settings.language,
        stepsOn = settings.stepsOn, weightOn = settings.weightOn, bpOn = settings.bpOn, heightCm = settings.heightCm,
    )

    private fun settingsActions(
        back: () -> Unit, openLog: () -> Unit,
        exportCsv: () -> Unit, backup: () -> Unit, restore: () -> Unit, chooseSound: () -> Unit,
    ) = SettingsActions(
        setMode = { setMode(it) },
        setAlarmFor = { alarmFor.value = it; refresh() },
        privacy = { openPrivacy() },
        setLow = { al.low = it; refresh() },
        setHigh = { al.high = it; refresh() },
        setTargetLow = { al.targetLow = it; refresh() },
        setTargetHigh = { al.targetHigh = it; refresh() },
        setLowOn = { al.lowAlarm = it; refresh() },
        setHighOn = { al.highAlarm = it; refresh() },
        setLossOn = { al.lossAlarm = it; refresh() },
        setLossMinutes = { al.lossMinutes = it; refresh() },
        setRepeatMinutes = { al.repeatMinutes = it; refresh() },
        startLive = { store.liveWanted = true; BleService.start(this); refresh() },
        stopLive = { BleService.stop(this); refresh() },
        setAutoTakeOver = { settings.autoTakeOver = it; if (!it) store.enableOnNextScan = false; refresh() },
        battery = { askBattery() },
        openLog = openLog,
        shareLog = { shareLog() },
        back = back,
        soundSettings = { openAlarmChannel() },
        testAlarm = { Alerts.test(this) },
        setHeadphone = { settings.headphoneAlarm = it; refresh() },
        setLoudAlarm = { settings.loudAlarm = it; refresh() },
        setOverrideSilent = { settings.overrideSilent = it; refresh() },
        setVibrateOnly = { settings.vibrateOnly = it; refresh() },
        support = { support() },
        setWatchMinutes = { settings.watchMinutes = it; refresh() },
        setUrgentOn = { al.urgentLowOn = it; refresh() },
        setUrgentLow = { al.urgentLow = it; refresh() },
        setPredictOn = { settings.predictOn = it; refresh() },
        setPredictMinutes = { settings.predictMinutes = it; refresh() },
        setSnoozeOn = { settings.snoozeButtons = it; refresh() },
        setNightOn = { al.nightOn = it; refresh() },
        setNightStart = { al.nightStart = it; refresh() },
        setNightEnd = { al.nightEnd = it; refresh() },
        setNightLow = { al.nightLow = it; refresh() },
        setNightHigh = { al.nightHigh = it; refresh() },
        setLiveNotif = { settings.liveNotification = it; if (store.liveWanted && store.streamingEnabled) BleService.start(this); refresh() },
        setAlarmSeconds = { settings.alarmSeconds = it; refresh() },
        chooseSound = chooseSound,
        setTheme = { settings.theme = it; themeMode.intValue = it; refresh() },
        setLanguage = { settings.language = it; language.intValue = it; Alerts.createChannels(this); GlukoWidget.update(this); refresh() },
        exportCsv = exportCsv, backup = backup, restore = restore,
        setModule = { m, on ->
            when (m) {
                "steps" -> { settings.stepsOn = on; if (on) Steps.start(this) else Steps.stop(this) }
                "weight" -> settings.weightOn = on
                "bp" -> settings.bpOn = on
            }
            GlukoWidget.update(this); refresh()
        },
        editHeight = { askHeight.value = true },
    )

    private fun openAlarmChannel() {
        try {
            startActivity(
                Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(AndroidSettings.EXTRA_CHANNEL_ID, Alerts.ALERT_CHANNEL)
            )
        } catch (_: Exception) {
            startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    @Suppress("DEPRECATION")
    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) { "" }

    override fun onResume() {
        super.onResume()
        Alerts.silence(); Alerts.ackSensorEnd(this)
        Steps.flush(this)
        refresh()
        val adapter = nfc
        if (!settings.usesSensor) return
        if (adapter == null) {
            message.value = I18n.t.noNfc
            return
        }
        if (!adapter.isEnabled) message.value = I18n.t.nfcOff
        adapter.enableReaderMode(
            this,
            { tag ->
                runOnUiThread { message.value = I18n.t.reading; refresh() }
                val m = NfcReader.handle(this, tag)
                runOnUiThread { message.value = m; refresh() }
            },
            NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            null
        )
    }

    override fun onPause() {
        nfc?.disableReaderMode(this)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Steps.start(this)
        refresh()
    }

    private fun askPermissions() {
        val need = ArrayList<String>()
        if (settings.mode == 0 || !settings.usesSensor) {
            // Bluetooth only when this phone reads a sensor.
        } else if (Build.VERSION.SDK_INT >= 31) {
            need += Manifest.permission.BLUETOOTH_SCAN
            need += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            need += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 29 && settings.mode != 0 && settings.stepsOn && Steps.hasSensor(this) &&
            !getPreferences(MODE_PRIVATE).getBoolean("stepsAsked", false)) {
            // Asked once; later from the steps page.
            need += Manifest.permission.ACTIVITY_RECOGNITION
            getPreferences(MODE_PRIVATE).edit().putBoolean("stepsAsked", true).apply()
        }
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        try {
            startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun shareLog() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, I18n.t.logSubject)
            putExtra(Intent.EXTRA_TEXT, AppLog.fullText())
        }
        startActivity(Intent.createChooser(i, I18n.t.send))
    }
}
