package com.tylor.repwise.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.R
import com.tylor.repwise.core.*
import com.tylor.repwise.data.Profile
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private enum class Stage(val section: String, val heading: String, val detail: String) {
    GOAL("Training", "What do you want to build?", "Your goal sets the rep range for each lift."),
    LEVEL("Training", "How much training feels right?", "Start with a workload that fits your routine."),
    GEAR("Training", "What’s within reach?", "Pick a starting point or choose your own equipment."),
    FOCUS("Training", "Where should we focus?", "Choose a default for new workouts. You can switch it before every session."),
    WEEK("Schedule", "Make room for training", "Pick a frequency, then tap the days that work for you."),
    BODY("Profile", "Check your details", "These values shape your daily targets. Edit any starting values that don’t match you."),
    ACTIVITY("Profile", "How active is a typical day?", "Think about your usual week, including work and time on your feet."),
    TARGET("Nutrition", "What’s your weight goal?", "Choose a pace to preview how your daily budget changes."),
    REVIEW("Your plan", "Ready when you are", "Review your first session and daily targets before saving.")
}

private fun draftSaver(base: Profile) = listSaver<Profile, Any>(
    save = { listOf(it.goal, it.workingSets, it.exerciseLimit, it.equipment, it.floorOnly, it.focus,
        it.trainingDays, it.units, it.sex, it.age, it.heightCm, it.weightKg, it.weightGoal, it.goalWeightKg, it.activity) },
    restore = { base.copy(goal = it[0] as String, workingSets = it[1] as Int, exerciseLimit = it[2] as Int,
        equipment = it[3] as String, floorOnly = it[4] as Boolean, focus = it[5] as String,
        trainingDays = it[6] as Int, units = it[7] as String, sex = it[8] as String, age = it[9] as Int,
        heightCm = it[10] as Double, weightKg = it[11] as Double, weightGoal = it[12] as String,
        goalWeightKg = it[13] as Double, activity = it[14] as String) }
)

