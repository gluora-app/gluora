package hu.gluko.teszt

import android.content.Context
import android.nfc.Tag
import android.nfc.tech.NfcV

/**
 * NFC side of the Libre 2, following Juggluco's AlgNfcV / Gen2 classes:
 * read patch info, read the 344 byte FRAM, process it, and optionally switch
 * on Bluetooth streaming for this app.
 */
object NfcReader {
    private const val FLAGS: Byte = 2
    private const val ABBOTT: Byte = 0xa1.toByte()
    private const val MANUFACTURER: Byte = 7
    private const val FRAM_BYTES = 344

    // gen2 sub-commands
    private const val ENABLE_STREAMING: Byte = 0x1e
    private const val AUTH_FRAM_READ: Byte = 0x1f
    private const val READ_CHALLENGE: Byte = 0x20
    private const val READ_BLOCKS: Byte = 0x21
    private const val READ_ROOT_SLOT: Byte = 0x22

    /** Returns a short Hungarian message for the screen. */
    fun handle(context: Context, tag: Tag): String {
        val store = SensorStore.get(context)
        val uid = tag.id
        AppLog.i("NFC: címke ${uid.hex()}")
        // Classic Libre 2 has 0x07 here, Libre 2 Plus / newer sensors e.g. 0x7A.
        // Like Juggluco, decide by the patch info instead of this byte.
        if (uid.size != 8) return I18n.t.notLibre
        val nfc = NfcV.get(tag) ?: return I18n.t.notLibre
        try {
            nfc.connect()
            val info = command(nfc, byteArrayOf(FLAGS, ABBOTT, MANUFACTURER), 10)?.drop1()
            if (info == null || info.size != 6) {
                AppLog.i("NFC: nincs patchInfo (uid[6]=%02X)".format(uid[6].toInt() and 0xff))
                return if (uid[6].toInt() != 7) I18n.t.readFailLibre3 else I18n.t.readFail
            }
            val gen = Native.generation(info)
            val serial = Native.serial(uid, info)
            AppLog.i("NFC: patchInfo=${info.hex()} generáció=$gen sorozatszám=$serial")
            if (gen !in 1..2) return I18n.t.unsupported(gen)
            store.setSensor(uid, info, serial, gen)

            val fram = if (gen == 2) readFramGen2(nfc, uid) else readFramGen1(nfc)
            if (fram == null || fram.size != FRAM_BYTES) return I18n.t.readInterrupted

            val reading = Reading.parse(Native.scan(uid, info, fram, store.state(), Native.now()))
                ?: return I18n.t.processFail
            AppLog.i("NFC: fázis=${reading.phase} kor=${reading.ageMinutes} perc, ${reading.describe()}")
            AppLog.i("NFC: percenkénti ${reading.minuteValues.size} db, 15 perces ${reading.quarterValues.size} db" +
                (reading.quarterValues.firstOrNull()?.let { " (perc ${it.first}–${reading.quarterValues.last().first}, most ${reading.trendMinute})" } ?: ""))
            if (!reading.ok) {
                return when (reading.phase) {
                    1 -> I18n.t.notStarted
                    2 -> I18n.t.warmup
                    else -> I18n.t.ended(reading.phase)
                }
            }
            reading.state?.let { store.saveState(it) }
            History.get(context).add(reading, false)
            GlukoWidget.update(context)
            Sharing.init(context)
            Sharing.push(context)
            store.publish(reading)
            store.setSensorAge(reading.ageMinutes, Native.wearMinutes(info))
            Alerts.checkSensorEnd(context)

            var extra = ""
            // Switch Bluetooth on for this app when it is not on yet for this sensor, or when no
            // value has come over Bluetooth for 10 minutes. A working connection is left alone.
            val silentMinutes = (System.currentTimeMillis() - store.lastBle) / 60_000L
            val takeOver = store.enableOnNextScan || (Settings.get(context).autoTakeOver &&
                (!store.streamingEnabled || silentMinutes >= 10))
            if (takeOver) AppLog.i("NFC: Bluetooth átvétele (bekapcsolva=${store.streamingEnabled}, $silentMinutes perce nincs BLE adat)")
            if (takeOver) {
                val enabled = if (gen == 2) enableGen2(nfc, uid, store) else enableGen1(nfc, uid, info, store)
                if (enabled) {
                    store.enableOnNextScan = false
                    store.liveWanted = true
                    BleService.start(context)
                    extra = "\n" + I18n.t.btOn
                } else {
                    extra = "\n" + I18n.t.btFail
                }
            } else if (store.streamingEnabled && store.liveWanted) {
                BleService.start(context)
            }
            return (if (reading.valid) "${reading.mmolText()} mmol/L ${reading.arrow()}" else I18n.t.noValue) + extra
        } catch (e: Exception) {
            AppLog.e("NFC", e)
            return I18n.t.nfcError(e.message ?: "")
        } finally {
            try { nfc.close() } catch (_: Exception) {}
        }
    }

    // ---------- low level ----------

    private fun ByteArray.drop1(): ByteArray = copyOfRange(1, size)
    private fun good(r: ByteArray?) = r != null && r.isNotEmpty() && (r[0].toInt() and 1) == 0

