package hu.gluko.teszt

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.widget.RemoteViews
import java.util.UUID

/**
 * Foreground service that keeps the Bluetooth connection to the Libre 2,
 * following Juggluco's Libre2GattCallback.
 */
@SuppressLint("MissingPermission")
class BleService : Service() {
    companion object {
        private val SERVICE: UUID = UUID.fromString("0000fde3-0000-1000-8000-00805f9b34fb")
        private val LOGIN: UUID = UUID.fromString("0000f001-0000-1000-8000-00805f9b34fb")
        private val DATA: UUID = UUID.fromString("0000f002-0000-1000-8000-00805f9b34fb")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val LIVE_CHANNEL = Alerts.LIVE_CHANNEL
        private const val LIVE_ID = 1
        private const val ACTION_STOP = "hu.gluko.teszt.STOP"
        private const val WATCHDOG_MS = 4 * 60_000L
        private const val CONNECT_TIMEOUT_MS = 60_000L

        fun start(context: Context) {
            val i = Intent(context, BleService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BleService::class.java).setAction(ACTION_STOP))
        }

        fun createChannels(context: Context) = Alerts.createChannels(context)
    }

    private lateinit var store: SensorStore
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var scanning = false
    private var stopped = false
    private var lastData = 0L
    private var startedAt = 0L

    // per connection
    private var phase = 0
    private var g2Session = 0
    private val packet = ByteArray(46)
    private var have1 = false
    private var have2 = false
    private val authResponse = ByteArray(25)

    private val adapter: BluetoothAdapter? get() = getSystemService(BluetoothManager::class.java)?.adapter

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        store = SensorStore.get(this)
        Settings.get(this) // applies the chosen language
        createChannels(this)
        Sharing.init(this)
        Steps.start(this)
        thread = HandlerThread("ble").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            store.liveWanted = false
            handler.post { shutdown() }
            stopSelf()
            return START_NOT_STICKY
        }
        val n = liveNotification(store.last)
        if (Build.VERSION.SDK_INT >= 29) startForeground(LIVE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(LIVE_ID, n)
        handler.post { begin() }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.post { shutdown() }
        thread.quitSafely()
        super.onDestroy()
    }

    // ---------------- connection management (runs on "ble" thread) ----------------

    private fun begin() {
        stopped = false
        if (!store.streamingEnabled || store.uid == null || store.info == null) {
            AppLog.i("BLE: még nincs bekapcsolt Bluetooth ehhez a szenzorhoz – szkenneld be NFC-vel bekapcsolt kapcsolóval.")
            status(Conn.NOT_SET)
            return
        }
        if (gatt != null || scanning) return
        startedAt = System.currentTimeMillis()
        AppLog.i("BLE: szolgáltatás indul")
        connectKnown()
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_MS)
        handler.removeCallbacks(lossTicker)
        handler.postDelayed(lossTicker, 60_000L)
    }

    /** Once a minute: signal loss alarm and keeping the notification's "x minutes ago" fresh. */
    private val lossTicker = object : Runnable {
        override fun run() {
            if (stopped) return
            val since = if (lastData > 0) lastData else startedAt
            Alerts.checkLoss(this@BleService, (System.currentTimeMillis() - since) / 60_000L)
            GlukoWidget.update(this@BleService)
            Alerts.checkSensorEnd(this@BleService)
            Sharing.push(this@BleService)
            getSystemService(NotificationManager::class.java).notify(LIVE_ID, liveNotification(store.last))
            handler.postDelayed(this, 60_000L)
        }
    }

    /**
     * Connect straight to the sensor's known address with autoConnect, like Juggluco: Android then
     * waits for the sensor's next advertisement by itself, which is far more reliable than our own
     * scanning (the sensor only advertises for a moment each minute). Scan only if no address.
     */
    private fun connectKnown() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            status(Conn.BT_OFF)
            handler.postDelayed({ if (!stopped && gatt == null) connectKnown() }, 30_000)
            return
        }
        val mac = store.address
        if (mac == null) { startScan(); return }
        val d = try { a.getRemoteDevice(mac) } catch (e: Exception) { AppLog.e("BLE cím", e); null }
        if (d == null) { startScan(); return }
        device = d
        stopScan()
        waitingSince = System.currentTimeMillis()
        connect(d, true)
    }
    private var waitingSince = 0L

    private val watchdog = object : Runnable {
        override fun run() {
            if (stopped) return
            val now = System.currentTimeMillis()
            if (connected && now - lastData > WATCHDOG_MS) {
                // Connected but silent: start over.
                AppLog.i("BLE: kapcsolódva, de ${WATCHDOG_MS / 60000} perce nincs adat, újrakapcsolódás")
                gatt?.let { try { it.disconnect() } catch (_: Exception) {} }
                closeGatt()
                connectKnown()
            } else if (!connected && gatt != null && now - waitingSince > 15 * 60_000L) {
                // Waiting for a long time: renew the pending connection, and look around once.
                AppLog.i("BLE: 15 perce várunk a szenzorra, a várakozás megújítása")
                closeGatt()
                connectKnown()
                startScan()
            } else if (gatt == null && !scanning) {
                connectKnown()
            }
            handler.postDelayed(this, WATCHDOG_MS)
        }
    }

    private fun startScan() {
        if (scanning) return
        val a = adapter
        if (a == null || !a.isEnabled) { status(Conn.BT_OFF); handler.postDelayed({ if (!stopped) startScan() }, 30_000); return }
        val scanner = a.bluetoothLeScanner ?: return
        val filters = ArrayList<ScanFilter>()
        store.bleName?.let { filters.add(ScanFilter.Builder().setDeviceName(it).build()) }
        store.address?.let { mac -> try { filters.add(ScanFilter.Builder().setDeviceAddress(mac).build()) } catch (_: Exception) {} }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(filters, settings, scanCallback)
            scanning = true
            status(Conn.SEARCHING)
            AppLog.i("BLE: keresés ${store.bleName} / ${store.address}")
        } catch (e: Exception) {
            AppLog.e("BLE keresés", e)
        }
        // Android limits how often scans may start, so only one timed stop is ever pending.
        handler.removeCallbacks(scanTimeout)
        handler.postDelayed(scanTimeout, 2 * 60_000L)
    }

    private val scanTimeout = Runnable { stopScan() }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post { found(result.device) }
        }

        override fun onScanFailed(errorCode: Int) {
            AppLog.i("BLE: keresés hiba $errorCode")
            scanning = false
            handler.postDelayed({ if (!stopped) startScan() }, 60_000)
        }
    }

    private fun found(d: BluetoothDevice) {
        if (stopped || connected) return
        val name = try { d.name } catch (_: Exception) { null }
        if (name != store.bleName && d.address != store.address) return
        AppLog.i("BLE: megtalálva ${d.address} ($name)")
        stopScan()
        device = d
        // Replace a pending automatic connection with a direct one to the device just seen.
        closeGatt()
        handler.postDelayed({ if (!stopped && gatt == null) connect(d, false) }, 600)
    }

    /** A direct (non-automatic) connection that does not succeed falls back to waiting with autoConnect. */
    private val connectTimeout = Runnable {
        if (!stopped && gatt != null && !connected) {
            AppLog.i("BLE: közvetlen kapcsolódás nem sikerült, várakozás a szenzorra")
            closeGatt()
            device?.let { waitingSince = System.currentTimeMillis(); connect(it, true) } ?: connectKnown()
        }
    }
    private var connected = false

    private fun connect(d: BluetoothDevice, auto: Boolean) {
        status(Conn.CONNECTING)
        connected = false
        try {
            gatt = if (Build.VERSION.SDK_INT >= 26) d.connectGatt(this, auto, callback, BluetoothDevice.TRANSPORT_LE)
                   else d.connectGatt(this, auto, callback)
            AppLog.i("BLE: connectGatt(auto=$auto) → ${if (gatt == null) "null" else "elindult"}")
        } catch (e: Exception) {
            AppLog.e("BLE connectGatt", e)
            gatt = null
        }
        handler.removeCallbacks(connectTimeout)
        if (!auto) handler.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
    }

    private fun closeGatt() {
        closeSession()
        gatt?.let { try { it.close() } catch (_: Exception) {} }
        gatt = null
    }

    private fun shutdown() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        stopScan()
        gatt?.let { try { it.disconnect() } catch (_: Exception) {} }
        closeGatt()
        status(Conn.STOPPED)
        AppLog.i("BLE: leállítva")
    }

    private fun closeSession() {
        if (g2Session > 0) Native.g2Close(g2Session)
        g2Session = 0
    }

    // ---------------- GATT ----------------

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post { onState(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post { onServices(g, status) }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            handler.post { onDescriptor(g, d, status) }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            handler.post { onWrite(g, c, status) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= 33) return
            val v = c.value?.copyOf() ?: return
            handler.post { onChanged(g, c.uuid, v) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val v = value.copyOf()
            handler.post { onChanged(g, c.uuid, v) }
        }
    }

    private fun onState(g: BluetoothGatt, st: Int, newState: Int) {
        if (g != gatt) { AppLog.i("BLE: régi kapcsolat állapota: $newState ($st)"); return }
        if (newState == BluetoothProfile.STATE_CONNECTED) {
            connected = true
            handler.removeCallbacks(connectTimeout)
            AppLog.i("BLE: kapcsolódva (status=$st)")
            status(Conn.LOGGING_IN)
            phase = 0
            if (Build.VERSION.SDK_INT >= 21) g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
            if (!g.discoverServices()) { AppLog.i("BLE: discoverServices hiba"); g.disconnect() }
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
            connected = false
            handler.removeCallbacks(connectTimeout)
            AppLog.i("BLE: kapcsolat bontva (status=$st)")
            status(Conn.RECONNECTING)
            closeGatt()
            if (!stopped) {
                val d = device
                // The sensor wakes up about once a minute; wait for it with autoConnect.
                if (d != null) handler.postDelayed({
                    if (!stopped && gatt == null) { waitingSince = System.currentTimeMillis(); connect(d, true) }
                }, 1000)
                else connectKnown()
            }
        }
    }

    private fun onServices(g: BluetoothGatt, st: Int) {
        if (g != gatt) return
        val s = g.getService(SERVICE)
        val login = s?.getCharacteristic(LOGIN)
        val data = s?.getCharacteristic(DATA)
        if (st != BluetoothGatt.GATT_SUCCESS || login == null || data == null) {
            AppLog.i("BLE: a szenzor szolgáltatása nem található (status=$st)")
            g.disconnect(); return
        }
        have1 = false; have2 = false
        if (store.generation == 2) {
            phase = 1
            if (!enableNotify(g, login)) g.disconnect()
        } else {
            val count = store.nextUnlockCount()
            val key = Native.unlockPayload(store.uid!!, store.blueInfo ?: store.info!!, store.enableCode, count)
            AppLog.i("BLE: bejelentkezés (gen1, számláló=$count)")
            if (key == null) { AppLog.i("BLE: nincs feloldókulcs"); g.disconnect(); return }
            phase = 5
            if (!write(g, login, key)) g.disconnect()
        }
    }

    private fun onDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) {
        if (g != gatt) return
        if (st != BluetoothGatt.GATT_SUCCESS) { AppLog.i("BLE: leíró írás hiba $st"); g.disconnect(); return }
        if (store.generation == 2 && phase == 1 && d.characteristic.uuid == LOGIN) {
            phase = 2
            val login = g.getService(SERVICE).getCharacteristic(LOGIN)
            if (!write(g, login, byteArrayOf(0x20))) g.disconnect()
        } else if (d.characteristic.uuid == DATA) {
            phase = 4
            AppLog.i("BLE: bejelentkezve, adatra várunk")
            status(Conn.LIVE)
        }
    }

    private fun onWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) {
        if (g != gatt) return
        if (st != BluetoothGatt.GATT_SUCCESS) { AppLog.i("BLE: írás hiba $st (fázis $phase)"); g.disconnect(); return }
        if (store.generation != 2 && phase == 5) {
            val data = g.getService(SERVICE).getCharacteristic(DATA)
            if (!enableNotify(g, data)) g.disconnect()
        }
    }

    private fun onChanged(g: BluetoothGatt, uuid: UUID, v: ByteArray) {
        if (g != gatt) return
        if (uuid == LOGIN && store.generation == 2) {
            when (phase) {
                2 -> gen2Challenge(g, v)
                3 -> gen2Response(g, v)
            }
            return
        }
        if (uuid != DATA || phase != 4) return
        when (v.size) {
            20 -> { System.arraycopy(v, 0, packet, 0, 20); have1 = true; have2 = false }
            18 -> if (have1) { System.arraycopy(v, 0, packet, 20, 18); have2 = true }
            8 -> if (have1 && have2) {
                System.arraycopy(v, 0, packet, 38, 8)
                have1 = false; have2 = false
                frame(packet.copyOf())
            }
            else -> AppLog.i("BLE: váratlan csomaghossz ${v.size}")
        }
    }

    private fun gen2Challenge(g: BluetoothGatt, challenge: ByteArray) {
        if (challenge.size != 14) { AppLog.i("gen2: hibás kihívás ${challenge.size}"); g.disconnect(); return }
        val prov = store.provisioning
        val uid = store.uid
        if (prov == null || prov.size < 10 || uid == null) { AppLog.i("gen2: nincs provisioning adat"); g.disconnect(); return }
        closeSession()
        val root = if (prov.size == 12) (prov[10].toInt() and 0xff) or ((prov[11].toInt() and 0xff) shl 8) else 0
        val s = Native.g2Open(root, uid)
        if (s <= 0) { AppLog.i("gen2: session hiba $s"); g.disconnect(); return }
        g2Session = s
        val req = Native.g2BleAuthRequest(s, 0x1f, prov.copyOf(10) + challenge)
        if (req == null || req.size != 19) { AppLog.i("gen2: kérés hiba"); g.disconnect(); return }
        phase = 3
        val login = g.getService(SERVICE).getCharacteristic(LOGIN)
        if (!write(g, login, req)) g.disconnect()
    }

    private fun gen2Response(g: BluetoothGatt, v: ByteArray) {
        if (v.size == 7) { System.arraycopy(v, 0, authResponse, 0, 7); return }
        if (v.size != 18) { AppLog.i("gen2: hibás válaszhossz ${v.size}"); g.disconnect(); return }
        System.arraycopy(v, 0, authResponse, 7, 18)
        val st = Native.g2Accept(g2Session, 1, authResponse)
        if (st != 0) { AppLog.i("gen2: hitelesítés sikertelen $st"); g.disconnect(); return }
        val data = g.getService(SERVICE).getCharacteristic(DATA)
        if (!enableNotify(g, data)) g.disconnect()
    }

    private fun frame(raw: ByteArray) {
        val wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gluko:frame")
        wake.acquire(10_000)
        try {
            val gen2 = store.generation == 2
            val f = if (gen2) Native.g2DecryptBle(g2Session, raw) else raw
            if (f == null || f.size != 46) { AppLog.i("BLE: csomag visszafejtése sikertelen"); return }
            val r = Reading.parse(Native.stream(store.uid!!, store.info!!, f, store.state(), Native.now(), gen2))
            if (r == null) { AppLog.i("BLE: csomag feldolgozása sikertelen (szkenneld be újra NFC-vel)"); return }
            r.state?.let { store.saveState(it) }
            val fresh = History.get(this).add(r, true)
            if (!fresh) return
            val gap = if (lastData > 0) (System.currentTimeMillis() - lastData) / 60_000L else 0L
            if (gap >= 45) gapHint(gap)
            lastData = System.currentTimeMillis()
            store.lastBle = lastData
            AppLog.i("BLE: ${r.describe()}")
            store.publish(r)
            if (r.valid) {
                getSystemService(NotificationManager::class.java).notify(LIVE_ID, liveNotification(r))
                Alerts.check(this, r)
                Alerts.toWatch(this, r)
                Sharing.push(this)
                GlukoWidget.update(this)
            }
        } finally {
            if (wake.isHeld) wake.release()
        }
    }

    // ---------------- helpers ----------------

    @Suppress("DEPRECATION")
    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0
        } else {
            c.value = value
            g.writeCharacteristic(c)
        }
        if (!ok) AppLog.i("BLE: írás nem indult el")
        return ok
    }

    @Suppress("DEPRECATION")
    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean {
        if (!g.setCharacteristicNotification(c, true)) return false
        val d = c.getDescriptor(CCCD) ?: return false
        val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == 0
        else { d.value = v; g.writeDescriptor(d) }
    }

    private fun status(s: Conn) {
        val changed = store.connection != s
        store.setConnection(s)
        if (changed) try {
            getSystemService(NotificationManager::class.java).notify(LIVE_ID, liveNotification(store.last))
        } catch (_: Exception) {}
    }

    /** After a long gap the sensor only resends ~45 minutes over Bluetooth; a scan fills up to 8 hours. */
    private fun gapHint(minutes: Long) {
        AppLog.i("BLE: $minutes perces kiesés után újra van adat")
        val n = Notification.Builder(this, LIVE_CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(I18n.t.gapTitle(minutes))
            .setContentText(I18n.t.gapText)
            .setStyle(Notification.BigTextStyle().bigText(I18n.t.gapText))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        getSystemService(NotificationManager::class.java).notify(4, n)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /**
     * Status bar icon showing the value itself (e.g. "5,8"). Android only uses the shape (alpha) of
     * the icon and colours it itself, so the text is drawn white on transparent, as large as fits.
     */
    private fun valueIcon(text: String): android.graphics.drawable.Icon {
        val size = 96
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = 80f
        }
        // Shrink until the text fits the width.
        while (p.measureText(text) > size - 2 && p.textSize > 20f) p.textSize -= 2f
        val fm = p.fontMetrics
        val y = size / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText(text, size / 2f, y, p)
        return android.graphics.drawable.Icon.createWithBitmap(bmp)
    }

    /** Widget-like notification: big value, arrow, time and change; the expanded one adds a 3 hour curve. */
    private fun liveNotification(r: Reading?): Notification {
        if (!Settings.get(this).liveNotification) {
            // Android requires a notification for the background connection; keep it out of the way.
            return Notification.Builder(this, Alerts.QUIET_CHANNEL)
                .setSmallIcon(R.drawable.ic_drop)
                .setContentTitle("Gluora")
                .setContentText(I18n.t.conn(store.connection))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setShowWhen(false)
                .setContentIntent(openApp())
                .build()
        }
        val title = if (r != null && r.valid) "${r.mmolText()} mmol/L ${r.arrow()}" else "Gluora"
        val history = History.get(this)
        val s = Settings.get(this)
        val now = System.currentTimeMillis()
        val latest = history.latest()
        fun fill(v: RemoteViews) {
            if (latest == null) {
                v.setTextViewText(R.id.n_value, "–"); v.setTextViewText(R.id.n_arrow, "")
                v.setTextViewText(R.id.n_info, I18n.t.conn(store.connection))
                return
            }
            val stale = now - latest.time > 15 * 60_000L
            v.setTextViewText(R.id.n_value, Alerts.mmolText(latest.mmol))
            v.setTextViewText(R.id.n_arrow, if (stale) "" else when (latest.trend) { 1 -> "↓"; 2 -> "↘"; 3 -> "→"; 4 -> "↗"; 5 -> "↑"; else -> "" })
            val color = when { latest.mmol < s.low -> 0xFFE05555.toInt(); latest.mmol > s.high -> 0xFFE0A030.toInt(); else -> 0 }
            if (color != 0 && !stale) { v.setTextColor(R.id.n_value, color); v.setTextColor(R.id.n_arrow, color) }
            val time = java.text.SimpleDateFormat("HH:mm", I18n.t.locale).format(java.util.Date(latest.time))
            val d = history.delta(15)
            val change = d?.let { (if (it >= 0) "+" else "−") + Alerts.mmolText(kotlin.math.abs(it)) + " " + I18n.t.per15 } ?: ""
            v.setTextViewText(R.id.n_info, listOf("mmol/L · $time" + if (stale) " (${I18n.t.old})" else "", change).filter { it.isNotBlank() }.joinToString("\n"))
        }
        val small = RemoteViews(packageName, R.layout.notif_small).also { fill(it) }
        val big = RemoteViews(packageName, R.layout.notif_big).also {
            fill(it)
            it.setImageViewBitmap(R.id.n_chart, GlukoWidget.chart(history.since(now - 3 * 3600_000L), now, s))
        }
        val fresh = latest != null && now - latest.time <= 15 * 60_000L
        val builder = Notification.Builder(this, LIVE_CHANNEL)
        if (fresh) builder.setSmallIcon(valueIcon(Alerts.mmolText(latest!!.mmol))) else builder.setSmallIcon(R.drawable.ic_drop)
        return builder
            .setContentTitle(title)
            .setContentText(I18n.t.conn(store.connection))
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(r != null && r.valid)
            .setWhen(r?.timeMillis ?: System.currentTimeMillis())
            .setContentIntent(openApp())
            .build()
    }
}
