package hu.gluko.teszt

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-app log: kept in memory, appended to a file, shown on screen. */
object AppLog {
    private const val TAG = "Gluora"
    private const val MAX_LINES = 400
    private val lines = ArrayDeque<String>()
    private val listeners = mutableListOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    private var file: File? = null

    fun init(context: Context) {
        val f = File(context.filesDir, "naplo.txt")
        if (f.length() > 2_000_000) f.delete()
        file = f
    }

    @Synchronized
    fun i(message: String) {
        val line = "${fmt.format(Date())}  $message"
        Log.i(TAG, message)
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        try {
            file?.appendText(line + "\n")
        } catch (_: Exception) {
        }
        main.post { listeners.toList().forEach { it() } }
    }

    fun e(message: String, error: Throwable? = null) =
        i("HIBA: $message" + (error?.let { " – ${it.javaClass.simpleName}: ${it.message}" } ?: ""))

    @Synchronized
    fun text(): String = lines.joinToString("\n")

    fun fullText(): String = try {
        file?.readText()?.takeLast(60_000) ?: text()
    } catch (_: Exception) {
        text()
    }

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
}

fun ByteArray.hex(): String = joinToString("") { "%02X".format(it.toInt() and 0xff) }
fun String.unhex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
