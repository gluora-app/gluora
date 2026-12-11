package hu.gluko.teszt

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Low / high / signal loss alerts with their own notification channel and sound. */
object Alerts {
    const val LIVE_CHANNEL = "elo_v2"
    /** Minimal channel for the required background notification: no status bar icon, not on the lock screen. */
    const val QUIET_CHANNEL = "hatter"
    const val ALERT_CHANNEL = "riasztas_v3"
    const val ACTION_SILENCE = "hu.gluko.teszt.SILENCE"
    const val REMIND_CHANNEL = "szenzorcsere"
    const val WATCH_CHANNEL = "ora"
    private const val WATCH_ID = 6
    private var lastWatch = 0L
    private const val REMIND_ID = 5
    private const val ALERT_ID = 2
    private const val LOSS_ID = 3
    private const val END_ID = 8

    private const val NONE = 0
    private const val LOW = -1
    private const val URGENT = -2
    private const val PREDICT = -3
    private const val HIGH = 1
    const val EXTRA_SNOOZE = "snooze"

    private val main = Handler(Looper.getMainLooper())

    private var lastKind = NONE
    private var lastTime = 0L
    private var lossShownAt = 0L

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        // Default importance (without sound) so the value also shows on the lock screen.
        nm.createNotificationChannel(
            NotificationChannel(LIVE_CHANNEL, I18n.t.channelLive, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL, I18n.t.channelQuiet, NotificationManager.IMPORTANCE_MIN).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, I18n.t.channelAlarm, NotificationManager.IMPORTANCE_HIGH).apply {
                description = I18n.t.channelAlarmDesc
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                // The app plays the alarm sound itself (see [sound]), at alarm volume and repeating.
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(REMIND_CHANNEL, I18n.t.remindChannel, NotificationManager.IMPORTANCE_DEFAULT).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        // Watch apps such as Zepp forward ordinary notifications; this one is silent on the phone.
        nm.createNotificationChannel(
            NotificationChannel(WATCH_CHANNEL, I18n.t.channelWatch, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        // Channels of earlier versions, no longer used.
        listOf("riasztas", "riasztas_hang", "riasztas_v2", "elo").forEach { nm.deleteNotificationChannel(it) }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun mmolText(v: Double): String = I18n.num1(v)

    /** When this phone also follows others, its own alarms say so, so it is clear whose value it is. */
    private fun own(context: Context, title: String): String =
        if (Settings.get(context).mode == 3) "${I18n.x.mine}: $title" else title

    @Synchronized
    fun check(context: Context, r: Reading) {
        val s = Settings.get(context)
        clearLoss(context)
        val now = System.currentTimeMillis()
        val low = s.effectiveLow(now)
        val high = s.effectiveHigh(now)
        // Predicted value in [predictMinutes], only from a reliable rate of change.
        val predicted = r.rate?.let { r.mmol + it * s.predictMinutes / 18.0182 }
        val kind = when {
            s.urgentLowOn && r.mmol < s.urgentLow -> URGENT
            s.lowAlarm && r.mmol < low -> LOW
            s.predictOn && predicted != null && predicted < low && (r.rate ?: 0f) < 0f -> PREDICT
            s.highAlarm && r.mmol > high -> HIGH
            else -> NONE
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        if (kind == NONE) {
            if (lastKind != NONE) nm.cancel(ALERT_ID)
            lastKind = NONE
            return
        }
        if (kind != URGENT && now < s.snoozeUntil) return
        val repeat = if (kind == URGENT) minOf(5, s.repeatMinutes) else s.repeatMinutes
        if (kind == lastKind && now - lastTime < repeat * 60_000L) return
        lastKind = kind
        lastTime = now
        val t = I18n.t
        val (title, text, key) = when (kind) {
            URGENT -> Triple(t.alarmUrgent(r.mmolText()), t.urgentText, "urgent")
            LOW -> Triple(t.alarmLow(r.mmolText()), t.lowLimitIs(mmolText(low)), "low")
            PREDICT -> Triple(t.alarmPredict(s.predictMinutes), t.alarmPredictText(r.mmolText(), mmolText(low)), "predict")
            else -> Triple(t.alarmHigh(r.mmolText()), t.highLimitIs(mmolText(high)), "high")
        }
        AppLog.i("Riasztás: $title ${r.arrow()}")
        Entries.get(context).add(Entry(now, now, EntryType.ALARM, r.mmol, key))
        nm.notify(ALERT_ID, build(context, own(context, "$title ${r.arrow()}"), text, snooze = kind != URGENT && s.snoozeButtons))
        // Urgent low always sounds as an alarm clock, at full volume, even in silent mode.
        sound(context, forceAlarm = kind == URGENT)
    }

    /**
     * Current value as an ordinary (not permanent) notification, which watch apps like Zepp forward
     * to the watch. Sent at most every [Settings.watchMinutes] minutes.
     */
    fun toWatch(context: Context, r: Reading) {
        val s = Settings.get(context)
        if (s.watchMinutes <= 0 || !r.valid) return
        val now = System.currentTimeMillis()
        if (now - lastWatch < s.watchMinutes * 60_000L - 20_000L) return
        lastWatch = now
        val d = History.get(context).delta(15)
        val change = d?.let { (if (it >= 0) "+" else "−") + mmolText(kotlin.math.abs(it)) + " " + I18n.t.per15 } ?: ""
        val n = Notification.Builder(context, WATCH_CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle("${r.mmolText()} ${r.arrow()} mmol/L")
            .setContentText(change)
            .setOnlyAlertOnce(false)
            .setShowWhen(true)
            .setWhen(r.timeMillis)
            .setContentIntent(openApp(context))
            .build()
        val nm = context.getSystemService(NotificationManager::class.java)
        // Cancel and post again: watch apps forward a new notification, not an update.
        nm.cancel(WATCH_ID)
        nm.notify(WATCH_ID, n)
    }

    // ---------------- alarms for followed people (this phone's own limits) ----------------

    private val followKind = HashMap<String, Int>()
    private val followTime = HashMap<String, Long>()
    private val followLossAt = HashMap<String, Long>()

    private fun followId(p: Followed) = 100 + Math.floorMod(p.channel.hashCode(), 800)
    private fun followLossId(p: Followed) = 1000 + Math.floorMod(p.channel.hashCode(), 800)

    @Synchronized
    fun checkFollow(context: Context, p: Followed, v: Point) {
        val s = Settings.get(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        if (followLossAt.remove(p.channel) != null) nm.cancel(followLossId(p))
        if (!s.followAlarms) return
        val a = Settings.forPerson(context, p.channel)
        val now = System.currentTimeMillis()
        val low = a.effectiveLow(now)
        val high = a.effectiveHigh(now)
        val kind = when {
            a.urgentLowOn && v.mmol < a.urgentLow -> URGENT
            a.lowAlarm && v.mmol < low -> LOW
            a.highAlarm && v.mmol > high -> HIGH
            else -> NONE
        }
        val last = followKind[p.channel] ?: NONE
        if (kind == NONE) {
            if (last != NONE) nm.cancel(followId(p))
            followKind[p.channel] = NONE
            return
        }
        if (kind != URGENT && now < s.snoozeUntil) return
        val repeat = if (kind == URGENT) minOf(5, a.repeatMinutes) else a.repeatMinutes
        if (kind == last && now - (followTime[p.channel] ?: 0L) < repeat * 60_000L) return
        followKind[p.channel] = kind
        followTime[p.channel] = now
        val t = I18n.t
        val value = mmolText(v.mmol)
        val title = "${p.name}: " + when (kind) {
            URGENT -> t.alarmUrgent(value)
            LOW -> t.alarmLow(value)
            else -> t.alarmHigh(value)
        } + " " + arrowOf(v.trend)
        val text = when (kind) {
            URGENT -> t.urgentText
            LOW -> t.lowLimitIs(mmolText(low))
            else -> t.highLimitIs(mmolText(high))
        }
        AppLog.i("Követés riasztás: $title")
        nm.notify(followId(p), build(context, title, text, snooze = kind != URGENT && s.snoozeButtons))
        sound(context, forceAlarm = kind == URGENT)
    }

    @Synchronized
    fun checkFollowLoss(context: Context, p: Followed, minutes: Long) {
        val s = Settings.get(context)
        val a = Settings.forPerson(context, p.channel)
        if (!s.followAlarms || !a.lossAlarm || minutes < a.lossMinutes) return
        val now = System.currentTimeMillis()
        if (now < s.snoozeUntil) return
        val at = followLossAt[p.channel] ?: 0L
        if (at != 0L && now - at < a.repeatMinutes * 60_000L) return
        followLossAt[p.channel] = now
        AppLog.i("Követés riasztás: ${p.name}, $minutes perce nincs adat")
        context.getSystemService(NotificationManager::class.java).notify(
            followLossId(p), build(context, "${p.name}: ${I18n.t.lossTitle}", I18n.x.followLossText(minutes), s.snoozeButtons)
        )
        sound(context)
    }

    fun followRevoked(context: Context, p: Followed) {
        val n = Notification.Builder(context, REMIND_CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(p.name)
            .setContentText(I18n.x.revokedText)
            .setStyle(Notification.BigTextStyle().bigText(I18n.x.revokedText))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(followLossId(p), n)
    }

    /** Snooze all alarms except urgent low for [minutes]. */
    fun snooze(context: Context, minutes: Int) {
        Settings.get(context).snoozeUntil = System.currentTimeMillis() + minutes * 60_000L
        AppLog.i("Riasztások szundi: $minutes perc")
        silence()
        context.getSystemService(NotificationManager::class.java).cancel(ALERT_ID)
    }

    /** Called about once a minute by the service with the minutes since the last value. */
    @Synchronized
    fun checkLoss(context: Context, minutesWithoutData: Long) {
        val s = Settings.get(context)
        if (!s.lossAlarm || minutesWithoutData < s.lossMinutes) return
        // An expired sensor stops sending: that is the sensor-end alarm's job, not "signal lost".
        if ((SensorStore.get(context).minutesLeft ?: 1L) <= 0L) return
        val now = System.currentTimeMillis()
        if (now < s.snoozeUntil) return
        if (lossShownAt != 0L && now - lossShownAt < s.repeatMinutes * 60_000L) return
        lossShownAt = now
        AppLog.i("Riasztás: jelvesztés, $minutesWithoutData perce nincs adat")
        Entries.get(context).add(Entry(now, now, EntryType.ALARM, minutesWithoutData.toDouble(), "loss"))
        context.getSystemService(NotificationManager::class.java).notify(
            LOSS_ID, build(context, own(context, I18n.t.lossTitle), I18n.t.lossText(minutesWithoutData), s.snoozeButtons)
        )
        sound(context)
    }

    /**
     * Sensor change reminder, once per threshold and sensor: 24 hours and 2 hours before the end,
     * and when it has ended. Called about once a minute by the service and after each scan.
     */
    fun checkSensorEnd(context: Context) {
        val store = SensorStore.get(context)
        val left = store.minutesLeft ?: return
        val serial = store.serial ?: return
        val t = I18n.t
        if (left <= 0) {
            // Ended: sounds like an alarm and repeats until silenced (button, swipe or opening the app).
            // Receiving is not stopped: if the sensor still sends, the values keep coming.
            if (store.endAcknowledged(serial)) return
            val s = Settings.get(context)
            val now = System.currentTimeMillis()
            if (endShownAt != 0L && now - endShownAt < s.repeatMinutes * 60_000L) return
            endShownAt = now
            store.setReminderStage(serial, 3)
            AppLog.i("Riasztás: ${t.remindEnd}")
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.cancel(LOSS_ID)
            nm.notify(END_ID, build(context, own(context, t.remindEnd), t.remindEndText))
            sound(context)
            return
        }
        val stage = when {
            left <= 2 * 60 -> 2
            left <= 24 * 60 -> 1
            else -> 0
        }
        if (stage == 0 || stage <= store.reminderStage(serial)) return
        store.setReminderStage(serial, stage)
        val (title, text) = if (stage == 1) t.remind24 to t.remindText else t.remind2 to t.remindText
        AppLog.i("Emlékeztető: $title")
        val n = Notification.Builder(context, REMIND_CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(own(context, title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(REMIND_ID, n)
    }

    private var endShownAt = 0L

    /** The sensor-end alarm was seen: no more repeats for this sensor. */
    fun ackSensorEnd(context: Context) {
        val store = SensorStore.get(context)
        val serial = store.serial ?: return
        if ((store.minutesLeft ?: 1L) > 0L || store.endAcknowledged(serial)) return
        store.setEndAcknowledged(serial)
        AppLog.i("Szenzorlejárat nyugtázva")
    }

    /** Sends a sample alarm so the sound and vibration can be checked. */
    fun test(context: Context) {
        context.getSystemService(NotificationManager::class.java).notify(
            ALERT_ID, build(context, I18n.t.testTitle, I18n.t.testText)
        )
        sound(context, 8)
    }

    // ---------------- alarm sound ----------------

    private var player: android.media.MediaPlayer? = null
    private var savedVolume = -1
    private val stopRunnable = Runnable { stopSoundNow() }

    /**
     * Play the alarm sound as an alarm (alarm volume, also allowed in Do Not Disturb on most phones),
     * repeating for [seconds] or until silenced. With "loud alarm" the alarm volume is raised to the
     * maximum while it sounds and restored afterwards.
     */
    fun sound(context: Context, seconds: Int = Settings.get(context).alarmSeconds, forceAlarm: Boolean = false) {
        val app = context.applicationContext
        main.post {
            stopSoundNow()
            soundContext = app
            val s = Settings.get(app)
            vibrate(app)
            // Vibration only: no sound, music and calls keep playing. Urgent low still sounds.
            if (s.vibrateOnly && !forceAlarm) {
                AppLog.i("Riasztás: csak rezgés, $seconds mp")
                main.postDelayed(stopRunnable, seconds * 1000L)
                return@post
            }
            val am = app.getSystemService(AudioManager::class.java)
            // Media volume by default; as an alarm clock when it must also sound in silent mode.
            val asAlarm = s.overrideSilent || forceAlarm
            stream = if (asAlarm) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
            if ((s.loudAlarm || forceAlarm) && am != null) {
                try {
                    savedVolume = am.getStreamVolume(stream)
                    am.setStreamVolume(stream, am.getStreamMaxVolume(stream), 0)
                } catch (e: Exception) {
                    savedVolume = -1
                    AppLog.e("hangerő", e)
                }
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(if (asAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val uris = listOfNotNull(
                s.alarmUri?.let { android.net.Uri.parse(it) },
                RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_ALARM),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            ).distinct()
            var started = false
            for (uri in uris) {
                // First a MediaPlayer, then a Ringtone, for each candidate sound.
                try {
                    val mp = android.media.MediaPlayer()
                    mp.setAudioAttributes(attrs)
                    mp.setDataSource(app, uri)
                    mp.isLooping = true
                    mp.prepare()
                    mp.start()
                    player = mp
                    started = true
                } catch (e: Exception) {
                    AppLog.e("riasztás hang (MediaPlayer, $uri)", e)
                }
                if (!started) try {
                    val r = RingtoneManager.getRingtone(app, uri)
                    if (r != null) {
                        r.audioAttributes = attrs
                        if (Build.VERSION.SDK_INT >= 28) r.isLooping = true
                        r.play()
                        alarmRingtone = r
                        started = true
                    }
                } catch (e: Exception) {
                    AppLog.e("riasztás hang (Ringtone, $uri)", e)
                }
                if (started) {
                    val vol = am?.let { "${it.getStreamVolume(stream)}/${it.getStreamMaxVolume(stream)}" } ?: "?"
                    AppLog.i("Riasztás hang: szól $seconds mp, ${if (asAlarm) "ébresztő" else "média"} hangerő $vol")
                    break
                }
            }
            if (!started) {
                AppLog.i("Riasztás hang: egyik hang sem indult el")
                restoreVolume(app)
            } else {
                main.postDelayed(stopRunnable, seconds * 1000L)
            }
            // Media already goes to connected headphones; the alarm stream needs an extra copy there.
            if (asAlarm) headphones(app)
        }
    }

    private var stream = AudioManager.STREAM_MUSIC
    private var alarmRingtone: Ringtone? = null

    private var soundContext: Context? = null

    private fun restoreVolume(context: Context) {
        if (savedVolume < 0) return
        try {
            context.getSystemService(AudioManager::class.java)?.setStreamVolume(stream, savedVolume, 0)
        } catch (_: Exception) {
        }
        savedVolume = -1
    }

    private var vibrator: android.os.Vibrator? = null

    /** Repeating vibration while the alarm lasts, also in silent mode. */
    @Suppress("DEPRECATION")
    private fun vibrate(context: Context) {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31)
                context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
            else context.getSystemService(android.os.Vibrator::class.java)
            if (v == null || !v.hasVibrator()) return
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0), attrs)
            vibrator = v
        } catch (e: Exception) {
            AppLog.e("rezgés", e)
        }
    }

    private fun stopSoundNow() {
        main.removeCallbacks(stopRunnable)
        vibrator?.let { try { it.cancel() } catch (_: Exception) {} }
        vibrator = null
        player?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        player = null
        alarmRingtone?.let { try { it.stop() } catch (_: Exception) {} }
        alarmRingtone = null
        playing?.stop()
        soundContext?.let { restoreVolume(it) }
    }

    /** Silence a sounding alarm (notification button, swiping it away, or opening the app). */
    fun silence() {
        main.post { if (player != null || alarmRingtone != null || vibrator != null) { AppLog.i("Riasztás elnémítva"); stopSoundNow() } }
    }

    private var playing: Ringtone? = null

    /** Is a headset or Bluetooth audio device connected? */
    private fun headsetConnected(context: Context): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        val kinds = mutableSetOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        if (Build.VERSION.SDK_INT >= 31) { kinds += AudioDeviceInfo.TYPE_BLE_HEADSET; kinds += AudioDeviceInfo.TYPE_BLE_SPEAKER }
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in kinds }
    }

    /**
     * Android plays alarm sounds on the phone speaker. When headphones are connected,
     * also play the sound as media, which goes to the headphones.
     */
    private fun headphones(context: Context) {
        if (!Settings.get(context).headphoneAlarm || !headsetConnected(context)) return
        main.post {
            try {
                playing?.stop()
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val r = RingtoneManager.getRingtone(context, uri) ?: return@post
                r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                r.play()
                playing = r
                AppLog.i("Riasztás a fülhallgatóban is")
                main.postDelayed({ r.stop() }, 8_000)
            } catch (e: Exception) {
                AppLog.e("fülhallgatós riasztás", e)
            }
        }
    }

    @Synchronized
    fun clearLoss(context: Context) {
        if (lossShownAt != 0L) context.getSystemService(NotificationManager::class.java).cancel(LOSS_ID)
        lossShownAt = 0L
    }

    private fun silenceIntent(context: Context, snoozeMinutes: Int = 0): PendingIntent = PendingIntent.getBroadcast(
        context, 7 + snoozeMinutes, Intent(context, SilenceReceiver::class.java).setAction(ACTION_SILENCE)
            .putExtra(EXTRA_SNOOZE, snoozeMinutes),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun build(context: Context, title: String, text: String, snooze: Boolean = false): Notification =
        Notification.Builder(context, ALERT_CHANNEL)
            .addAction(Notification.Action.Builder(null, I18n.t.silence, silenceIntent(context)).build())
            .apply {
                if (snooze) {
                    addAction(Notification.Action.Builder(null, I18n.t.snoozeFor(15), silenceIntent(context, 15)).build())
                    addAction(Notification.Action.Builder(null, I18n.t.snoozeFor(30), silenceIntent(context, 30)).build())
                }
            }
            .setDeleteIntent(silenceIntent(context))
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
}
