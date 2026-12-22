package com.tylor.repwise.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import com.tylor.repwise.R
import com.tylor.repwise.data.Profile
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.core.*
import com.tylor.repwise.data.SetLog
import com.tylor.repwise.data.Workout
import kotlinx.coroutines.launch

@Composable
fun TrainScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val active by vm.activeWorkoutId.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val recovery by vm.recovery.collectAsStateWithLifecycle()
    val sets by vm.activeSets.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val history by vm.finishedWorkouts.collectAsStateWithLifecycle()
    val previous by vm.previous.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val started by vm.started.collectAsStateWithLifecycle()
    val us = profile.unitSystem()
    val total = plan.sumOf { it.sets }
    val logged = sets.filter { it.workoutId == active }
    val done = plan.completedSets(logged.groupingBy { it.exerciseId }.eachCount())
    var focus by rememberSaveable(profile.focus) { mutableStateOf(profile.defaultFocus()) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var library by rememberSaveable { mutableStateOf(false) }
    if (library) DemoLibrary { library = false }
    var guided by rememberSaveable { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val chosenFocus = remember(profile, focus) {
        val options = profile.availableExercises().focusOptions()
        if (focus in options) focus else Focus.AUTO
    }
    val preview = remember(profile, chosenFocus, recovery, previous) { vm.previewWorkout(profile, chosenFocus) }
    LaunchedEffect(active) { if (active != null) list.scrollToItem(0) }

    if (active != null && guided && plan.isNotEmpty()) {
        key(active) {
            FollowAlong(modifier, vm, plan, logged, us, busy, done, total,
                list = { guided = false }, finish = { finishing = true })
        }
    } else Column(modifier.fillMaxSize()) {
        if (active != null) {
            SessionBar(started, logged.lastOrNull()?.completedAt, done, total, busy) { finishing = true }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (active == null) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Heading("Training", profile.goal.pretty())
                        FilledTonalButton({ library = true }) { Text("Demos") }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (profile.trainingDays != 0) {
                        WeekProgress(profile, history)
                        Spacer(Modifier.height(12.dp))
                    }
                    WorkoutCover(profile, plan, preview, chosenFocus, busy,
                        changeFocus = { focus = it }, build = { vm.generateWorkout(chosenFocus) },
                        start = { guided = false; vm.startWorkout() }, follow = { guided = true; vm.startWorkout() }, add = { picking = "" }, clear = { vm.editPlan(emptyList()) })
                }
                items(plan, key = { it.exercise.id }) { p ->
                    Panel {
                        ExerciseTitle(p.exercise)
                        Text("${p.sets} sets × ${p.targetReps} reps" + (p.suggestedWeightKg?.let { " · ${weight(it, us)}" } ?: ""))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ vm.editPlan(plan.map { if (it == p) it.copy(sets = it.sets - 1) else it }) }, enabled = p.sets > 1) { Text("−") }
                            Text("${p.sets}")
                            IconButton({ vm.editPlan(plan.map { if (it == p) it.copy(sets = it.sets + 1) else it }) }) { Text("+") }
                            TextButton({ picking = p.exercise.id }) { Text("Swap") }
                            TextButton({ vm.editPlan(plan - p) }) { Text("Remove") }
                        }
                    }
                }
                if (plan.isNotEmpty()) item {
                    OutlinedButton({ picking = "" }, Modifier.fillMaxWidth()) { Text("Add exercise") }
                }
                item {
                    Panel {
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Text("Muscle recovery", style = MaterialTheme.typography.titleLarge)
                        Text("Estimated from recent sets", style = MaterialTheme.typography.bodySmall)
                        val sorted = recovery.entries.sortedBy { it.value }
                        sorted.take(if (expanded) sorted.size else 3).forEach { (muscle, pct) ->
                            Meter(muscle.name.pretty(), "${pct.toInt()}%", (pct / 100).toFloat())
                        }
                        TextButton({ expanded = !expanded }) { Text(if (expanded) "Show less" else "All muscle groups") }
                    }
                }
                item {
                    Text("Workout history", style = MaterialTheme.typography.titleLarge)
                    if (history.isEmpty()) Text("Finished workouts will appear here.")
                }
                items(history, key = { it.id }) { workout ->
                    HistoryCard(workout, vm, us) { next ->
                        vm.editPlan(next)
                        scope.launch { list.scrollToItem(0) }
                    }
                }
            } else {
                item { FilledTonalButton({ guided = true }, Modifier.fillMaxWidth()) { Text("Follow along") } }
                items(plan, key = { it.exercise.id }) { p ->
                    ActiveCard(p, us, logged.filter { it.exerciseId == p.exercise.id },
                        previous[p.exercise.id].orEmpty(), busy, vm)
                }
            }
        }
    }

    picking?.let { replace ->
        var query by rememberSaveable { mutableStateOf("") }
        val choices = ExerciseLibrary.all.filter { ex ->
            plan.none { it.exercise == ex } &&
                "${ex.name} ${ex.primary} ${ex.equipment}".contains(query.trim(), ignoreCase = true)
        }.sortedByDescending { it.availableWith(profile.equipmentSet(), profile.floorOnly) }
        AlertDialog({ picking = null }, title = { Text(if (replace.isEmpty()) "Add exercise" else "Swap exercise") },
            text = {
                Column {
                    OutlinedTextField(query, { query = it }, label = { Text("Exercise, muscle or equipment") }, singleLine = true)
                    if (choices.isEmpty()) Text("No matching exercises")
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(choices) { ex ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                            DemoTile(ex, Modifier.size(64.dp, 48.dp))
                            TextButton({
                                val next = vm.suggestion(ex)
                                vm.editPlan(if (replace.isEmpty()) plan + next else plan.map { if (it.exercise.id == replace) next.copy(sets = it.sets) else it })
                                picking = null
                            }, Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(ex.name)
                                    Text("${ex.primary.name.pretty()} · ${ex.equipment.name.pretty()}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton({ picking = null }) { Text("Cancel") } })
    }
    if (finishing) AlertDialog({ finishing = false },
        title = { Text(if (logged.isEmpty()) "Discard empty workout?" else "Finish workout?") },
        text = { Text("${logged.size} sets logged · ${plan.count { p -> logged.any { it.exerciseId == p.exercise.id } }} exercises") },
        confirmButton = {
            Column {
                Button({ vm.finishWorkout(); finishing = false }) { Text(if (logged.isEmpty()) "Discard" else "Finish now") }
                if (logged.isNotEmpty()) TextButton({ vm.finishWorkout(true); finishing = false }) { Text("End at last set") }
            }
        }, dismissButton = { TextButton({ finishing = false }) { Text("Resume") } })
}

@Composable
private fun SessionBar(started: Long, last: Long?, done: Int, total: Int, busy: Boolean, finish: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var rest by rememberSaveable { mutableIntStateOf(90) }
    var skipped by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    val remaining = last?.let { rest - (now - it).coerceAtLeast(0) / 1000 } ?: 0
    Surface(color = Pine, contentColor = Lime) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${duration(now - started)}  ·  $done / $total sets", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(finish, enabled = !busy) { Text("Finish") }
            }
            LinearProgressIndicator({ done.toFloat() / total.coerceAtLeast(1) }, Modifier.fillMaxWidth(), color = Lime, trackColor = Mist.copy(alpha = .25f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (remaining > 0 && skipped != last) {
                    Text("Rest ${duration(remaining * 1000)}", Modifier.weight(1f))
                    TextButton({ skipped = last }) { Text("Skip", color = Mist) }
                } else Text(if (last == null) "Rest timer" else "Ready for next set", Modifier.weight(1f), color = Mist)
                TextButton({ rest = when (rest) { 60 -> 90; 90 -> 120; 120 -> 180; else -> 60 } }) { Text("${rest}s ↻", color = Lime) }
            }
        }
    }
}

private fun duration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
private fun HistoryCard(workout: Workout, vm: AppViewModel, us: UnitSystem, repeat: (List<PlannedExercise>) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text(workout.title, style = MaterialTheme.typography.titleMedium)
        Text("${java.text.DateFormat.getDateInstance().format(workout.startedAt)} · ${fmt(workout.minutes)} min")
        if (expanded) {
            val sets by produceState<List<SetLog>>(emptyList(), workout.id) { value = vm.workoutSets(workout.id) }
            val groups = sets.groupBy { it.exerciseId }
            Text("${sets.size} sets · ${weight(sets.sumOf { it.weightKg * it.reps }, us)} lifted")
            groups.forEach { (id, rows) ->
                HorizontalDivider()
                Text(ExerciseLibrary.get(id)?.name ?: id.pretty(), style = MaterialTheme.typography.titleMedium)
                Text(rows.summary(us))
            }
            val next = groups.mapNotNull { (id, rows) -> ExerciseLibrary.get(id)?.let { vm.suggestion(it).copy(sets = rows.size) } }
            if (next.isNotEmpty()) FilledTonalButton({ repeat(next) }) { Text("Use as next plan") }
        }
        TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide details" else "View sets") }
    }
}

@Composable
private fun ActiveCard(p: PlannedExercise, us: UnitSystem, done: List<SetLog>, previous: List<SetLog>, busy: Boolean, vm: AppViewModel) {
    var reps by rememberSaveable { mutableStateOf(p.targetReps.toString()) }
    var load by rememberSaveable(us) { mutableStateOf((done.lastOrNull()?.weightKg ?: p.suggestedWeightKg)?.let { fmt(Units.weightToDisplay(it, us)) }.orEmpty()) }
    Panel {
        ExerciseTitle(p.exercise)
        Meter(if (done.size >= p.sets) "Complete" else "Target · ${p.targetReps} reps", "${done.size} / ${p.sets} sets", done.size.toFloat() / p.sets)
        if (previous.isNotEmpty()) Text("Last time · ${previous.summary(us)}", style = MaterialTheme.typography.bodySmall)
        done.forEachIndexed { index, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}    ${row.reps} × ${weight(row.weightKg, us)}", Modifier.weight(1f))
                TextButton({ vm.deleteSet(row.id) }, enabled = !busy) { Text("Undo") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(reps, { reps = it }, Modifier.weight(1f), label = { Text(if (p.exercise.id == "plank") "Seconds" else "Reps") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(load, { load = it }, Modifier.weight(1f), label = { Text("Load (${Units.weightLabel(us)})") },
                placeholder = { Text("0") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        }
        val count = reps.toIntOrNull() ?: 0
        val amount = if (load.isBlank()) 0.0 else load.quantity()
        Button({ vm.logSet(p.exercise.id, count, Units.weightFromDisplay(amount ?: 0.0, us)) },
            Modifier.fillMaxWidth(), enabled = !busy && count > 0 && amount != null) {
            Text(if (done.size >= p.sets) "Log extra set" else "Log set ${done.size + 1}")
        }
    }
}

private fun List<SetLog>.summary(us: UnitSystem) = joinToString("  ·  ") { "${it.reps} × ${weight(it.weightKg, us)}" }
private fun weight(kg: Double, us: UnitSystem) = "${fmt(Units.weightToDisplay(kg, us))} ${Units.weightLabel(us)}"
fun fmt(d: Double): String = if (d % 1.0 == 0.0) d.toInt().toString() else "%.1f".format(d)

internal fun focusLabel(focus: Focus) = when (focus) {
    Focus.AUTO -> "Best recovered"
    Focus.CORE_ONLY -> "Core"
    else -> focus.name.pretty()
}

@Composable
private fun WeekProgress(profile: Profile, history: List<Workout>) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val dates = (0L..6L).map { monday.plusDays(it) }
    val completed = dates.filter { date -> val range = date.dayRange(zone); history.any { it.startedAt in range } }
    val colors = MaterialTheme.colorScheme
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("This week", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${completed.size} / ${profile.trainingDays.countOneBits()} days", color = colors.primary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            dates.forEach { date ->
                val planned = profile.trainingDays.includesDay(date.dayOfWeek)
                val done = date in completed
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(date.format(DateTimeFormatter.ofPattern("EEEEE")), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.size(34.dp).background(when {
                        done -> colors.primary
                        planned -> colors.secondaryContainer
                        else -> colors.surfaceVariant
                    }, CircleShape).then(if (date == today) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center) {
                        Text(if (done) "✓" else date.dayOfMonth.toString(), color = when {
                            done -> colors.onPrimary
                            planned -> colors.onSecondaryContainer
                            else -> colors.onSurfaceVariant
                        }, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutCover(profile: Profile, plan: List<PlannedExercise>, preview: List<PlannedExercise>,
    focus: Focus, busy: Boolean, changeFocus: (Focus) -> Unit, build: () -> Unit, start: () -> Unit, follow: () -> Unit,
    add: () -> Unit, clear: () -> Unit) {
    val exercises = plan.ifEmpty { preview }
    val sets = exercises.sumOf { it.sets }
    val minutes = (sets * 40 + (sets - 1).coerceAtLeast(0) * 90 + 30) / 60
    val photo = when {
        profile.floorOnly && profile.equipmentSet().size == 1 -> R.drawable.cover_push_up
        focus == Focus.LEGS -> R.drawable.cover_db_lunge
        focus == Focus.PULL -> R.drawable.cover_seated_cable_row
        focus == Focus.PUSH -> R.drawable.cover_db_shoulder_press
        focus == Focus.CORE_ONLY -> R.drawable.cover_push_up
        else -> R.drawable.cover_back_squat
    }
    Surface(Modifier.fillMaxWidth(), color = Pine, contentColor = Color.White, shape = RoundedCornerShape(26.dp)) {
        Column {
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp)) {
                Image(painterResource(photo), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .08f), Pine))))
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Text(if (plan.isEmpty()) "TODAY’S PICK" else "YOUR SESSION", color = Lime, style = MaterialTheme.typography.labelMedium)
                    Text(if (exercises.isEmpty()) "Choose exercises" else exercises.map { it.exercise.primary.name.pretty() }
                        .distinct().joinToString(" · "), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (exercises.isNotEmpty()) Text("~$minutes min  ·  ${exercises.size} exercises  ·  $sets sets", color = Mist)
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (plan.isEmpty() && preview.isNotEmpty()) {
                        var open by remember { mutableStateOf(false) }
                        Box {
                            TextButton({ open = true }) { Text("${focusLabel(focus)}  ▾", color = Lime) }
                            DropdownMenu(open, { open = false }) {
                                profile.availableExercises().focusOptions().forEach { option ->
                                    DropdownMenuItem({ Text(focusLabel(option)) }, { open = false; changeFocus(option) })
                                }
                            }
                        }
                    }
                    if (plan.isNotEmpty()) TextButton(clear, enabled = !busy) { Text("Clear plan", color = Mist) }
                    TextButton(add, enabled = !busy) { Text(if (plan.isEmpty()) "Build my own" else "Add exercise", color = Lime) }
                }
                if (plan.isNotEmpty()) {
                    HeroButton("Follow along", follow)
                    TextButton(start, Modifier.fillMaxWidth()) { Text("Start in list view", color = Mist) }
                } else if (exercises.isNotEmpty()) HeroButton("Build workout", build)
            }
        }
    }
}
