package com.tylor.repwise.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import androidx.compose.runtime.saveable.rememberSaveable
import com.tylor.repwise.core.onDiaryDate
import com.tylor.repwise.core.portionAmount
import com.tylor.repwise.core.quantity
import com.tylor.repwise.data.MealSlot
import android.content.Intent
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.format.DateTimeFormatter
import com.tylor.repwise.core.FoodNutrition
import com.tylor.repwise.core.FoodUnit
import com.tylor.repwise.data.FoodEntry

/** A set of foods waiting for a move or copy destination. */
private data class Transfer(val foods: List<FoodEntry>, val copying: Boolean)

@Composable
fun FoodScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val days by vm.diary.collectAsStateWithLifecycle()
    val targets by vm.targets.collectAsStateWithLifecycle()
    val recent by vm.recentFoods.collectAsStateWithLifecycle()
    val slots by vm.mealSlots.collectAsStateWithLifecycle()
    val day = days.find { it.selected }
    if (day == null) {
        return
    }
    val context = LocalContext.current
    val today = LocalDate.now()
    val future = day.date > today
    val food = day.food
    val counted = if (future) food else food.filterNot { it.planned }
    val eaten = counted.sumOf { it.kcal }
    var addingTo by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var transfer by remember { mutableStateOf<Transfer?>(null) }
    var recipe by remember { mutableStateOf<Pair<String, List<FoodEntry>>?>(null) }
    // Null when not selecting. Selection belongs to one day, so it resets when the day changes.
    var picked by remember(day.date) { mutableStateOf<Set<Long>?>(null) }
    val chosen = food.filter { it.id in picked.orEmpty() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun tell(message: String, undo: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, if (undo == null) null else "Undo", duration = SnackbarDuration.Long.takeIf { undo != null } ?: SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
    fun remove(foods: List<FoodEntry>) {
        vm.deleteFoods(foods)
        picked = null
        tell(if (foods.size == 1) "${foods[0].name} removed" else "${foods.size} foods removed") { vm.restoreFoods(foods) }
    }
    BackHandler(picked != null) { picked = null }

    val others by vm.external.collectAsStateWithLifecycle()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        vm.refreshExternal()
        onPauseOrDispose { }
    }
    val waiting = others.filter { it.record.at.onDay() == day.date }

    Box(modifier.fillMaxSize()) {
        Column {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Heading("Food diary", day.date.format(DateTimeFormatter.ofPattern("EEEE, MMM d")))
                        }
                        IconButton({ context.pickDay(day.date, vm::selectDay) }) { Icon(Icons.Rounded.CalendarMonth, "Choose a day") }
                        IconButton({ settings = true }) { Icon(Icons.Rounded.Tune, "Meal settings") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        days.forEach { d ->
                            Surface(onClick = { vm.selectDay(d.date) },
                                modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                                color = if (d.selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
                                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(d.date.format(DateTimeFormatter.ofPattern("EEEEE")), style = MaterialTheme.typography.labelMedium)
                                    Text(d.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                                    Surface(Modifier.size(5.dp), shape = androidx.compose.foundation.shape.CircleShape,
                                        color = if (d.food.isEmpty()) androidx.compose.ui.graphics.Color.Transparent else LocalContentColor.current) {}
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton({ vm.selectDay(day.date.minusDays(1)) }) { Icon(Icons.Rounded.ChevronLeft, "Previous day") }
                        if (day.date == today) Text("Today", style = MaterialTheme.typography.labelLarge)
                        else TextButton({ vm.selectDay(today) }) { Text("Back to today") }
                        IconButton({ vm.selectDay(day.date.plusDays(1)) }) { Icon(Icons.Rounded.ChevronRight, "Next day") }
                    }
                }
                item {
                    val budget = day.budget.copy(eatenKcal = eaten)
                    Hero {
                        val over = budget.remainingKcal < 0
                        Text(when {
                            over -> "Calories over budget"
                            future -> "Left after planned food"
                            else -> "Calories remaining"
                        }, color = Mist)
                        Text("${kotlin.math.abs(budget.remainingKcal)} cal", style = MaterialTheme.typography.displaySmall, color = Lime)
                        LinearProgressIndicator({ (eaten.toFloat() / (budget.budgetKcal + budget.exerciseKcal).coerceAtLeast(1)).coerceIn(0f, 1f) },
                            Modifier.fillMaxWidth().height(8.dp), color = Lime, trackColor = Mist.copy(alpha = .25f))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Metric("Budget", "${budget.budgetKcal}")
                            Metric(if (future) "Planned" else "Food", "$eaten")
                            Metric("Exercise", "+${budget.exerciseKcal}")
                        }
                        day.sessions.forEach { Text("${it.title} · ${fmt(it.minutes)} min", style = MaterialTheme.typography.bodySmall) }
                        day.otherSessions.forEach {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${it.title} · ${fmt(it.minutes)} min", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton({ vm.uncount(it.id) }) { Text("Remove", color = Lime) }
                            }
                        }
                    }
                }
                if (waiting.isNotEmpty()) item {
                    val flagged = waiting.count { it.duplicateOf != null }
                    Panel {
                        Text("${waiting.size} from other apps", style = MaterialTheme.typography.titleMedium)
                        Text(if (flagged == 0) "Not counted until you choose."
                            else "$flagged possible duplicate${if (flagged == 1) "" else "s"}. Not counted until you choose.",
                            color = if (flagged == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                        FilledTonalButton({ reviewing = true }, Modifier.fillMaxWidth()) { Text("Review") }
                    }
                }
                item {
                    Panel {
                        Text("Daily macros", style = MaterialTheme.typography.titleMedium)
                        MacroRow("Protein", counted.sumOf { it.proteinG }, targets.proteinG)
                        MacroRow("Carbs", counted.sumOf { it.carbsG }, targets.carbsG)
                        MacroRow("Fat", counted.sumOf { it.fatG }, targets.fatG)
                    }
                }
                slots.forEach { slot ->
                    val entries = food.filter { it.meal == slot.code }
                    if (slot.enabled || entries.isNotEmpty()) item(key = slot.code) {
                        MealPanel(slot, entries, day, picked, { picked = it },
                            add = { addingTo = slot.code },
                            edit = { editing = it.id },
                            transfer = { foods, copying -> transfer = Transfer(foods, copying) },
                            remove = ::remove,
                            reorder = vm::reorderFoods,
                            log = { foods -> vm.writeFoods(foods.map { it.copy(planned = false) }) },
                            saveRecipe = { recipe = "${slot.label} · ${day.date.format(DateTimeFormatter.ofPattern("MMM d"))}" to entries })
                    }
                }
            }
            picked?.let {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ picked = null }) { Icon(Icons.Rounded.Close, "Stop selecting") }
                        Column(Modifier.weight(1f)) {
                            Text("${chosen.size} selected", style = MaterialTheme.typography.titleMedium)
                            Text("${chosen.sumOf { e -> e.kcal }} cal", style = MaterialTheme.typography.bodySmall)
                        }
                        val any = chosen.isNotEmpty()
                        IconButton({ picked = food.map { e -> e.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all") }
                        IconButton({ transfer = Transfer(chosen, false) }, enabled = any) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, "Move selected") }
                        IconButton({ transfer = Transfer(chosen, true) }, enabled = any) { Icon(Icons.Rounded.ContentCopy, "Copy selected") }
                        IconButton({ remove(chosen) }, enabled = any) { Icon(Icons.Rounded.Delete, "Delete selected") }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (picked == null) 0.dp else 64.dp))
    }

    food.find { it.id == editing }?.let { entry ->
        FoodEditor(entry, false, slots, { editing = null }) { next ->
            vm.writeFoods(listOf(next))
            editing = null
            val date = next.localTime().toLocalDate()
            tell(if (date != day.date || next.meal != entry.meal) "Moved to ${slots.label(next.meal)}, ${date.displayDay()}" else "Changes saved") {
                vm.writeFoods(listOf(entry))
            }
        }
    }
    transfer?.let { (foods, copying) ->
        TransferDialog(foods, copying, day.date, slots, { transfer = null }) { copy, date, meal ->
            vm.writeFoods(foods.map { it.movedTo(date, meal ?: it.meal).let { e -> if (copy) e.copy(planned = date > today) else e } }, copy)
            transfer = null
            picked = null
            val count = if (foods.size == 1) foods[0].name else "${foods.size} foods"
            val place = listOfNotNull(meal?.let(slots::label), date.displayDay()).joinToString(", ")
            tell("$count ${if (copy) "copied" else "moved"} to $place", if (copy) null else ({ vm.writeFoods(foods) }))
        }
    }
    recipe?.let { (name, entries) ->
        SaveMealRecipe(entries, name, { recipe = null }) { vm.saveRecipe(it); recipe = null; tell("Saved to Recipes") }
    }
    if (reviewing) ExternalReview(vm) { reviewing = false }
    if (settings) MealSettings(slots, day.budget.budgetKcal, { settings = false }) { vm.saveSlots(it); settings = false }
    addingTo?.let { meal ->
        val close = { addingTo = null; vm.clearLookup() }
        AddFoodDialog(vm, meal, day.date, slots, recent, onDismiss = close)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MealPanel(
    slot: MealSlot, entries: List<FoodEntry>, day: DiaryDay, picked: Set<Long>?, pick: (Set<Long>?) -> Unit,
    add: () -> Unit, edit: (FoodEntry) -> Unit, transfer: (List<FoodEntry>, Boolean) -> Unit,
    remove: (List<FoodEntry>) -> Unit, reorder: (List<Long>) -> Unit, log: (List<FoodEntry>) -> Unit, saveRecipe: () -> Unit,
) {
    val context = LocalContext.current
    val target = day.budget.budgetKcal * slot.percent / 100
    val due = if (day.date > LocalDate.now()) emptyList() else entries.filter { it.planned }
    val total = (entries - due.toSet()).sumOf { it.kcal }
    var clearing by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(slot.label, style = MaterialTheme.typography.titleMedium)
                Text(if (slot.enabled && target > 0) "$total of $target cal" else "$total cal", style = MaterialTheme.typography.bodySmall)
            }
            FilledTonalButton(add) { Text("+ Add") }
            if (entries.isNotEmpty()) Menu("${slot.label} options") { item ->
                item("Select foods", Icons.Rounded.Checklist) { pick(entries.map { it.id }.toSet()) }
                item("Move meal", Icons.AutoMirrored.Rounded.DriveFileMove) { transfer(entries, false) }
                item("Copy meal", Icons.Rounded.ContentCopy) { transfer(entries, true) }
                item("Save as recipe", Icons.Rounded.BookmarkAdd, saveRecipe)
                item("Share", Icons.Rounded.Share) {
                    val text = "${slot.label} · ${entries.sumOf { it.kcal }} cal\n" + entries.joinToString("\n") { "${it.line()} · ${it.kcal} cal" }
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text), "Share ${slot.label.lowercase()}"))
                }
                item("Clear meal", Icons.Rounded.Delete) { clearing = true }
            }
        }
        if (due.isNotEmpty()) OutlinedButton({ log(due) }, Modifier.fillMaxWidth()) {
            Text("Log ${due.size} planned · ${due.sumOf { it.kcal }} cal")
        }
        entries.forEachIndexed { i, e ->
            HorizontalDivider()
            fun toggle() { picked?.let { pick(if (e.id in it) it - e.id else it + e.id) } }
            Row(Modifier.fillMaxWidth().combinedClickable(
                onClickLabel = if (picked == null) "Edit ${e.name}" else "Select ${e.name}", onLongClickLabel = "Select several",
                onLongClick = { if (picked == null) pick(setOf(e.id)) else toggle() },
                onClick = { if (picked == null) edit(e) else toggle() }), verticalAlignment = Alignment.CenterVertically) {
                if (picked != null) Checkbox(e.id in picked, { toggle() })
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(e.name)
                    Text("${fmt(e.amount)} ${e.unitLabel()}" + if (e.planned) " · Planned" else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Text("${e.kcal} cal", style = MaterialTheme.typography.labelLarge)
                if (picked == null) Menu("Options for ${e.name}") { item ->
                    fun swap(with: Int) = reorder(entries.map { it.id }.toMutableList().apply { set(i, entries[with].id); set(with, e.id) })
                    item("Edit", Icons.Rounded.Edit) { edit(e) }
                    item("Move to…", Icons.AutoMirrored.Rounded.DriveFileMove) { transfer(listOf(e), false) }
                    item("Copy to…", Icons.Rounded.ContentCopy) { transfer(listOf(e), true) }
                    if (i > 0) item("Move up", Icons.Rounded.ArrowUpward) { swap(i - 1) }
                    if (i < entries.lastIndex) item("Move down", Icons.Rounded.ArrowDownward) { swap(i + 1) }
                    item("Delete", Icons.Rounded.Delete) { remove(listOf(e)) }
                }
            }
        }
    }
    if (clearing) AlertDialog({ clearing = false }, title = { Text("Clear ${slot.label.lowercase()}?") },
        text = { Text("This removes ${entries.size} food(s) from ${day.date.displayDay()}.") },
        confirmButton = { TextButton({ clearing = false; remove(entries) }) { Text("Clear") } },
        dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } })
}

