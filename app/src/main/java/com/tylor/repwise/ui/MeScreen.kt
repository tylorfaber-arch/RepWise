package com.tylor.repwise.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.core.*
import com.tylor.repwise.data.Profile

@Composable
fun MeScreen(vm: AppViewModel, modifier: Modifier = Modifier, showSetup: () -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val weighIns by vm.weighIns.collectAsStateWithLifecycle()
    val workouts by vm.finishedWorkouts.collectAsStateWithLifecycle()

    var hcGranted by remember { mutableStateOf(false) }
    val hcAvailable = remember { vm.healthConnect.isAvailable() }
    var canRead by remember { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        hcGranted = vm.healthConnect.hasAllPermissions()
        canRead = vm.healthConnect.canReadAny()
    }
    val reader = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        canRead = granted.any { it in vm.healthConnect.readPermissions }
        if (canRead) reviewing = true
    }
    if (reviewing) ExternalReview(vm) { reviewing = false }
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        hcGranted = granted.containsAll(vm.healthConnect.permissions)
        if (hcGranted) vm.syncNow()
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("My profile", "Progress & settings")
        Hero {
            val us = profile.unitSystem()
            val targets = profile.targets()
            Text("${fmt(Units.weightToDisplay(profile.weightKg, us))} ${Units.weightLabel(us)}",
                style = MaterialTheme.typography.displaySmall, color = Lime)
            Text("${profile.goal.pretty()} · ${profile.activity.pretty()} activity", color = Mist)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("Daily calories", targets.kcal.toString())
                Metric("Protein", "${targets.proteinG} g")
                Metric("Workouts", workouts.size.toString())
            }
            HeroButton("Guided setup", showSetup)
        }

        // Weight
        var weightText by remember(profile.units) { mutableStateOf("") }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Weight", style = MaterialTheme.typography.titleMedium)
                val goal = WeightGoal.valueOf(profile.weightGoal)
                val us = profile.unitSystem(); val wl = Units.weightLabel(us)
                Text("Goal ${fmt(Units.weightToDisplay(if (goal == WeightGoal.MAINTAIN) profile.weightKg else profile.goalWeightKg, us))} $wl")
                Calories.daysToGoal(profile.weightKg, profile.goalWeightKg, goal)?.let {
                    Text("About $it days to goal · ${choiceLabel(profile.weightGoal, us)}", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(weightText, { weightText = it }, Modifier.width(120.dp), label = { Text(wl) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    Button(onClick = { weightText.quantity()?.let { vm.addWeighIn(Units.weightFromDisplay(it, us)); weightText = "" } }, enabled = (weightText.quantity() ?: 0.0) > 0) { Text("Weigh in") }
                }
                weighIns.take(5).forEach { Text("${fmt(Units.weightToDisplay(it.weightKg, us))} $wl  ·  ${java.text.DateFormat.getDateInstance().format(it.measuredAt)}", style = MaterialTheme.typography.bodySmall) }
            }
        }

        var editing by remember { mutableStateOf(false) }
        Panel {
            Text("My settings", style = MaterialTheme.typography.titleMedium)
            val units = profile.unitSystem()
            Text("${profile.age} years · " + if (units == UnitSystem.IMPERIAL) Units.feetInches(profile.heightCm) else "${fmt(profile.heightCm)} cm")
            Text("${profile.equipmentSet().joinToString { it.name.pretty() }}")
            Text("${profile.workingSets} working sets · Up to ${profile.exerciseLimit} exercises")
            OutlinedButton({ editing = !editing }, Modifier.fillMaxWidth()) { Text(if (editing) "Close editor" else "Edit individual settings") }
        }
        if (editing) ProfileEditor(profile) { vm.saveProfile(it); editing = false }

        // Health Connect
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Health Connect", style = MaterialTheme.typography.titleMedium)
                when {
                    !hcAvailable -> Text("Health Connect isn't available on this phone.")
                    hcGranted -> { Text("Connected"); OutlinedButton(onClick = { vm.syncNow() }) { Text("Sync now") } }
                    else -> Button(onClick = { launcher.launch(vm.healthConnect.permissions) }) { Text("Connect Health Connect") }
                }
                if (hcAvailable) {
                    HorizontalDivider()
                    OutlinedButton({ if (canRead) reviewing = true else reader.launch(vm.healthConnect.readPermissions) },
                        Modifier.fillMaxWidth()) { Text(if (canRead) "Review other apps' entries" else "Allow reading other apps") }
                }
            }
        }

    }
}