@Composable
internal fun GuidedSetup(vm: AppViewModel, profile: Profile, close: () -> Unit, finished: () -> Unit) {
    var p by rememberSaveable(stateSaver = draftSaver(profile)) {
        mutableStateOf(profile.copy(trainingDays = profile.trainingDays.takeIf { it != 0 } ?: trainingDaysFor(3)))
    }
    var step by rememberSaveable { mutableStateOf(Stage.GOAL) }
    var saving by remember { mutableStateOf(false) }
    var invalid by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val existing by vm.plan.collectAsStateWithLifecycle()
    val preview = remember(p, step) {
        if (step == Stage.REVIEW) vm.previewWorkout(p, p.defaultFocus()) else emptyList()
    }
    fun back() {
        if (saving) return
        if (step == Stage.GOAL) close() else {
            invalid = emptyList()
            step = Stage.entries[step.ordinal - 1]
        }
    }
    fun advance(from: Stage) {
        if (from != step || saving || invalid.isNotEmpty()) return
        if (step == Stage.REVIEW) {
            saving = true
            vm.applySetup(p.copy(focus = p.defaultFocus().name), preview, finished)
        } else {
            if (step == Stage.BODY || step == Stage.TARGET) {
                p = p.copy(goalWeightKg = WeightGoal.valueOf(p.weightGoal)
                    .prefillTarget(p.weightKg, p.goalWeightKg, p.unitSystem()))
            }
            step = Stage.entries[step.ordinal + 1]
        }
    }
    val enabled = !saving && invalid.isEmpty() && when (step) {
        Stage.GEAR -> p.equipment.isNotBlank()
        Stage.WEEK -> p.trainingDays != 0
        Stage.TARGET -> WeightGoal.valueOf(p.weightGoal).matches(p.weightKg, p.goalWeightKg)
        Stage.REVIEW -> preview.isNotEmpty()
        else -> true
    }
    BackHandler { back() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ back() }, enabled = step != Stage.GOAL && !saving) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Previous question")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(step.section.uppercase(), style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.8.sp, color = MaterialTheme.colorScheme.primary)
                    Text("${step.ordinal + 1} of ${Stage.entries.size}", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(close, enabled = !saving) { Icon(Icons.Rounded.Close, "Exit without saving") }
            }
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Stage.entries.forEach {
                    val color by animateColorAsState(if (step >= it) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant, label = "progress")
                    Box(Modifier.weight(1f).height(4.dp).background(color, CircleShape))
                }
            }
            AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), transitionSpec = {
                val sign = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(230)) { sign * it / 3 } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(170)) { -sign * it / 3 } + fadeOut(tween(130)))
            }, label = "setup") { stage ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stage.heading, style = MaterialTheme.typography.headlineLarge)
                    Text(stage.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    val choose: (Profile) -> Unit = { if (step == stage) { p = it; advance(stage) } }
                    val change: (Profile) -> Unit = { if (step == stage) p = it }
                    val validate: (String, Boolean) -> Unit = { name, ok ->
                        if (stage == step) invalid = if (ok) invalid - name else (invalid + name).distinct()
                    }
                    when (stage) {
                        Stage.GOAL -> {
                            PhotoChoice(R.drawable.cover_deadlift, "Build strength", "Heavier lifts · 4–6 compound reps",
                                p.goal == Goal.STRENGTH.name) { choose(p.copy(goal = Goal.STRENGTH.name)) }
                            PhotoChoice(R.drawable.cover_db_curl, "Build muscle", "More volume · 6–10 compound reps",
                                p.goal == Goal.HYPERTROPHY.name) { choose(p.copy(goal = Goal.HYPERTROPHY.name)) }
                        }
                        Stage.LEVEL -> {
                            Option("Start easy", "2 sets per move · up to 3 exercises", Icons.Rounded.Spa, p.workingSets == 2) {
                                choose(p.copy(workingSets = 2, exerciseLimit = 3))
                            }
                            Option("Keep it steady", "2–3 sets · up to 5 exercises", Icons.Rounded.FitnessCenter, p.workingSets == 3) {
                                choose(p.copy(workingSets = 3, exerciseLimit = 5))
                            }
                            Option("Full session", "3–4 sets · up to 6 exercises", Icons.Rounded.Bolt, p.workingSets == 4) {
                                choose(p.copy(workingSets = 4, exerciseLimit = 6))
                            }
                        }
                        Stage.GEAR -> GearStep(p, change)
                        Stage.FOCUS -> p.availableExercises().focusOptions().forEach { focus ->
                            val (title, desc, icon) = when (focus) {
                                Focus.AUTO -> Triple("Best recovered", "Rotate muscle groups based on your log", Icons.Rounded.Autorenew)
                                Focus.PUSH -> Triple("Push", "Chest, shoulders and triceps", Icons.Rounded.FitnessCenter)
                                Focus.PULL -> Triple("Pull", "Back and biceps", Icons.Rounded.SportsGymnastics)
                                Focus.LEGS -> Triple("Legs", "Quads, glutes, hamstrings and calves", Icons.AutoMirrored.Rounded.DirectionsRun)
                                Focus.CORE_ONLY -> Triple("Core", "Abs and trunk control", Icons.Rounded.SelfImprovement)
                            }
                            Option(title, desc, icon, focus == p.defaultFocus()) { choose(p.copy(focus = focus.name)) }
                        }
                        Stage.WEEK -> WeekStep(p, change)
                        Stage.BODY -> BodyStep(p, change, validate)
                        Stage.ACTIVITY -> {
                            val descriptions = listOf("Mostly seated, little walking", "Some walking or occasional exercise",
                                "Regular workouts or an active job", "Frequent hard training or physical work")
                            ActivityLevel.entries.forEach { level ->
                                Option(level.name.pretty(), descriptions[level.ordinal],
                                    listOf(Icons.Rounded.Chair, Icons.AutoMirrored.Rounded.DirectionsWalk,
                                        Icons.AutoMirrored.Rounded.DirectionsRun, Icons.Rounded.LocalFireDepartment)[level.ordinal],
                                    p.activity == level.name) { choose(p.copy(activity = level.name)) }
                            }
                        }
                        Stage.TARGET -> TargetStep(p, change, validate)
                        Stage.REVIEW -> ReviewStep(p, preview, existing.isNotEmpty())
                    }
                }
            }
            val single = step in listOf(Stage.GOAL, Stage.LEVEL, Stage.FOCUS, Stage.ACTIVITY)
            Button({ advance(step) }, Modifier.padding(vertical = 10.dp).fillMaxWidth().heightIn(min = 56.dp),
                enabled = enabled, shape = RoundedCornerShape(18.dp)) {
                Text(when {
                    saving -> "Saving…"
                    step == Stage.REVIEW -> if (existing.isEmpty()) "Save and view workout" else "Save settings"
                    step == Stage.TARGET -> "Preview my plan"
                    single -> "Keep selection"
                    else -> "Continue"
                }, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(10.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null)
            }
        }
    }
}

