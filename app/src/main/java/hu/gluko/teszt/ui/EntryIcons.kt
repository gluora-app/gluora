package hu.gluko.teszt.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import hu.gluko.teszt.EntryType

/** Simple line icons for the entry types, drawn on a 24×24 grid. */
object EntryIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White), strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block
            )
        }.build()

    /** Note: a sheet of paper with lines. */
    val Note = icon("note") {
        moveTo(7f, 3.5f); lineTo(14f, 3.5f); lineTo(18f, 7.5f); lineTo(18f, 20.5f); lineTo(7f, 20.5f); close()
        moveTo(14f, 3.5f); lineTo(14f, 7.5f); lineTo(18f, 7.5f)
        moveTo(9.5f, 12f); lineTo(15.5f, 12f)
        moveTo(9.5f, 15.5f); lineTo(15.5f, 15.5f)
    }

    /** Sport: a dumbbell. */
    val Sport = icon("sport") {
        moveTo(8f, 12f); lineTo(16f, 12f)
        moveTo(8f, 7f); lineTo(8f, 17f)
        moveTo(5f, 9f); lineTo(5f, 15f)
        moveTo(16f, 7f); lineTo(16f, 17f)
        moveTo(19f, 9f); lineTo(19f, 15f)
        moveTo(2.5f, 12f); lineTo(5f, 12f)
        moveTo(19f, 12f); lineTo(21.5f, 12f)
    }

    /** Carbs: a slice of bread. */
    val Carbs = icon("carbs") {
        moveTo(6.5f, 11f)
        curveTo(3.5f, 10.5f, 3.5f, 5f, 8f, 5f)
        lineTo(16f, 5f)
        curveTo(20.5f, 5f, 20.5f, 10.5f, 17.5f, 11f)
        lineTo(17.5f, 19.5f)
        lineTo(6.5f, 19.5f)
        close()
    }

    /** Blood glucose: a drop. */
    val Glucose = icon("glucose") {
        moveTo(12f, 3f)
        curveTo(12f, 3f, 5.5f, 10.2f, 5.5f, 14.5f)
        curveTo(5.5f, 18.2f, 8.4f, 21f, 12f, 21f)
        curveTo(15.6f, 21f, 18.5f, 18.2f, 18.5f, 14.5f)
        curveTo(18.5f, 10.2f, 12f, 3f, 12f, 3f)
        close()
    }

    /** Insulin: a syringe. */
    val Insulin = icon("insulin") {
        moveTo(14f, 4f); lineTo(20f, 10f)          // plunger flange
        moveTo(17f, 7f); lineTo(21f, 3f)           // plunger
        moveTo(16f, 6f); lineTo(7f, 15f); lineTo(9f, 17f); lineTo(18f, 8f) // barrel
        moveTo(7f, 15f); lineTo(9f, 17f)
        moveTo(8f, 16f); lineTo(3.5f, 20.5f)       // needle
        moveTo(11f, 11f); lineTo(12.5f, 12.5f)     // scale marks
        moveTo(13f, 9f); lineTo(14.5f, 10.5f)
    }

    /** Alarm: a bell. */
    val Alarm = icon("alarm") {
        moveTo(6f, 16.5f)
        lineTo(6f, 11f)
        curveTo(6f, 7.5f, 8.5f, 5f, 12f, 5f)
        curveTo(15.5f, 5f, 18f, 7.5f, 18f, 11f)
        lineTo(18f, 16.5f)
        lineTo(19.5f, 18f)
        lineTo(4.5f, 18f)
        close()
        moveTo(10f, 20.5f); lineTo(14f, 20.5f)
        moveTo(12f, 3f); lineTo(12f, 5f)
    }

    fun of(t: EntryType): ImageVector = when (t) {
        EntryType.ALARM -> Alarm
        EntryType.NOTE -> Note
        EntryType.SPORT -> Sport
        EntryType.CARBS -> Carbs
        EntryType.GLUCOSE -> Glucose
        EntryType.INSULIN -> Insulin
    }

    fun color(t: EntryType): Color {
        val dark = Palette.current.dark
        return when (t) {
            EntryType.NOTE -> if (dark) Color(0xFFB39DDB) else Color(0xFF7E57C2)
            EntryType.SPORT -> if (dark) Color(0xFF7BD389) else Color(0xFF2E9A4A)
            EntryType.CARBS -> if (dark) Color(0xFFF0A45A) else Color(0xFFD9761E)
            EntryType.GLUCOSE -> Palette.Text
            EntryType.INSULIN -> if (dark) Color(0xFF6FA8F5) else Color(0xFF2F6FD0)
            EntryType.ALARM -> Palette.Low
        }
    }
}
