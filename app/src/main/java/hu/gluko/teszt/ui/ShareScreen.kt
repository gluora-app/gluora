package hu.gluko.teszt.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import hu.gluko.teszt.Followed
import hu.gluko.teszt.Follower
import hu.gluko.teszt.I18n
import hu.gluko.teszt.x

/** A followed person as shown in the list. */
class FollowRow(val person: Followed, val status: String)

class ShareState(
    val name: String,
    val followers: List<Follower>,
    val following: List<FollowRow>,
    val followAlarms: Boolean,
    val busy: Boolean,
    /** Follower whose QR code is open, with the code. */
    val qr: Pair<Follower, Bitmap>?,
    /** Show "people following me" (own sensor) and "people I follow" by the chosen usage. */
    val showOwn: Boolean = true,
    val showFollow: Boolean = true,
)

class ShareActions(
    val back: () -> Unit,
    val setName: (String) -> Unit,
    val addFollower: (String) -> Unit,
    val showQr: (Follower) -> Unit,
    val closeQr: () -> Unit,
    val sendLink: (Follower) -> Unit,
    val removeFollower: (Follower) -> Unit,
    val scan: () -> Unit,
    val paste: () -> Unit,
    val removeFollow: (Followed) -> Unit,
    val setFollowAlarms: (Boolean) -> Unit,
    val support: () -> Unit,
    val alarmsOf: (Followed) -> Unit = {},
)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Palette.Text, unfocusedTextColor = Palette.Text,
    focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Dim,
    focusedLabelColor = Palette.Accent, unfocusedLabelColor = Palette.Dim, cursorColor = Palette.Accent,
)

@Composable
fun ShareScreen(s: ShareState, a: ShareActions) {
    val x = I18n.x
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Follower?>(null) }
    var unfollowing by remember { mutableStateOf<Followed?>(null) }
    var name by remember { mutableStateOf(s.name) }

    Column(
        Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopBar(x.shareTitle, a.back)

        if (s.showOwn) {
        // ---- people following me
        Section(x.freeFollow)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(x.shareIntro, style = MaterialTheme.typography.bodyMedium)
                Text(x.privacy, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name, onValueChange = { name = it; a.setName(it) }, singleLine = true,
                    label = { Text(x.yourName) }, colors = fieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { adding = true }, enabled = !s.busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.Background)
                ) { Text(if (s.busy) x.creating else x.addFollower) }
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(x.followersTitle, style = MaterialTheme.typography.titleMedium)
                if (s.followers.isEmpty()) Text(x.noFollowers, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                s.followers.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { a.showQr(f) }) { Text(x.showQr, color = Palette.Accent) }
                        TextButton(onClick = { removing = f }) { Text(x.remove, color = Palette.Low) }
                    }
                }
            }
        }

        }

        if (s.showFollow) {
        // ---- people I follow
        Section(x.iFollow)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.following.isEmpty()) Text(x.noFollowing, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                s.following.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.person.name, style = MaterialTheme.typography.bodyLarge)
                            Text(r.status, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(onClick = { a.alarmsOf(r.person) }) { Text(I18n.t.secAlarms, color = Palette.Accent) }
                        TextButton(onClick = { unfollowing = r.person }) { Text(x.remove, color = Palette.Low) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = a.scan, modifier = Modifier.weight(1f)) { Text(x.scanCode, color = Palette.Text) }
                    OutlinedButton(onClick = a.paste, modifier = Modifier.weight(1f)) { Text(x.pasteCode, color = Palette.Text) }
                }
                SwitchRow(x.followAlarms, s.followAlarms, a.setFollowAlarms)
                Text(x.followAlarmsText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }

        }

        Spacer(Modifier.height(12.dp))
    }

    if (adding) {
        var who by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        // Cursor in the field and keyboard up at once, so it is clear where to type.
        LaunchedEffect(Unit) { delay(150); try { focus.requestFocus() } catch (_: Exception) {} }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(x.addFollower) },
            text = {
                OutlinedTextField(value = who, onValueChange = { who = it }, singleLine = true,
                    label = { Text(x.followerName) }, colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus))
            },
            confirmButton = {
                TextButton(onClick = { adding = false; a.addFollower(who) }, enabled = who.isNotBlank()) { Text(x.showQr, color = Palette.Accent) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(I18n.t.cancel, color = Palette.Text) } },
            containerColor = Palette.SurfaceHigh,
        )
    }

    s.qr?.let { (f, bmp) ->
        AlertDialog(
            onDismissRequest = a.closeQr,
            title = { Text(x.qrTitle(f.name)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // White frame: scanners need light around the code, also in dark mode.
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
                        Image(bmp.asImageBitmap(), contentDescription = x.showQr, modifier = Modifier.fillMaxSize(),
                            filterQuality = FilterQuality.None)
                    }
                    Text(x.qrHint, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            },
            confirmButton = { TextButton(onClick = { a.sendLink(f) }) { Text(x.sendLink, color = Palette.Accent) } },
            dismissButton = { TextButton(onClick = a.closeQr) { Text(x.close, color = Palette.Text) } },
            containerColor = Palette.SurfaceHigh,
        )
    }

    removing?.let { f ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(x.removeFollowerQ(f.name)) },
            text = { Text(x.removeFollowerText) },
            confirmButton = { TextButton(onClick = { a.removeFollower(f); removing = null }) { Text(x.remove, color = Palette.Low) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(I18n.t.cancel, color = Palette.Text) } },
            containerColor = Palette.SurfaceHigh,
        )
    }

    unfollowing?.let { p ->
        AlertDialog(
            onDismissRequest = { unfollowing = null },
            title = { Text(x.removeFollowQ(p.name)) },
            confirmButton = { TextButton(onClick = { a.removeFollow(p); unfollowing = null }) { Text(x.remove, color = Palette.Low) } },
            dismissButton = { TextButton(onClick = { unfollowing = null }) { Text(I18n.t.cancel, color = Palette.Text) } },
            containerColor = Palette.SurfaceHigh,
        )
    }
}

