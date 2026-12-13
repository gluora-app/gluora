package hu.eszter.wm

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Gluora színek
private val Bg = Color(0xFF0F1115)
private val Card = Color(0xFF181B21)
private val CardHigh = Color(0xFF22262D)
private val Line = Color(0xFF3A3F48)
private val TextC = Color(0xFFECEEF2)
private val Muted = Color(0xFF8C929E)
private val Accent = Color(0xFF5EC4A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    onPrimary = Bg,
                    background = Bg,
                    surface = Card,
                    onSurface = TextC,
                    onBackground = TextC
                )
            ) {
                WMScreen()
            }
        }
    }
}

@Composable
fun WMScreen(vm: WMViewModel = viewModel()) {
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.pickLogo(uri)
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        vm.pickImages(uris)
    }
    val imagesOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .safeDrawingPadding()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("WM", color = TextC, fontSize = 34.sp, fontWeight = FontWeight.Medium, letterSpacing = 4.sp)
                Spacer(Modifier.width(10.dp))
                Text("vízjel", color = Accent, fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(4.dp))

            // 1 — Logó
            StepCard(number = 1, title = "Logó") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        val l = vm.logo
                        if (l != null) {
                            Image(
                                l.asImageBitmap(), null,
                                Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Text("—", color = Muted)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    OutlineButton(
                        text = if (vm.logo == null) "Logó kiválasztása" else "Logó cseréje",
                        enabled = !vm.busy
                    ) { pickLogo.launch(imagesOnly) }
                }
            }

            // 2 — Képek
            StepCard(number = 2, title = "Képek") {
                if (vm.images.isNotEmpty()) {
                    Text("${vm.images.size} kép kiválasztva", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(vm.images) { Thumb(it) }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                OutlineButton(
                    text = if (vm.images.isEmpty()) "Képek kiválasztása" else "Másik képek",
                    enabled = !vm.busy
                ) { pickImages.launch(imagesOnly) }
            }

            // 3 — Méret
            StepCard(number = 3, title = "Méret és láthatóság") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A kép szélességének", color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("${vm.percent}%", color = TextC, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                }
                Slider(
                    value = vm.percent.toFloat(),
                    onValueChange = { vm.changePercent(it.roundToInt()) },
                    valueRange = 5f..100f,
                    enabled = !vm.busy,
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = Accent,
                        inactiveTrackColor = Line
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Láthatóság", color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("${vm.opacity}%", color = TextC, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                }
                Slider(
                    value = vm.opacity.toFloat(),
                    onValueChange = { vm.changeOpacity(it.roundToInt()) },
                    valueRange = 10f..100f,
                    enabled = !vm.busy,
                    colors = SliderDefaults.colors(
                        thumbColor = Accent,
                        activeTrackColor = Accent,
                        inactiveTrackColor = Line
                    )
                )
                val p = vm.preview
                if (p != null) {
                    Spacer(Modifier.height(6.dp))
                    Image(
                        p.asImageBitmap(), "Előnézet",
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                    Text("Előnézet: az első kép", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }

            vm.error?.let { Text(it, color = Color(0xFFF06E6E), fontSize = 14.sp) }
        }

        // Alsó gomb / állapot
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Bg)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            when (val s = vm.state) {
                is RunState.Running -> {
                    Text("Készül: ${s.done} / ${s.total}", color = TextC, fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total == 0) 0f else s.done.toFloat() / s.total },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = Accent,
                        trackColor = Line
                    )
                }
                is RunState.Finished -> {
                    Text(
                        "Kész! ${s.saved} kép a Galériában (Képek / WM)" +
                            if (s.failed > 0) " · ${s.failed} nem sikerült" else "",
                        color = TextC, fontSize = 15.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    MainButton("Újabb képek", enabled = true) { vm.reset() }
                }
                RunState.Idle -> {
                    val ready = vm.logo != null && vm.images.isNotEmpty()
                    MainButton(
                        text = if (vm.images.isEmpty()) "Vízjelezés" else "Vízjelezés (${vm.images.size} kép)",
                        enabled = ready
                    ) { vm.run() }
                }
            }
        }
    }
}

@Composable
private fun StepCard(number: Int, title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Card)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Accent),
                contentAlignment = Alignment.Center
            ) {
                Text("$number", color = Bg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, color = TextC, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun OutlineButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (enabled) Accent else Line, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Text(text, color = if (enabled) Accent else Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MainButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = Bg,
            disabledContainerColor = Line,
            disabledContentColor = Muted
        )
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Thumb(uri: Uri) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(uri, Size(240, 240), null).asImageBitmap()
            } catch (e: Exception) {
                try {
                    Watermark.decode(context.contentResolver, uri, maxSide = 240).asImageBitmap()
                } catch (e2: Exception) {
                    null
                }
            }
        }
    }
    Box(
        Modifier
            .size(64.dp)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(CardHigh)
    ) {
        bmp?.let {
            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