@Composable
private fun ProfileEditor(profile: Profile, onSave: (Profile) -> Unit) {
    var p by remember(profile) { mutableStateOf(profile) }
    var invalid by remember(profile, p.units, p.weightGoal) { mutableStateOf(emptySet<String>()) }
    fun validate(field: String, valid: Boolean) {
        invalid = if (valid) invalid - field else invalid + field
    }
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Goals & equipment", style = MaterialTheme.typography.titleMedium)
            Choice("Units", UnitSystem.entries.map { it.name }, p.units) { p = p.copy(units = it) }
            val us = p.unitSystem()
            Choice("Training goal", Goal.entries.map { it.name }, p.goal) { p = p.copy(goal = it) }
            Choice("Weight plan", WeightGoal.entries.map { it.name }, p.weightGoal, us) {
                p = p.copy(weightGoal = it, goalWeightKg = WeightGoal.valueOf(it).prefillTarget(p.weightKg, p.goalWeightKg, us))
            }
            Choice("Activity", ActivityLevel.entries.map { it.name }, p.activity) { p = p.copy(activity = it) }
            Choice("Sex (for calorie math)", Sex.entries.map { it.name }, p.sex) { p = p.copy(sex = it) }
            key(us, profile, p.weightGoal) {
                NumField("Height ${Units.heightLabel(us)}", Units.heightToDisplay(p.heightCm, us), number, Modifier.fillMaxWidth(), ::validate) { p = p.copy(heightCm = Units.heightFromDisplay(it, us)) }
                NumField("Age", p.age.toDouble(), number, Modifier.fillMaxWidth(), ::validate) { p = p.copy(age = it.toInt()) }
                if (p.weightGoal != WeightGoal.MAINTAIN.name) NumField("Goal ${Units.weightLabel(us)}", Units.weightToDisplay(p.goalWeightKg, us), number, Modifier.fillMaxWidth(), ::validate) { p = p.copy(goalWeightKg = Units.weightFromDisplay(it, us)) }
            }
            Text("Equipment", style = MaterialTheme.typography.labelMedium)
            val selected = p.equipmentSet()
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Equipment.entries.forEach { e ->
                    FilterChip(selected = e in selected, label = { Text(e.name.pretty()) }, onClick = {
                        val next = if (e in selected) selected - e else selected + e
                        p = p.copy(equipment = next.joinToString(",") { it.name }, floorOnly = next == setOf(Equipment.BODYWEIGHT))
                    })
                }
            }
            if (us == UnitSystem.IMPERIAL) Text("Height ${Units.feetInches(p.heightCm)}", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(p.usdaApiKey, { p = p.copy(usdaApiKey = it.trim()) }, Modifier.fillMaxWidth(),
                label = { Text("USDA API key (optional)") }, singleLine = true,
                supportingText = { Text("Free at api.data.gov/signup. Without one, USDA lookups share a low rate limit.") })
            OutlinedTextField(p.calorieApiKey, { p = p.copy(calorieApiKey = it.trim()) }, Modifier.fillMaxWidth(),
                label = { Text("Calorie API key (restaurant food)") }, singleLine = true,
                supportingText = { Text("From calorieapi.com. Powered by Food Database API.") })
            Button(onClick = { onSave(p) }, modifier = Modifier.fillMaxWidth(),
                enabled = invalid.isEmpty() && p != profile) { Text(if (p == profile) "Saved" else "Save changes") }
        }
    }
}

@Composable
internal fun Choice(label: String, options: List<String>, value: String, units: UnitSystem = UnitSystem.IMPERIAL, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f))
            Text("${choiceLabel(value, units)}  ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(choiceLabel(o, units)) }, onClick = { onPick(o); open = false }) }
        }
    }
}

@Composable
private fun NumField(label: String, value: Double, kb: KeyboardOptions, modifier: Modifier,
    validate: (String, Boolean) -> Unit, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(fmt(value)) }
    val valid = (text.quantity() ?: 0.0) > 0 && (label != "Age" || text.toIntOrNull() != null)
    OutlinedTextField(text, {
        text = it
        val n = it.quantity()
        val ok = n != null && n > 0 && (label != "Age" || it.toIntOrNull() != null)
        validate(label, ok)
        if (ok) onChange(n)
    }, modifier, label = { Text(label) }, keyboardOptions = kb, singleLine = true, isError = !valid)
}

internal fun choiceLabel(value: String, units: UnitSystem): String {
    val goal = WeightGoal.entries.find { it.name == value } ?: return value.pretty()
    if (goal == WeightGoal.MAINTAIN) return "Maintain"
    val rate = kotlin.math.abs(goal.lbPerWeek)
    val amount = if (units == UnitSystem.IMPERIAL) "${fmt(rate)} lb" else "%.2f kg".format(Units.lbToKg(rate))
    return "${if (goal.lbPerWeek < 0) "Lose" else "Gain"} $amount/week"
}
