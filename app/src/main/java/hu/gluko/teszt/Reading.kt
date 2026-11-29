package hu.gluko.teszt

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

data class HistoryPoint(val minute: Int, val mgdl: Int, val quality: Int)

/** One processed result from the native core (NFC scan or BLE frame). */
class Reading(
    val ok: Boolean,
    val mgdl: Int,
    val quality: Int,
    val minute: Int,
    val trend: Int,
    val rateHundredths: Int,
    val rateQuality: Int,
    val phase: Int,
    val ageMinutes: Int,
    val start: Int,
    val history: List<HistoryPoint>,
    /** Sensor minute the trend values are counted from, and the minute-by-minute values (minute, mg/dL). */
    val trendMinute: Int,
    val minuteValues: List<Pair<Int, Int>>,
    /** 15 minute history of this read (minute, mg/dL): up to 8 hours after an NFC scan. */
    val quarterValues: List<Pair<Int, Int>>,
    val state: ByteArray?,
    val timeMillis: Long,
) {
    val valid: Boolean get() = ok && quality == 0 && mgdl in 39..501
    val mmol: Double get() = mgdl / 18.0182
    val rate: Float? get() = if (rateQuality == 0) rateHundredths / 100f else null

    fun mmolText(): String = I18n.num1(mmol)

    fun arrow(): String = when (trend) {
        1 -> "↓"
        2 -> "↘"
        3 -> "→"
        4 -> "↗"
        5 -> "↑"
        else -> "·"
    }

    fun describe(): String =
        if (valid) "${mmolText()} mmol/L ${arrow()} ($mgdl mg/dL, perc=$minute, trend=$trend, ráta=${rate ?: "-"})"
        else "érvénytelen érték (ok=$ok, mg/dL=$mgdl, minőség=$quality, fázis=$phase)"

    companion object {
        private const val HEADER_INTS = 12

        fun parse(bytes: ByteArray?): Reading? {
            if (bytes == null || bytes.size < HEADER_INTS * 4) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val h = IntArray(HEADER_INTS) { b.int }
            val n = h[11]
            val history = ArrayList<HistoryPoint>()
            if (h[0] == 1 && n in 0..64 && b.remaining() >= n * 12) {
                repeat(n) { history.add(HistoryPoint(b.int, b.int, b.int)) }
            }
            var trendMinute = 0
            val minuteValues = ArrayList<Pair<Int, Int>>()
            if (h[0] == 1 && b.remaining() >= 8) {
                trendMinute = b.int
                val m = b.int
                if (m in 0..16 && b.remaining() >= m * 8) repeat(m) { minuteValues.add(b.int to b.int) }
            }
            val quarterValues = ArrayList<Pair<Int, Int>>()
            if (h[0] == 1 && b.remaining() >= 4) {
                val k = b.int
                if (k in 0..32 && b.remaining() >= k * 8) repeat(k) { quarterValues.add(b.int to b.int) }
            }
            val state = if (h[0] == 1 && b.remaining() > 0) ByteArray(b.remaining()).also { b.get(it) } else null
            return Reading(
                ok = h[0] == 1, mgdl = h[1], quality = h[2], minute = h[3], trend = h[4],
                rateHundredths = h[5], rateQuality = h[6], phase = h[8], ageMinutes = h[9],
                start = h[10], history = history, trendMinute = trendMinute, minuteValues = minuteValues, quarterValues = quarterValues,
                state = state, timeMillis = System.currentTimeMillis(),
            )
        }
    }
}