@Composable
private fun PhotoChoice(image: Int, title: String, detail: String, selected: Boolean, select: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 175.dp).clip(shape)
        .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
        .clickable(onClick = select)) {
        Image(painterResource(image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .03f), Color(0xF206211C)))))
        if (selected) Icon(Icons.Rounded.CheckCircle, "Selected", Modifier.align(Alignment.TopEnd).padding(14.dp).size(30.dp), tint = Lime)
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
            Text(detail, color = Lime, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Option(title: String, detail: String, icon: ImageVector, selected: Boolean, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (selected) Pine else colors.surface, label = "option")
    Surface(select, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = background,
        contentColor = if (selected) Color.White else colors.onSurface,
        border = if (selected) BorderStroke(1.dp, colors.primary) else null) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp).background(if (selected) Lime else colors.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (selected) Pine else colors.primary)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = if (selected) Mist else colors.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, "Selected", tint = Lime)
        }
    }
}

@Composable
private fun GearStep(p: Profile, change: (Profile) -> Unit) {
    val gear = p.equipmentSet()
    fun update(set: Set<Equipment>, floor: Boolean = set == setOf(Equipment.BODYWEIGHT)) {
        change(p.copy(equipment = set.joinToString(",") { it.name }, floorOnly = floor))
    }
    Option("No equipment", "Floor space only", Icons.Rounded.SelfImprovement, p.floorOnly && gear.size == 1) {
        update(setOf(Equipment.BODYWEIGHT))
    }
    Option("Home weights", "Dumbbells and bodyweight", Icons.Rounded.FitnessCenter,
        gear == setOf(Equipment.BODYWEIGHT, Equipment.DUMBBELL)) {
        update(setOf(Equipment.BODYWEIGHT, Equipment.DUMBBELL), true)
    }
    Option("Full gym", "All equipment", Icons.Rounded.Storefront, gear.size == Equipment.entries.size && !p.floorOnly) {
        update(Equipment.entries.toSet())
    }
    Panel {
        Text("Customize · ${p.availableExercises().size} exercises", style = MaterialTheme.typography.titleMedium)
        Equipment.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    FilterChip(item in gear, { update(if (item in gear) gear - item else gear + item) },
                        label = { Text(item.name.pretty()) }, modifier = Modifier.weight(1f),
                        leadingIcon = if (item in gear) ({ Icon(Icons.Rounded.Check, null, Modifier.size(14.dp)) }) else null)
                }
            }
        }
        if (Equipment.BODYWEIGHT in gear) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Include pull-up and dip bars", Modifier.weight(1f))
                Switch(!p.floorOnly, { change(p.copy(floorOnly = !it)) })
            }
        }
    }
}