    /** transceive with retries; returns the whole reply including the status byte. */
    private fun command(nfc: NfcV, cmd: ByteArray, tries: Int = 5): ByteArray? {
        val deadline = System.currentTimeMillis() + 5000
        repeat(tries) {
            try {
                val r = nfc.transceive(cmd)
                if (good(r)) return r
            } catch (e: android.nfc.TagLostException) {
                AppLog.i("NFC: címke elveszett")
                return null
            } catch (e: Exception) {
                if (System.currentTimeMillis() > deadline) return null
            }
        }
        return null
    }

    /** Classic Libre 2: plain ISO 15693 "read multiple blocks", 3 blocks at a time. */
    private fun readFramGen1(nfc: NfcV): ByteArray? {
        val blocks = FRAM_BYTES / 8
        val out = ByteArray(FRAM_BYTES)
        var i = 0
        while (i < blocks) {
            val n = minOf(3, blocks - i)
            val r = command(nfc, byteArrayOf(FLAGS, 0x23, i.toByte(), (n - 1).toByte()))
            if (r == null || r.size < 1 + n * 8) return null
            System.arraycopy(r, 1, out, i * 8, n * 8)
            i += n
        }
        return out
    }

    /** gen2: read challenge, open a session and build the authenticated command. */
    private fun prepareGen2(nfc: NfcV, uid: ByteArray, sub: Byte, request: ByteArray): Int {
        val root = command(nfc, byteArrayOf(FLAGS, ABBOTT, uid[6], READ_ROOT_SLOT))
        if (root == null || root.size < 5) { AppLog.i("gen2: root slot olvasás sikertelen"); return -1 }
        val rootSlot = (root[3].toInt() and 0xff) or ((root[4].toInt() and 0xff) shl 8)
        val ch = command(nfc, byteArrayOf(FLAGS, ABBOTT, uid[6], READ_CHALLENGE)) ?: return -1
        val session = Native.g2Open(rootSlot, uid)
        if (session <= 0) { AppLog.i("gen2: session=$session"); return -1 }
        val auth = Native.g2NfcAuthRequest(session, sub, ch.drop1())
        if (auth == null || auth.size != 19) { Native.g2Close(session); return -1 }
        System.arraycopy(auth, 0, request, 0, 19)
        request[0] = FLAGS; request[1] = ABBOTT; request[2] = MANUFACTURER; request[3] = sub
        return session
    }

    private fun readFramGen2(nfc: NfcV, uid: ByteArray): ByteArray? {
        val req = ByteArray(19)
        val session = prepareGen2(nfc, uid, AUTH_FRAM_READ, req)
        if (session <= 0) return null
        try {
            val resp = command(nfc, req) ?: return null
            val st = Native.g2Accept(session, 0, resp.drop1())
            if (st < 0) { AppLog.i("gen2: FRAM hitelesítés sikertelen ($st)"); return null }
            val blocks = FRAM_BYTES / 8
            val enc = ByteArray(blocks * 8)
            var i = 0
            while (i < blocks) {
                val n = minOf(3, blocks - i)
                val r = command(nfc, byteArrayOf(FLAGS, ABBOTT, MANUFACTURER, READ_BLOCKS, i.toByte(), (n - 1).toByte()))
                if (r == null || r.size < 9 + n * 8) return null
                System.arraycopy(r, 9, enc, i * 8, n * 8)
                i += n
            }
            val fram = Native.g2DecryptNfc(session, 0, blocks, enc) ?: return null
            return if (fram.size >= FRAM_BYTES) fram.copyOf(FRAM_BYTES) else null
        } finally {
            Native.g2Close(session)
        }
    }

    /** Classic Libre 2: switch on streaming with our own unlock code. */
    private fun enableGen1(nfc: NfcV, uid: ByteArray, info: ByteArray, store: SensorStore): Boolean {
        val code = Native.now()
        val payload = Native.enablePayload(uid, info, code) ?: run { AppLog.i("gen1: nincs enable payload"); return false }
        val r = command(nfc, byteArrayOf(FLAGS, ABBOTT, MANUFACTURER) + payload)
        if (r == null) { AppLog.i("gen1: enable streaming parancs sikertelen"); return false }
        val addr = r.drop1()
        store.setStreamingGen1(code, info, addr)
        AppLog.i("gen1: streaming bekapcsolva, kód=$code, info=${info.hex()}, cím=${SensorStore.macOf(addr)}")
        return true
    }

    private fun enableGen2(nfc: NfcV, uid: ByteArray, store: SensorStore): Boolean {
        val req = ByteArray(19)
        val session = prepareGen2(nfc, uid, ENABLE_STREAMING, req)
        if (session <= 0) return false
        try {
            val resp = command(nfc, req) ?: return false
            val reply = Native.g2CommandReply(session, resp.drop1(), 9)
            if (reply == null || reply.size != 9) { AppLog.i("gen2: enable válasz hibás"); return false }
            val meta = Native.g2ExportMetadata(session, 9)
            if (meta == null || meta.size != 9) { AppLog.i("gen2: metaadat hiba"); return false }
            val address = reply.copyOf(6)
            val prov = ByteArray(12)
            System.arraycopy(meta, 0, prov, 0, 7)
            System.arraycopy(reply, 6, prov, 7, 3)
            System.arraycopy(meta, 7, prov, 10, 2)
            store.setStreamingGen2(prov, address)
            AppLog.i("gen2: streaming bekapcsolva, cím=${SensorStore.macOf(address)}")
            return true
        } finally {
            Native.g2Close(session)
        }
    }
}
