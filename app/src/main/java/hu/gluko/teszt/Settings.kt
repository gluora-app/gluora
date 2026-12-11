package hu.gluko.teszt

import android.content.Context
import android.content.SharedPreferences

/**
 * User settings. All glucose limits are in mmol/L.
 * The main instance holds everything; a followed person's instance ([forPerson]) only uses the alarm limits.
 */
class Settings private constructor(context: Context, file: String = "beallitasok", main: Boolean = true) {
    private val p: SharedPreferences = context.getSharedPreferences(file, Context.MODE_PRIVATE)

    init {
        if (main) I18n.apply(p.getInt("language", 0))
    }

    /** How the app is used: 0 = not asked yet, 1 = own sensor, 2 = only following, 3 = both. */
    var mode: Int
        get() = p.getInt("mode", 0)
        set(v) = p.edit().putInt("mode", v).apply()
    val usesSensor: Boolean get() = mode != 2

    /** The medical notice was accepted (first start). */
    var noticeOk: Boolean
        get() = p.getBoolean("noticeOk", false)
        set(v) = p.edit().putBoolean("noticeOk", v).apply()
    val usesFollow: Boolean get() = mode == 2 || mode == 3

    var low: Double
        get() = p.getFloat("low", 3.9f).toDouble()
        set(v) = p.edit().putFloat("low", v.toFloat()).apply()
    var high: Double
        get() = p.getFloat("high", 13.9f).toDouble()
        set(v) = p.edit().putFloat("high", v.toFloat()).apply()

    /** Target range drawn on the chart. */
    var targetLow: Double
        get() = p.getFloat("tlow", 3.9f).toDouble()
        set(v) = p.edit().putFloat("tlow", v.toFloat()).apply()
    var targetHigh: Double
        get() = p.getFloat("thigh", 10.0f).toDouble()
        set(v) = p.edit().putFloat("thigh", v.toFloat()).apply()

    var lowAlarm: Boolean
        get() = p.getBoolean("lowOn", true)
        set(v) = p.edit().putBoolean("lowOn", v).apply()
    var highAlarm: Boolean
        get() = p.getBoolean("highOn", true)
        set(v) = p.edit().putBoolean("highOn", v).apply()
    var lossAlarm: Boolean
        get() = p.getBoolean("lossOn", true)
        set(v) = p.edit().putBoolean("lossOn", v).apply()

    /** Minutes without data before the signal loss alarm. */
    var lossMinutes: Int
        get() = p.getInt("lossMin", 20)
        set(v) = p.edit().putInt("lossMin", v).apply()

    /** Minutes before the same alarm sounds again while the condition lasts. */
    var repeatMinutes: Int
        get() = p.getInt("repeatMin", 15)
        set(v) = p.edit().putInt("repeatMin", v).apply()

    /** Show the current value in the permanent notification (status bar and lock screen). */
    var liveNotification: Boolean
        get() = p.getBoolean("liveNotif", false)
        set(v) = p.edit().putBoolean("liveNotif", v).apply()

    // ---- extra alarms, all off by default ----
    var urgentLowOn: Boolean
        get() = p.getBoolean("urgentOn", false)
        set(v) = p.edit().putBoolean("urgentOn", v).apply()
    var urgentLow: Double
        get() = p.getFloat("urgentLow", 3.0f).toDouble()
        set(v) = p.edit().putFloat("urgentLow", v.toFloat()).apply()

    var predictOn: Boolean
        get() = p.getBoolean("predictOn", false)
        set(v) = p.edit().putBoolean("predictOn", v).apply()
    /** How far ahead the predictive low alarm looks, in minutes. */
    var predictMinutes: Int
        get() = p.getInt("predictMin", 20)
        set(v) = p.edit().putInt("predictMin", v).apply()

    /** Show 15 / 30 minute snooze buttons on alarm notifications. */
    var snoozeButtons: Boolean
        get() = p.getBoolean("snoozeOn", false)
        set(v) = p.edit().putBoolean("snoozeOn", v).apply()
    /** Alarms (except urgent low) are quiet until this time. */
    var snoozeUntil: Long
        get() = p.getLong("snoozeUntil", 0L)
        set(v) = p.edit().putLong("snoozeUntil", v).apply()

    var nightOn: Boolean
        get() = p.getBoolean("nightOn", false)
        set(v) = p.edit().putBoolean("nightOn", v).apply()
    /** Night period, minutes after midnight. */
    var nightStart: Int
        get() = p.getInt("nightStart", 22 * 60)
        set(v) = p.edit().putInt("nightStart", v).apply()
    var nightEnd: Int
        get() = p.getInt("nightEnd", 7 * 60)
        set(v) = p.edit().putInt("nightEnd", v).apply()
    var nightLow: Double
        get() = p.getFloat("nightLow", 3.9f).toDouble()
        set(v) = p.edit().putFloat("nightLow", v.toFloat()).apply()
    var nightHigh: Double
        get() = p.getFloat("nightHigh", 15.0f).toDouble()
        set(v) = p.edit().putFloat("nightHigh", v.toFloat()).apply()

    /** Is [time] inside the night period (which may run over midnight)? */
    fun isNight(time: Long = System.currentTimeMillis()): Boolean {
        if (!nightOn) return false
        val c = java.util.Calendar.getInstance().apply { timeInMillis = time }
        val m = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        val a = nightStart
        val b = nightEnd
        return if (a <= b) m in a until b else m >= a || m < b
    }

