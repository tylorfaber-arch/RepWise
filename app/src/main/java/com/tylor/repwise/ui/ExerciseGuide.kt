package com.tylor.repwise.ui

import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.tylor.repwise.core.Exercise
import com.tylor.repwise.core.ExerciseLibrary
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun DemoTile(ex: Exercise, modifier: Modifier = Modifier) {
    var open by rememberSaveable(ex.id) { mutableStateOf(false) }
    val assets = LocalContext.current.assets
    val poster = remember(ex.id) {
        assets.open("posters/${ex.id}.jpg").use { BitmapFactory.decodeStream(it).asImageBitmap() }
    }
    Box(modifier.clip(MaterialTheme.shapes.small).background(Color.Black)
        .clickable(onClickLabel = "Watch demo") { open = true }, contentAlignment = Alignment.Center) {
        Image(poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Icon(Icons.Default.PlayCircle, "Watch ${ex.name}", Modifier.size(30.dp), tint = Color.White)
    }
    if (open) Guide(ex) { open = false }
}

@Composable
internal fun ExerciseTitle(ex: Exercise) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DemoTile(ex, Modifier.size(96.dp, 64.dp))
        Column(Modifier.weight(1f)) {
            Text(ex.name, style = MaterialTheme.typography.titleMedium)
            Text("${ex.primary.name.pretty()} · ${ex.equipment.name.pretty()}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun DemoLibrary(close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = ExerciseLibrary.all.filter {
        "${it.name} ${it.primary} ${it.equipment}".contains(query.trim(), true)
    }.sortedBy { it.name }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Exercise demos", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text("Done") }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Exercise, muscle or equipment") })
                Text("${results.size} exercises · Tap a preview to play", style = MaterialTheme.typography.labelLarge)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(results, key = { it.id }) { ex -> Panel { ExerciseTitle(ex) } }
                }
            }
        }
    }
}

@Composable
private fun Guide(ex: Exercise, close: () -> Unit) {
    val assets = LocalContext.current.assets
    val info = remember(ex.id) {
        assets.open("guides.json").bufferedReader().use { JSONObject(it.readText()).getJSONObject(ex.id) }
    }
    var credit by remember { mutableStateOf(false) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ex.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text("Done") }
                }
                DemoPlayer(ex.id)
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${ex.primary.name.pretty()} · ${ex.equipment.name.pretty()}", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium)
                    val cues = info.getJSONArray("cues")
                    repeat(cues.length()) { i ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("0${i + 1}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                            Text(cues.getString(i))
                        }
                    }
                    TextButton({ credit = !credit }) { Text(if (credit) "Hide credits" else "Video credits") }
                    if (credit) SelectionContainer { Text(info.getString("credit"), style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
internal fun DemoPlayer(id: String) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var playing by rememberSaveable { mutableStateOf(true) }
    var slow by rememberSaveable { mutableStateOf(false) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(1) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var failed by remember { mutableStateOf(false) }
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(player, playing, slow, foreground) {
        val mp = player ?: return@LaunchedEffect
        if (playing && foreground) {
            mp.playbackParams = mp.playbackParams.setSpeed(if (slow) .5f else 1f)
            mp.start()
            while (true) {
                delay(150)
                if (player !== mp) break
                position = mp.currentPosition
            }
        } else mp.pause()
    }
    Column(Modifier.background(Pine)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
            if (failed) Text("Video unavailable", color = Color.White)
            else if (foreground) AndroidView(factory = { context ->
                VideoView(context).apply {
                    setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE)
                    setOnErrorListener { _, _, _ -> player = null; failed = true; true }
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        duration = mp.duration.coerceAtLeast(1)
                        mp.seekTo(position)
                        player = mp
                    }
                    setVideoURI(Uri.parse("android.resource://${context.packageName}/${demoFiles.getValue(id)}"))
                }
            }, modifier = Modifier.fillMaxSize(), onRelease = {
                player = null
                it.stopPlayback()
            })
        }
        LinearProgressIndicator({ (position.toFloat() / duration).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(),
            color = Lime, trackColor = Mist.copy(alpha = .25f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton({ playing = !playing }) { Text(if (playing) "Pause" else "Play", color = Lime) }
            TextButton({ player?.seekTo(0); position = 0; playing = true }) { Text("Replay", color = Lime) }
            TextButton({ slow = !slow }) { Text(if (slow) "Speed · 0.5×" else "Speed · 1×", color = Lime) }
        }
    }
}
