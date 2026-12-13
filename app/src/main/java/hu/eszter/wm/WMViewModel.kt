package hu.eszter.wm

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface RunState {
    data object Idle : RunState
    data class Running(val done: Int, val total: Int) : RunState
    data class Finished(val saved: Int, val failed: Int) : RunState
}

class WMViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("wm", Context.MODE_PRIVATE)
    private val logoFile = File(app.filesDir, "logo.png")

    var logo by mutableStateOf<Bitmap?>(null)
        private set
    var images by mutableStateOf<List<Uri>>(emptyList())
        private set
    var percent by mutableIntStateOf(prefs.getInt("percent", 25))
        private set
    var opacity by mutableIntStateOf(prefs.getInt("opacity", 40))
        private set
    var preview by mutableStateOf<Bitmap?>(null)
        private set
    var state by mutableStateOf<RunState>(RunState.Idle)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var previewBase: Bitmap? = null
    private var previewJob: Job? = null

    init {
        // Az előzőleg kiválasztott logó megmarad
        viewModelScope.launch {
            logo = withContext(Dispatchers.IO) {
                if (logoFile.exists()) BitmapFactory.decodeFile(logoFile.absolutePath) else null
            }
        }
    }

    val busy: Boolean get() = state is RunState.Running

    fun pickLogo(uri: Uri) {
        viewModelScope.launch {
            try {
                val tinted = withContext(Dispatchers.Default) {
                    val raw = Watermark.decode(getApplication<Application>().contentResolver, uri, maxSide = 2400)
                    val t = Watermark.tintLogo(raw)
                    logoFile.outputStream().use { t.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    t
                }
                logo = tinted
                error = null
                rebuildPreview(immediate = true)
            } catch (e: Exception) {
                error = "A logót nem sikerült megnyitni."
            }
        }
    }

    fun pickImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        images = uris
        state = RunState.Idle
        viewModelScope.launch {
            previewBase = try {
                withContext(Dispatchers.IO) {
                    Watermark.decode(getApplication<Application>().contentResolver, uris.first(), maxSide = 1600)
                }
            } catch (e: Exception) {
                null
            }
            rebuildPreview(immediate = true)
        }
    }

    fun changePercent(p: Int) {
        if (p == percent) return
        percent = p
        prefs.edit().putInt("percent", p).apply()
        rebuildPreview(immediate = false)
    }

    fun changeOpacity(o: Int) {
        if (o == opacity) return
        opacity = o
        prefs.edit().putInt("opacity", o).apply()
        rebuildPreview(immediate = false)
    }

    private fun rebuildPreview(immediate: Boolean) {
        previewJob?.cancel()
        val base = previewBase ?: run { preview = null; return }
        val l = logo
        val p = percent
        val o = opacity
        previewJob = viewModelScope.launch {
            if (!immediate) delay(30)
            val result = withContext(Dispatchers.Default) {
                val copy = base.copy(Bitmap.Config.ARGB_8888, true)
                if (l != null) Watermark.stamp(copy, l, p, o)
                copy
            }
            preview = result
        }
    }

    fun run() {
        val l = logo ?: return
        val list = images
        if (list.isEmpty() || busy) return
        val p = percent
        val o = opacity
        viewModelScope.launch {
            var saved = 0
            var failed = 0
            state = RunState.Running(0, list.size)
            for ((i, uri) in list.withIndex()) {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        Watermark.processAndSave(getApplication<Application>(), uri, l, p, o)
                        true
                    } catch (e: Throwable) {
                        false
                    }
                }
                if (ok) saved++ else failed++
                state = RunState.Running(i + 1, list.size)
            }
            state = RunState.Finished(saved, failed)
        }
    }

    fun reset() {
        images = emptyList()
        previewBase = null
        preview = null
        state = RunState.Idle
    }
}