    /** Low and high limits in effect now (night ones during the night period). */
    fun effectiveLow(time: Long = System.currentTimeMillis()) = if (isNight(time)) nightLow else low
    fun effectiveHigh(time: Long = System.currentTimeMillis()) = if (isNight(time)) nightHigh else high

    /** Send the current value to a connected watch as a regular notification (0 = off, else every N minutes). */
    var watchMinutes: Int
        get() = p.getInt("watchMin", 0)
        set(v) = p.edit().putInt("watchMin", v).apply()

    /** Raise the alarm volume to the maximum while an alarm sounds. */
    var loudAlarm: Boolean
        get() = p.getBoolean("loudAlarm", true)
        set(v) = p.edit().putBoolean("loudAlarm", v).apply()

    /** Play alarms as an alarm clock (alarm stream), so they also sound in silent and Do Not Disturb mode. */
    var overrideSilent: Boolean
        get() = p.getBoolean("overrideSilent", false)
        set(v) = p.edit().putBoolean("overrideSilent", v).apply()

    /** Alarms only vibrate (repeatedly), without sound; other sounds on the phone keep playing. */
    var vibrateOnly: Boolean
        get() = p.getBoolean("vibrateOnly", false)
        set(v) = p.edit().putBoolean("vibrateOnly", v).apply()

    /** Name shown to followers. */
    var shareName: String
        get() = p.getString("shareName", "") ?: ""
        set(v) = p.edit().putString("shareName", v).apply()

    /** Alarms on this phone for the people it follows. */
    var followAlarms: Boolean
        get() = p.getBoolean("followAlarms", true)
        set(v) = p.edit().putBoolean("followAlarms", v).apply()

    /** How long an alarm sound plays unless silenced, in seconds. */
    var alarmSeconds: Int
        get() = p.getInt("alarmSeconds", 60)
        set(v) = p.edit().putInt("alarmSeconds", v).apply()

    /** Chosen alarm sound, or null for the phone's default alarm sound. */
    var alarmUri: String?
        get() = p.getString("alarmUri", null)
        set(v) = p.edit().putString("alarmUri", v).apply()

    /** Also play alarms in connected headphones. */
    var headphoneAlarm: Boolean
        get() = p.getBoolean("headphone", true)
        set(v) = p.edit().putBoolean("headphone", v).apply()

    /** 0 = follow the phone, 1 = light, 2 = dark. */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()

    /** 0 = phone language, 1 = Magyar, 2 = English, 3 = Deutsch, 4 = Čeština (Lang order). */
    var language: Int
        get() = p.getInt("language", 0)
        set(v) { p.edit().putInt("language", v).apply(); I18n.apply(v) }

    /** Take over the sensor's Bluetooth automatically at a scan when needed. */
    var autoTakeOver: Boolean
        get() = p.getBoolean("autoTakeOver", true)
        set(v) = p.edit().putBoolean("autoTakeOver", v).apply()

    // ---------------- optional modules (switching one off hides it, its data stays) ----------------

    var stepsOn: Boolean
        get() = p.getBoolean("stepsOn", true)
        set(v) = p.edit().putBoolean("stepsOn", v).apply()
    var weightOn: Boolean
        get() = p.getBoolean("weightOn", true)
        set(v) = p.edit().putBoolean("weightOn", v).apply()
    var bpOn: Boolean
        get() = p.getBoolean("bpOn", true)
        set(v) = p.edit().putBoolean("bpOn", v).apply()
    /** Daily step minimum. */
    var stepGoal: Int
        get() = p.getInt("stepGoal", 6000)
        set(v) = p.edit().putInt("stepGoal", v).apply()
    /** Height for the BMI, 0 = not given yet. */
    var heightCm: Int
        get() = p.getInt("heightCm", 0)
        set(v) = p.edit().putInt("heightCm", v).apply()
    /** Time span of the weight and blood pressure charts in days (0 = all). */
    var measureDays: Int
        get() = p.getInt("measureDays", 90)
        set(v) = p.edit().putInt("measureDays", v).apply()

    var chartHours: Int
        get() = p.getInt("chartHours", 6)
        set(v) = p.edit().putInt("chartHours", v).apply()

    companion object {
        /** Keys that are set per person (the rest belongs to the phone). */
        private val PERSON_KEYS = listOf("low", "high", "tlow", "thigh", "lowOn", "highOn", "lossOn", "lossMin", "repeatMin",
            "urgentOn", "urgentLow", "nightOn", "nightStart", "nightEnd", "nightLow", "nightHigh")
        private val people = HashMap<String, Settings>()

        /** Alarm limits for a followed person; the first time they start as a copy of this phone's own. */
        fun forPerson(context: Context, channel: String): Settings = synchronized(people) {
            people.getOrPut(channel) {
                val app = context.applicationContext
                val file = "riasztas_$channel"
                val target = app.getSharedPreferences(file, Context.MODE_PRIVATE)
                if (!target.getBoolean("created", false)) {
                    val src = app.getSharedPreferences("beallitasok", Context.MODE_PRIVATE).all
                    val e = target.edit()
                    for (k in PERSON_KEYS) when (val v = src[k]) {
                        is Float -> e.putFloat(k, v); is Int -> e.putInt(k, v); is Boolean -> e.putBoolean(k, v)
                    }
                    e.putBoolean("created", true).apply()
                }
                Settings(app, file, main = false)
            }
        }

        @Volatile private var instance: Settings? = null
        fun get(context: Context): Settings =
            instance ?: synchronized(this) { instance ?: Settings(context.applicationContext).also { instance = it } }
    }
}
