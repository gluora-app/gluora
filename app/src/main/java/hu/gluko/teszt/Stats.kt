package hu.gluko.teszt

import kotlin.math.sqrt

/**
 * Glucose statistics for a period, following the international consensus on CGM metrics:
 * time in five ranges, mean, GMI (estimated HbA1c) and coefficient of variation.
 *
 * Every value counts for the time until the next one (at most 15 minutes), so minute values
 * and 15 minute history values are weighted fairly against each other.
 */
class Stats(
    val days: Int,
    /** Share of time in each band, 0..1: <3.0, 3.0–3.8, 3.9–10.0, 10.1–13.9, >13.9 mmol/L. */
    val bands: DoubleArray,
    val meanMmol: Double,
    val sdMmol: Double,
    val coveredMinutes: Long,
    val totalMinutes: Long,
) {
    val cv: Double get() = if (meanMmol > 0) sdMmol / meanMmol * 100 else 0.0
    /** GMI in %: 3.31 + 0.02392 × mean glucose in mg/dL. */
    val gmiPercent: Double get() = 3.31 + 0.02392 * meanMmol * 18.0182
    /** GMI in mmol/mol: 12.71 + 4.70587 × mean glucose in mmol/L. */
    val gmiMmolMol: Double get() = 12.71 + 4.70587 * meanMmol
    val coverage: Double get() = if (totalMinutes > 0) coveredMinutes.toDouble() / totalMinutes else 0.0

    companion object {
        /** Band limits in mmol/L (consensus values, independent of the alarm settings). */
        val limits = doubleArrayOf(3.0, 3.9, 10.05, 13.95)

        private fun band(v: Double): Int = when {
            v < limits[0] -> 0
            v < limits[1] -> 1
            v < limits[2] -> 2
            v < limits[3] -> 3
            else -> 4
        }

        /** null if there is too little data (under one hour). */
        fun compute(all: List<Point>, days: Int, now: Long = System.currentTimeMillis()): Stats? =
            computeRange(all, now - days * 24 * 3600_000L, now, days)

        /** Statistics for the values between [from] and [to]. */
        fun computeRange(all: List<Point>, from: Long, to: Long, days: Int = 1): Stats? {
            val now = to
            val pts = all.filter { it.time in from..to }.sortedBy { it.time }
            if (pts.size < 2) return null
            val weight = DoubleArray(5)
            var total = 0.0
            var sum = 0.0
            var sumSq = 0.0
            for (i in pts.indices) {
                val next = if (i + 1 < pts.size) pts[i + 1].time else minOf(now, pts[i].time + 60_000L)
                val w = (minOf(next - pts[i].time, 15 * 60_000L)).coerceAtLeast(0L) / 60_000.0
                if (w <= 0.0) continue
                val v = pts[i].mmol
                weight[band(v)] += w
                total += w
                sum += v * w
                sumSq += v * v * w
            }
            if (total < 60.0) return null
            val mean = sum / total
            val variance = (sumSq / total - mean * mean).coerceAtLeast(0.0)
            return Stats(
                days = days,
                bands = DoubleArray(5) { weight[it] / total },
                meanMmol = mean,
                sdMmol = sqrt(variance),
                coveredMinutes = total.toLong(),
                totalMinutes = minOf(days * 24 * 60L, (now - pts.first().time) / 60_000L).coerceAtLeast(1L),
            )
        }
    }
}