@Composable
private fun WeekStep(p: Profile, change: (Profile) -> Unit) {
    val count = p.trainingDays.countOneBits()
    Hero {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val ratio by animateFloatAsState(count / 7f, label = "week")
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator({ ratio }, Modifier.fillMaxSize(), color = Lime, strokeWidth = 8.dp,
                    trackColor = Mist.copy(alpha = .18f))
                Text(count.toString(), color = Lime, style = MaterialTheme.typography.displayMedium)
            }
            Column {
                Text(if (count == 1) "day a week" else "days a week", style = MaterialTheme.typography.titleLarge)
                Text("${7 - count} days off", color = Mist)
            }
        }
        Slider(count.coerceAtLeast(1).toFloat(), { change(p.copy(trainingDays = trainingDaysFor(it.roundToInt()))) },
            valueRange = 1f..7f, steps = 5, colors = SliderDefaults.colors(thumbColor = Lime, activeTrackColor = Lime,
                inactiveTrackColor = Mist.copy(alpha = .3f)))
    }
    Panel {
        Text("Your week", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DayOfWeek.entries.forEach { day ->
                val selected = p.trainingDays.includesDay(day)
                Surface({ change(p.copy(trainingDays = p.trainingDays xor (1 shl (day.value - 1)))) },
                    Modifier.weight(1f), shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelLarge)
                        Icon(if (selected) Icons.Rounded.Check else Icons.Rounded.Remove,
                            day.name.pretty() + if (selected) " selected" else " off", Modifier.size(16.dp))
                    }
                }
            }
        }
        Text(if (count == 0) "Choose at least one day." else "Your training screen will track completed days against this weekly goal.",
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BodyStep(p: Profile, change: (Profile) -> Unit, validate: (String, Boolean) -> Unit) {
    val us = p.unitSystem()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UnitSystem.entries.forEach { system ->
            FilterChip(system == us, {
                if (system != us) {
                    listOf("Weight", "Height", "Feet", "Inches").forEach { validate(it, true) }
                    change(p.copy(units = system.name))
                }
            }, { Text(if (system == UnitSystem.IMPERIAL) "lb  /  ft & in" else "kg  /  cm") }, Modifier.weight(1f))
        }
    }
    Panel {
        Text("Measurements", style = MaterialTheme.typography.titleMedium)
        Measurement("Age", p.age.toDouble(), "years", 1.0..120.0, validate, whole = true) { change(p.copy(age = it.toInt())) }
        key(us) {
            if (us == UnitSystem.IMPERIAL) {
                val inches = Units.heightToDisplay(p.heightCm, us).roundToInt()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Measurement("Feet", (inches / 12).toDouble(), "ft", 1.0..9.0, validate, Modifier.weight(1f), true) {
                        change(p.copy(heightCm = Units.heightFromDisplay(12 * it + inches % 12, us)))
                    }
                    Measurement("Inches", (inches % 12).toDouble(), "in", 0.0..11.0, validate, Modifier.weight(1f), true) {
                        change(p.copy(heightCm = Units.heightFromDisplay((inches / 12) * 12 + it, us)))
                    }
                }
            } else Measurement("Height", p.heightCm, "cm", 30.0..300.0, validate) { change(p.copy(heightCm = it)) }
            Measurement("Weight", Units.weightToDisplay(p.weightKg, us), Units.weightLabel(us),
                1.0..Units.weightToDisplay(700.0, us), validate, last = true) {
                change(p.copy(weightKg = Units.weightFromDisplay(it, us)))
            }
        }
    }
    Panel {
        Text("Sex for the calorie estimate", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sex.entries.forEach { sex ->
                FilterChip(p.sex == sex.name, { change(p.copy(sex = sex.name)) }, { Text(sex.name.pretty()) }, Modifier.weight(1f))
            }
        }
        Text("We use these details to estimate your energy needs. Saving your profile won’t add a weigh-in.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Measurement(label: String, initial: Double, unit: String, range: ClosedFloatingPointRange<Double>,
    validate: (String, Boolean) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    whole: Boolean = false, last: Boolean = false, change: (Double) -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(fmt(initial))) }
    val focus = LocalFocusManager.current
    fun parse(value: String) = value.quantity()?.takeIf { it in range && (!whole || value.toIntOrNull() != null) }
    val invalid = parse(field.text) == null
    OutlinedTextField(field, {
        field = it
        val n = parse(it.text)
        validate(label, n != null)
        if (n != null) change(n)
    }, modifier.onFocusChanged {
        if (it.isFocused) field = field.copy(selection = TextRange(0, field.text.length))
    }, singleLine = true, label = { Text(label) }, suffix = { Text(unit) },
        textStyle = MaterialTheme.typography.titleLarge, isError = invalid,
        supportingText = if (invalid) ({ Text("Enter ${fmt(range.start)}–${fmt(range.endInclusive)}") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = if (last) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }, onDone = { focus.clearFocus() }))
}