/** An overflow button. [items] receives a function that adds one entry and closes the menu when tapped. */
@Composable
private fun Menu(label: String, items: @Composable (item: @Composable (String, ImageVector, () -> Unit) -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, label) }
        DropdownMenu(open, { open = false }) {
            items { title, icon, action ->
                DropdownMenuItem({ Text(title) }, { open = false; action() }, leadingIcon = { Icon(icon, null) })
            }
        }
    }
}

@Composable
private fun MacroRow(label: String, grams: Double, target: Int) {
    Meter(label, "${fmt(grams)} / $target g", (grams / target.coerceAtLeast(1)).toFloat())
}

@Composable
private fun AddFoodDialog(
    vm: AppViewModel, meal: String, date: LocalDate, slots: List<MealSlot>, recent: List<FoodEntry>, onDismiss: () -> Unit,
) {
    val mealName = slots.label(meal).lowercase()
    val now = remember { System.currentTimeMillis().onDiaryDate(date, ZoneId.systemDefault()) }
    val context = LocalContext.current
    val busy by vm.lookupBusy.collectAsStateWithLifecycle()
    val message by vm.lookupMessage.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val scanned by vm.scanned.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<FoodNutrition?>(null) }
    LaunchedEffect(scanned) { scanned?.let { picked = it } }

    val recipes by vm.recipes.collectAsStateWithLifecycle(emptyList())
    val days by vm.diary.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var portion by remember { mutableStateOf<FoodEntry?>(null) }
    var copy by remember { mutableStateOf<List<FoodEntry>?>(null) }
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    val startScan = {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { b -> b.rawValue?.let(vm::lookupBarcode) }
            .addOnFailureListener { vm.setLookupMessage("Scanner unavailable: ${it.message}") }
        Unit
    }

    picked?.let { food ->
        PortionDialog(food, onBack = { picked = null; vm.clearLookup() }, onAdd = { amt, unit -> vm.addPortion(food, amt, unit, meal, date); onDismiss() })
        return
    }

    portion?.let { entry ->
        FoodEditor(entry.copy(meal = meal, eatenAt = now, planned = date > LocalDate.now()), true, slots, { portion = null }) {
            vm.writeFoods(listOf(it), copy = true)
            onDismiss()
        }
        return
    }
    copy?.let { entries ->
        var keep by remember { mutableStateOf(entries.map { it.id }.toSet()) }
        val adding = entries.filter { it.id in keep }
        AlertDialog({ copy = null }, title = { Text("Add to $mealName") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { SelectFoods(entries, keep) { keep = it } } },
            confirmButton = { TextButton({ vm.addFoods(adding.map { it.copy(meal = meal) }, date); onDismiss() }, enabled = adding.isNotEmpty()) {
                Text("Add ${adding.sumOf { it.kcal }} cal")
            } }, dismissButton = { TextButton({ copy = null }) { Text("Back") } })
        return
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = LocalFocusManager.current
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add to $mealName" + if (date == LocalDate.now()) "" else " · ${date.displayDay()}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Close") }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Foods", "Meals", "Recipes", "Quick add").forEachIndexed { i, title ->
                        item {
                            FilterChip(section == i, { section = i; focus.clearFocus(); vm.clearLookup() }, { Text(title) })
                        }
                    }
                }
                if (section == 0) {
                    val search = { focus.clearFocus(); vm.searchFood(query) }
                    OutlinedTextField(query, { query = it; vm.clearLookup() }, Modifier.fillMaxWidth(),
                        placeholder = { Text("Search foods") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = { IconButton(search, enabled = query.isNotBlank()) { Icon(Icons.Rounded.ArrowCircleRight, "Search online") } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }))
                    FilledTonalButton(startScan, Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.QrCodeScanner, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan barcode")
                    }
                    // Space is always reserved so results don't jump when the bar appears.
                    Box(Modifier.fillMaxWidth().height(4.dp)) { if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                key(section) {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)) {
                        when (section) {
                            0 -> {
                                val matches = recent.filter { it.name.contains(query.trim(), true) }
                                if (results.isNotEmpty()) item { Text("Search results", style = MaterialTheme.typography.titleMedium) }
                                items(results.take(25)) { r ->
                                    FoodPick(listOfNotNull(r.brand, r.name).joinToString(" · "),
                                        "${r.source} · 100 g", r.kcalPer100g.roundToInt()) { picked = r }
                                }
                                if (matches.isNotEmpty()) item { Text("Recently logged", style = MaterialTheme.typography.titleMedium) }
                                items(matches) { r ->
                                    FoodPick(r.name, "${fmt(r.amount)} ${r.unitLabel()}", r.kcal) { portion = r }
                                }
                                if (matches.isEmpty() && results.isEmpty() && !busy && message == null) item {
                                    Text(if (query.isBlank()) "Scan a package, search online or use Quick add. Foods you log will appear here."
                                        else "No recent matches. Tap the arrow to search online.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            1 -> {
                                val meals = days.asReversed().flatMap { day ->
                                    day.food.groupBy { it.meal }.map { (kind, entries) ->
                                        "${slots.label(kind)} · ${day.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))}" to entries
                                    }
                                }
                                if (meals.isEmpty()) item { Text("Meals from the days around this one will appear here.") }
                                items(meals) { (title, entries) ->
                                    FoodPick(title, entries.joinToString { it.name }, entries.sumOf { it.kcal }) { copy = entries }
                                }
                            }
                            2 -> {
                                if (recipes.isEmpty()) item { Text("Save a recipe with calories per serving in Recipes to log it here.") }
                                items(recipes) { r ->
                                    val kcalPerServing = r.kcal
                                    if (kcalPerServing == null) Text("${r.name} · Add calories in Recipes first")
                                    else FoodPick(r.name, "Per serving", kcalPerServing) {
                                        portion = FoodEntry(name = r.name, kcal = kcalPerServing, proteinG = r.protein,
                                            carbsG = r.carbs, fatG = r.fat, eatenAt = 0)
                                    }
                                }
                            }
                            else -> item {
                                Panel {
                                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name (optional)") }, singleLine = true)
                                    OutlinedTextField(kcal, { kcal = it }, Modifier.fillMaxWidth(), label = { Text("Calories") }, keyboardOptions = number, singleLine = true)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(protein, { protein = it }, Modifier.weight(1f), label = { Text("P g") }, keyboardOptions = number, singleLine = true)
                                        OutlinedTextField(carbs, { carbs = it }, Modifier.weight(1f), label = { Text("C g") }, keyboardOptions = number, singleLine = true)
                                        OutlinedTextField(fat, { fat = it }, Modifier.weight(1f), label = { Text("F g") }, keyboardOptions = number, singleLine = true)
                                    }
                                    Button({
                                        vm.addFood(FoodEntry(name = name.ifBlank { "Quick add" }, kcal = kcal.quantity()!!.roundToInt(),
                                            proteinG = protein.quantity() ?: 0.0, carbsG = carbs.quantity() ?: 0.0, fatG = fat.quantity() ?: 0.0,
                                            meal = meal, eatenAt = 0), date)
                                        onDismiss()
                                    }, Modifier.fillMaxWidth(), enabled = kcal.quantity() != null &&
                                        listOf(protein, carbs, fat).all { it.isBlank() || it.quantity() != null }) { Text("Add to diary") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodPick(title: String, subtitle: String, calories: Int, select: () -> Unit) {
    Card(select, Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text("$calories cal", style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Rounded.AddCircle, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Pick how much: amount + unit (serving, g, oz, cup, tbsp...) with live calories and macros. */
@Composable
private fun PortionDialog(food: FoodNutrition, onBack: () -> Unit, onAdd: (Double, FoodUnit) -> Unit) {
    val units = FoodUnit.entries.filter { it != FoodUnit.SERVING || food.servingGrams != null }
    var unit by remember { mutableStateOf(units.first()) }
    var amountText by remember { mutableStateOf(if (unit == FoodUnit.GRAM) "100" else "1") }
    var open by remember { mutableStateOf(false) }
    val amount = amountText.portionAmount() ?: 0.0
    val m = food.macrosFor(amount, unit)

    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(listOfNotNull(food.brand, food.name).joinToString(" · ")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (m != null) Hero {
                    Text("${m.kcal.roundToInt()} cal", style = MaterialTheme.typography.headlineMedium, color = Lime)
                    Text("Protein ${fmt(m.proteinG)} g · Carbs ${fmt(m.carbsG)} g · Fat ${fmt(m.fatG)} g")
                }
                food.servingLabel?.let { Text("Serving: $it", style = MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amountText, { amountText = it }, Modifier.width(100.dp), label = { Text("Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    Box {
                        OutlinedButton(onClick = { open = true }) { Text(unit.label) }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            units.forEach { u -> DropdownMenuItem(text = { Text(u.label) }, onClick = {
                                if (unit != u) amountText = if (u == FoodUnit.GRAM || u == FoodUnit.MILLILITRE) "100" else "1"
                                unit = u
                                open = false
                            }) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val base = if (unit == FoodUnit.GRAM || unit == FoodUnit.MILLILITRE) 100.0 else 1.0
                    listOf(.5, 1.0, 2.0).forEach { factor ->
                        val portion = fmt(base * factor)
                        AssistChip({ amountText = portion }, { Text(portion) })
                    }
                }
                if (unit.ml != null) Text("Volume is converted at about 1 g per ml.", style = MaterialTheme.typography.bodySmall)
                Text("Source: ${food.source}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = m != null && amount > 0 && m.kcal in 0.0..100000.0, onClick = { onAdd(amount, unit) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onBack) { Text("Back") } },
    )
}