/** A quiet "support development" card, at the bottom of the settings and sharing screens. */
@Composable
internal fun SupportCard(onClick: () -> Unit) {
    val x = I18n.x
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(x.support, style = MaterialTheme.typography.titleMedium)
            Text(x.supportText, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text("♥  " + x.support, color = Palette.Text) }
        }
    }
}

/** First start: how the app will be used. Cannot be skipped; changeable later in the settings. */
@Composable
fun ModeChooser(onPick: (Int) -> Unit) {
    val x = I18n.x
    AlertDialog(
        onDismissRequest = {},
        title = { Text(x.modeQuestion) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                x.modeNames.forEachIndexed { i, label ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Surface)
                            .clickable { onPick(i + 1) }.padding(14.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        Text(x.modeTexts[i], color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(x.modeLater, color = Palette.Dim, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {},
        containerColor = Palette.SurfaceHigh,
    )
}

/** One quiet line at the top of the settings: heart, short text, tap to support. */
@Composable
internal fun SupportRow(onClick: () -> Unit) {
    val x = I18n.x
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.Surface)
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("♥", color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(x.support, style = MaterialTheme.typography.bodyLarge)
            Text(x.supportShort, color = Palette.Dim, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", color = Palette.Dim, style = MaterialTheme.typography.titleLarge)
    }
}

/** First start: the app is not a medical device. Must be accepted once. */
@Composable
fun NoticeDialog(onPrivacy: () -> Unit, onOk: () -> Unit) {
    val x = I18n.x
    AlertDialog(
        onDismissRequest = {},
        title = { Text(x.noticeTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(x.noticeText, style = MaterialTheme.typography.bodyMedium)
                Text(x.privacyPolicy, color = Palette.Accent, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable { onPrivacy() })
            }
        },
        confirmButton = { TextButton(onClick = onOk) { Text(x.noticeOk, color = Palette.Accent) } },
        containerColor = Palette.SurfaceHigh,
    )
}