@Composable
private fun TargetStep(p: Profile, change: (Profile) -> Unit, validate: (String, Boolean) -> Unit) {
    val goal = WeightGoal.valueOf(p.weightGoal)
    val us = p.unitSystem()
    val target = p.targets()
    Hero {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric("Daily budget", "${target.kcal} cal")
            Metric("Protein", "${target.proteinG} g")
        }
    }
    fun setGoal(next: WeightGoal) {
        if (next != goal) {
            validate("Goal weight", true)
            val suggested = goal.prefillTarget(p.weightKg, p.weightKg, us)
            val previous = if (suggested == p.goalWeightKg) p.weightKg else p.goalWeightKg
            change(p.copy(weightGoal = next.name, goalWeightKg = next.prefillTarget(p.weightKg, previous, us)))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Lose" to WeightGoal.LOSE_1, "Maintain" to WeightGoal.MAINTAIN, "Gain" to WeightGoal.GAIN_0_5).forEach { (label, next) ->
            val selected = goal.lbPerWeek.compareTo(0.0) == next.lbPerWeek.compareTo(0.0)
            FilterChip(selected, { if (!selected) setGoal(next) }, { Text(label) }, Modifier.weight(1f))
        }
    }
    if (goal == WeightGoal.MAINTAIN) {
        Panel {
            Text("Maintain ${fmt(Units.weightToDisplay(p.weightKg, us))} ${Units.weightLabel(us)}",
                style = MaterialTheme.typography.titleMedium)
            Text("Your current weight is your target. No extra entry needed.")
        }
    } else {
        Panel {
            if (goal.lbPerWeek < 0) {
                Choice("Pace", WeightGoal.entries.filter { it.lbPerWeek < 0 }.map { it.name }, p.weightGoal, us) {
                    setGoal(WeightGoal.valueOf(it))
                }
            } else Text(choiceLabel(p.weightGoal, us))
            key(goal) {
                Measurement("Goal weight", Units.weightToDisplay(p.goalWeightKg, us), Units.weightLabel(us),
                    1.0..Units.weightToDisplay(700.0, us), validate, last = true) {
                    change(p.copy(goalWeightKg = Units.weightFromDisplay(it, us)))
                }
            }
            if (!goal.matches(p.weightKg, p.goalWeightKg)) {
                Text("Choose a goal ${if (goal.lbPerWeek < 0) "below" else "above"} your current weight.", color = MaterialTheme.colorScheme.error)
            } else {
                Text("Starting at ${fmt(Units.weightToDisplay(p.weightKg, us))} ${Units.weightLabel(us)}. New suggestions use four weeks at this pace. You can edit the goal.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ReviewStep(p: Profile, preview: List<PlannedExercise>, existing: Boolean) {
    val target = p.targets()
    Hero {
        Text(DayOfWeek.entries.filter { p.trainingDays.includesDay(it) }
            .joinToString("  ·  ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }, color = Lime)
        Text(if (p.goal == Goal.STRENGTH.name) "Build strength" else "Build muscle", style = MaterialTheme.typography.headlineMedium)
        Text("${preview.size} exercises  ·  ${preview.sumOf { it.sets }} sets  ·  ${p.trainingDays.countOneBits()} days a week", color = Mist)
        HorizontalDivider(color = Mist.copy(alpha = .3f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric("Daily calories", target.kcal.toString())
            Metric("Protein", "${target.proteinG} g")
            Metric("Carbs", "${target.carbsG} g")
            Metric("Fat", "${target.fatG} g")
        }
    }
    if (existing) Text("Your current workout stays intact. These settings apply the next time you build one.")
    Panel {
        Text("Workout preview", style = MaterialTheme.typography.titleLarge)
        preview.forEach { exercise ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                DemoTile(exercise.exercise, Modifier.size(78.dp, 52.dp))
                Column {
                    Text(exercise.exercise.name, style = MaterialTheme.typography.titleMedium)
                    Text("${exercise.sets} sets × ${exercise.targetReps} ${if (exercise.exercise.id == "plank") "sec" else "reps"}")
                }
            }
        }
    }
}
