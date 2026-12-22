package com.tylor.repwise.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tylor.repwise.core.*
import com.tylor.repwise.data.SetLog
import kotlinx.coroutines.delay

@Composable
internal fun FollowAlong(modifier: Modifier, vm: AppViewModel, plan: List<PlannedExercise>, logs: List<SetLog>,
    us: UnitSystem, busy: Boolean, done: Int, total: Int, list: () -> Unit, finish: () -> Unit) {
    BackHandler(onBack = list)
    val view = LocalView.current
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    val counts = logs.groupingBy { it.exerciseId }.eachCount()
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    val next = plan.nextUnfinished(cursor, counts)
    val current = plan[next ?: plan.lastIndex]
    val id = current.exercise.id
    val timed = id == "plank"
    val count = counts[id] ?: 0
    val last = logs.lastOrNull()
    var restSeconds by rememberSaveable { mutableIntStateOf(90) }
    var ready by rememberSaveable { mutableStateOf(true) }
    var until by rememberSaveable { mutableLongStateOf(SystemClock.elapsedRealtime() + 10_000) }
    var paused by rememberSaveable { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var holdStarted by rememberSaveable { mutableStateOf(false) }
    var waitingFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val remaining = if (paused > 0) paused else (until - now).coerceAtLeast(0)
    val seconds = (remaining + 999L) / 1000
    val resting = remaining > 0 && !holdStarted
    fun timer(length: Int) {
        now = SystemClock.elapsedRealtime()
        until = now + length * 1000L
        paused = 0L
    }
    LaunchedEffect(until, paused) {
        while (paused == 0L && now < until) {
            delay(100)
            now = SystemClock.elapsedRealtime()
        }
    }
    LaunchedEffect(last?.id) {
        if (waitingFor != null && last != null && last.id != waitingFor) {
            waitingFor = null
            ready = false
            holdStarted = false
            timer(restSeconds)
        }
    }
    val completed = next == null
    Column(modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(list) { Text("All sets") }
            Text("$done / $total sets", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(finish, enabled = !busy) { Text("Finish") }
        }
        LinearProgressIndicator({ done.toFloat() / total.coerceAtLeast(1) }, Modifier.fillMaxWidth())
        val scroll = rememberScrollState()
        LaunchedEffect(id, resting, completed) { scroll.scrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (completed) {
                Hero {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Lime, modifier = Modifier.size(54.dp))
                    Text("All sets complete", style = MaterialTheme.typography.headlineMedium)
                    Text("${plan.size} exercises · ${logs.size} sets logged", color = Mist)
                    HeroButton("Review and finish", finish)
                }
            } else {
                Text(if (resting) (if (ready) "GET READY" else "UP NEXT") else "EXERCISE ${next!! + 1} OF ${plan.size}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(current.exercise.name, style = MaterialTheme.typography.headlineSmall)
                key(id) { Box(Modifier.clip(MaterialTheme.shapes.medium)) { DemoPlayer(id) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Set ${count + 1} of ${current.sets}", style = MaterialTheme.typography.titleMedium)
                    Text("${current.targetReps} ${if (timed) "seconds" else "reps"}", style = MaterialTheme.typography.titleMedium)
                }
                if (resting) {
                    Hero {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ready) "Starting in" else "Rest", Modifier.weight(1f), color = Mist)
                            Text("%02d:%02d".format(seconds / 60, seconds % 60), color = Lime, style = MaterialTheme.typography.displaySmall)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton({
                                if (paused > 0) {
                                    now = SystemClock.elapsedRealtime()
                                    until = now + paused
                                    paused = 0
                                } else paused = remaining
                            }) { Text(if (paused > 0) "Resume" else "Pause timer", color = Lime) }
                            TextButton({ if (paused > 0) paused += 20000 else until += 20000 }) { Text("+20s", color = Lime) }
                            FilledTonalButton({ timer(0) }) { Text(if (ready) "Start now" else "Skip rest") }
                        }
                    }
                } else {
                    val prior = logs.lastOrNull { it.exerciseId == id }
                    var reps by rememberSaveable(id, count) { mutableStateOf((prior?.reps ?: current.targetReps).toString()) }
                    var load by rememberSaveable(id, count, us) { mutableStateOf(
                        (prior?.weightKg ?: current.suggestedWeightKg)?.let { fmt(Units.weightToDisplay(it, us)) }.orEmpty()) }
                    val number = reps.toIntOrNull() ?: 0
                    val kg = if (load.isBlank()) 0.0 else load.quantity()?.let { Units.weightFromDisplay(it, us) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(reps, { reps = it }, Modifier.weight(1f), singleLine = true, enabled = !holdStarted,
                            label = { Text(if (timed) "Seconds" else "Reps") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        if (!timed) OutlinedTextField(load, { load = it }, Modifier.weight(1f), singleLine = true,
                            placeholder = { Text("0") }, label = { Text("Load (${Units.weightLabel(us)})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                    if (timed && holdStarted && remaining > 0) {
                        Text("$seconds seconds", style = MaterialTheme.typography.displaySmall)
                        OutlinedButton({ timer(0); holdStarted = false }) { Text("Reset timer") }
                    } else Button({
                        if (timed && !holdStarted) {
                            timer(number)
                            holdStarted = true
                        } else {
                            cursor = next!!
                            waitingFor = last?.id ?: -1L
                            vm.logSet(id, number, kg ?: 0.0)
                        }
                    }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        enabled = !busy && waitingFor == null && number > 0 && kg != null) {
                        Text(if (timed && !holdStarted) "Start hold" else "Complete set", style = MaterialTheme.typography.titleMedium)
                    }
                    if (plan.count { (counts[it.exercise.id] ?: 0) < it.sets } > 1) {
                        TextButton({
                            timer(0)
                            holdStarted = false
                            cursor = (next!! + 1) % plan.size
                        }) { Text("Do this exercise later") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rest between sets", Modifier.weight(1f))
                    TextButton({ restSeconds = when (restSeconds) { 30 -> 60; 60 -> 90; 90 -> 120; else -> 30 } }) { Text("${restSeconds}s ↻") }
                }
            }
            if (last != null) OutlinedButton({
                ready = false
                holdStarted = false
                timer(0)
                cursor = plan.indexOfFirst { it.exercise.id == last.exerciseId }.coerceAtLeast(0)
                vm.deleteSet(last.id)
            }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Undo last set") }
        }
    }
}
