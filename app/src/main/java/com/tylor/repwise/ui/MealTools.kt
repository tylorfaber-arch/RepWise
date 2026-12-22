package com.tylor.repwise.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tylor.repwise.core.*
import com.tylor.repwise.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

internal val defaultSlots = listOf(
    MealSlot("EARLY", "Early snack", false, 0),
    MealSlot("BREAKFAST", "Breakfast", true, 20),
    MealSlot("MORNING", "Morning snack", false, 0),
    MealSlot("LUNCH", "Lunch", true, 25),
    MealSlot("AFTERNOON", "Afternoon snack", false, 0),
    MealSlot("DINNER", "Dinner", true, 35),
    MealSlot("SNACK", "Snacks", true, 20)
)

internal fun List<MealSlot>.label(code: String) = find { it.code == code }?.label ?: code.pretty()
internal fun Double.decimal() = toBigDecimal().stripTrailingZeros().toPlainString()
internal fun FoodEntry.unitLabel() = FoodUnit.entries.find { it.name == unit }?.label ?: unit
internal fun FoodEntry.localTime() = Instant.ofEpochMilli(eatenAt).atZone(ZoneId.systemDefault())
internal fun FoodEntry.line() = "${amount.decimal()} ${unitLabel()} · $name"
internal fun LocalDate.displayDay() = when (this) {
    LocalDate.now() -> "Today"
    LocalDate.now().minusDays(1) -> "Yesterday"
    LocalDate.now().plusDays(1) -> "Tomorrow"
    else -> format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}

internal fun Context.pickDay(date: LocalDate, select: (LocalDate) -> Unit) =
    DatePickerDialog(this, { _, y, m, d -> select(LocalDate.of(y, m + 1, d)) },
        date.year, date.monthValue - 1, date.dayOfMonth).show()

/** The same food on another day or meal. Foods on future days are plans until the user logs them. */
internal fun FoodEntry.movedTo(date: LocalDate, code: String): FoodEntry {
    val sameDay = date == localTime().toLocalDate()
    return copy(meal = code, eatenAt = eatenAt.onDiaryDate(date, ZoneId.systemDefault()),
        planned = if (sameDay) planned else date > LocalDate.now(),
        sortOrder = if (sameDay && code == meal) sortOrder else 0)
}

@Composable
internal fun MealPicker(slots: List<MealSlot>, code: String, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text("Meal", Modifier.weight(1f))
            Text(slots.label(code))
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            slots.filter { it.enabled || it.code == code }.forEach { slot ->
                DropdownMenuItem({ Text(slot.label) }, { change(slot.code); open = false })
            }
        }
    }
}

@Composable
private fun Editor(title: String, action: String, enabled: Boolean, close: () -> Unit, save: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(close) { Icon(Icons.Rounded.Close, "Cancel") }
                    // Stays reachable while the keyboard covers the bottom button.
                    TextButton(save, enabled = enabled) { Text("Save") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                Button(save, Modifier.padding(vertical = 10.dp).fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) {
                    Text(action, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
internal fun MealSettings(slots: List<MealSlot>, budget: Int, close: () -> Unit, save: (List<MealSlot>) -> Unit) {
    var draft by remember { mutableStateOf(slots) }
    val allocated = draft.filter { it.enabled }.sumOf { it.percent }
    val valid = allocated == 100 && draft.all { it.label.isNotBlank() } &&
        draft.map { it.label.trim().lowercase() }.distinct().size == draft.size
    Editor("Meal settings", if (allocated == 100) "Save meals" else "$allocated% allocated · use 100%", valid, close,
        { save(draft.map { it.copy(label = it.label.trim()) }) }) {
        Text("Choose the meals you use and divide your daily calories. Hidden meals still appear on days with entries.")
        Meter("Daily budget", "$allocated% of $budget cal", allocated / 100f)
        draft.forEachIndexed { i, slot ->
            fun update(next: MealSlot) { draft = draft.toMutableList().apply { set(i, next) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(slot.enabled, { update(slot.copy(enabled = it)) })
                OutlinedTextField(slot.label, { update(slot.copy(label = it.take(30))) }, Modifier.weight(1f),
                    singleLine = true, label = { Text(slot.code.pretty()) },
                    isError = slot.label.isBlank() || draft.count { it.label.trim().equals(slot.label.trim(), true) } > 1)
                if (slot.enabled) {
                    var value by remember(slot.code) { mutableStateOf(slot.percent.toString()) }
                    OutlinedTextField(value, {
                        if (it.isEmpty() || it.toIntOrNull() in 0..100) {
                            value = it
                            update(slot.copy(percent = it.toIntOrNull() ?: 0))
                        }
                    }, Modifier.width(88.dp), singleLine = true, suffix = { Text("%") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }
        }
        OutlinedButton({
            val n = draft.count { it.enabled }
            var index = 0
            draft = draft.map { if (!it.enabled) it else it.copy(percent = 100 / n + if (index++ < 100 % n) 1 else 0) }
        }, enabled = draft.any { it.enabled }) { Text("Split evenly") }
    }
}

@Composable
internal fun EntriesSummary(entries: List<FoodEntry>) {
    Hero {
        Text("${entries.sumOf { it.kcal }} cal", style = MaterialTheme.typography.headlineMedium, color = Lime)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric("Protein", "${fmt(entries.sumOf { it.proteinG })} g")
            Metric("Carbs", "${fmt(entries.sumOf { it.carbsG })} g")
            Metric("Fat", "${fmt(entries.sumOf { it.fatG })} g")
        }
    }
}

@Composable
internal fun SelectFoods(entries: List<FoodEntry>, selected: Set<Long>, change: (Set<Long>) -> Unit) {
    entries.forEach { entry ->
        val checked = entry.id in selected
        fun toggle() = change(if (checked) selected - entry.id else selected + entry.id)
        Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, { toggle() })
            Text(entry.line(), Modifier.weight(1f))
            Text("${entry.kcal} cal", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PickerRow(label: String, value: String, open: () -> Unit) {
    OutlinedButton(open, Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Text(value)
        Icon(Icons.Rounded.ArrowDropDown, null)
    }
}

/**
 * Edits everything about one food. Changing the amount or unit rescales nutrition from the
 * last known values; typing nutrition directly makes those values the new starting point.
 */
@Composable
internal fun FoodEditor(entry: FoodEntry, adding: Boolean, slots: List<MealSlot>, close: () -> Unit,
    save: (FoodEntry) -> Unit) {
    val context = LocalContext.current
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val firstUnit = FoodUnit.entries.find { it.name == entry.unit } ?: FoodUnit.SERVING
    val firstAmount = entry.amount.takeIf { it > 0 } ?: 1.0
    // kcal, protein, carbs, fat, and the amount they describe.
    var base by rememberSaveable { mutableStateOf(doubleArrayOf(entry.exactKcal ?: entry.kcal.toDouble(),
        entry.proteinG, entry.carbsG, entry.fatG, firstAmount)) }
    var baseUnit by rememberSaveable { mutableStateOf(firstUnit) }
    var name by rememberSaveable { mutableStateOf(entry.name) }
    var amountText by rememberSaveable { mutableStateOf(firstAmount.decimal()) }
    var unit by rememberSaveable { mutableStateOf(firstUnit) }
    var unitsOpen by remember { mutableStateOf(false) }
    var meal by rememberSaveable { mutableStateOf(entry.meal) }
    var at by rememberSaveable { mutableLongStateOf(entry.eatenAt) }
    fun show(values: List<Double>) = values.mapIndexed { i, v ->
        if (i == 0) v.roundToInt().toString() else ((v * 10).roundToInt() / 10.0).decimal()
    }
    var fields by rememberSaveable { mutableStateOf(ArrayList(show(base.take(4)))) }

    val amount = amountText.portionAmount()
    val factor = amount?.let { unit.portionFactor(baseUnit, base[4], it, entry.servingGrams) }
    val units = FoodUnit.entries.filter { it.portionFactor(baseUnit, 1.0, 1.0, entry.servingGrams) != null }
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val valid = name.isNotBlank() && factor != null && fields.all { it.quantity() != null } &&
        base[0] * factor <= 100_000

    fun resize(nextAmount: String, nextUnit: FoodUnit) {
        amountText = nextAmount
        unit = nextUnit
        val scale = nextAmount.portionAmount()?.let { nextUnit.portionFactor(baseUnit, base[4], it, entry.servingGrams) }
        if (scale != null) fields = ArrayList(show(base.take(4).map { it * scale }))
    }
    fun nutrition(i: Int, text: String) {
        val value = text.quantity()
        if (value != null && amount != null && factor != null) {
            val now = base.take(4).map { it * factor }.toMutableList().apply { set(i, value) }
            base = (now + amount).toDoubleArray()
            baseUnit = unit
        }
        fields = ArrayList(fields).apply { set(i, text) }
    }

    Editor(if (adding) "Add food" else "Edit food", if (adding) "Add to diary" else "Save changes", valid, close, {
        val exact = base.take(4).map { it * factor!! }
        save(entry.copy(name = name.trim(), amount = amount!!, unit = unit.name,
            kcal = exact[0].roundToInt(), exactKcal = exact[0], proteinG = exact[1], carbsG = exact[2], fatG = exact[3])
            .movedTo(time.toLocalDate(), meal).copy(eatenAt = at))
    }) {
        OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Food") }, isError = name.isBlank())
        Panel {
            Text("How much", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amountText, { resize(it, unit) }, Modifier.weight(1f), label = { Text("Amount") },
                    singleLine = true, isError = amount == null, keyboardOptions = number)
                Box {
                    OutlinedButton({ unitsOpen = true }, enabled = units.size > 1) {
                        Text(unit.label)
                        Icon(Icons.Rounded.ArrowDropDown, "Change unit")
                    }
                    DropdownMenu(unitsOpen, { unitsOpen = false }) {
                        units.forEach { next ->
                            DropdownMenuItem({ Text(next.label) }, {
                                // Keep the same quantity of food when the unit changes.
                                val same = amount?.let { next.portionFactor(unit, 1.0, 1.0, entry.servingGrams)?.let { f -> it / f } }
                                resize(same?.let { ((it * 100).roundToInt() / 100.0).takeIf { v -> v > 0 }?.decimal() } ?: amountText, next)
                                unitsOpen = false
                            })
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("½×" to .5, "1½×" to 1.5, "2×" to 2.0).forEach { (label, by) ->
                    AssistChip({ amount?.let { resize((it * by).decimal(), unit) } }, { Text(label) })
                }
            }
        }
        Panel {
            Text("Nutrition for this amount", style = MaterialTheme.typography.titleMedium)
            listOf(listOf(0 to "Calories", 1 to "Protein (g)"), listOf(2 to "Carbs (g)", 3 to "Fat (g)")).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (i, label) ->
                        OutlinedTextField(fields[i], { nutrition(i, it) }, Modifier.weight(1f), label = { Text(label) },
                            singleLine = true, isError = fields[i].quantity() == null, enabled = factor != null, keyboardOptions = number)
                    }
                }
            }
        }
        Panel {
            Text("Where it goes", style = MaterialTheme.typography.titleMedium)
            MealPicker(slots, meal) { meal = it }
            PickerRow("Day", time.toLocalDate().displayDay()) {
                context.pickDay(time.toLocalDate()) { at = at.onDiaryDate(it, ZoneId.systemDefault()) }
            }
            PickerRow("Time", time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) {
                TimePickerDialog(context, { _, h, m -> at = time.withHour(h).withMinute(m).toInstant().toEpochMilli() },
                    time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
            }
        }
    }
}

/** Sends foods to another meal or day. A null meal keeps each food in the meal it came from. */
@Composable
internal fun TransferDialog(entries: List<FoodEntry>, copying: Boolean, from: LocalDate, slots: List<MealSlot>,
    close: () -> Unit, transfer: (copy: Boolean, date: LocalDate, meal: String?) -> Unit) {
    val context = LocalContext.current
    val meals = entries.map { it.meal }.distinct()
    var copy by remember { mutableStateOf(copying) }
    var date by remember { mutableStateOf(if (copying && from < LocalDate.now()) LocalDate.now() else from) }
    var meal by remember { mutableStateOf(meals.singleOrNull()) }
    val unchanged = !copy && date == from && (meal == null || meals.singleOrNull() == meal)
    AlertDialog(close, title = { Text(if (entries.size == 1) entries[0].name else "${entries.size} foods") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!copy, { copy = false }, { Text("Move") })
                FilterChip(copy, { copy = true }, { Text("Copy") })
            }
            if (meals.size > 1) FilterChip(meal == null, { meal = null }, { Text("Keep original meals") })
            slots.filter { it.enabled || it.code == meal }.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { slot -> FilterChip(meal == slot.code, { meal = slot.code }, { Text(slot.label) }) }
                }
            }
            PickerRow("Day", date.displayDay()) { context.pickDay(date) { date = it } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1L, 0L, 1L).map { LocalDate.now().plusDays(it) }.forEach { day ->
                    AssistChip({ date = day }, { Text(day.displayDay(), style = MaterialTheme.typography.labelSmall) })
                }
            }
        }
    }, confirmButton = {
        TextButton({ transfer(copy, date, meal) }, enabled = !unchanged) { Text(if (copy) "Copy" else "Move") }
    }, dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
internal fun SaveMealRecipe(entries: List<FoodEntry>, suggested: String, close: () -> Unit, save: (Recipe) -> Unit) {
    var name by remember { mutableStateOf(suggested) }
    var servings by remember { mutableStateOf("1") }
    val count = servings.toIntOrNull()?.takeIf { it in 1..100 }
    AlertDialog(close, title = { Text("Save as recipe") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EntriesSummary(entries)
            OutlinedTextField(name, { name = it }, label = { Text("Recipe name") }, singleLine = true)
            OutlinedTextField(servings, { servings = it }, label = { Text("Servings it makes") }, singleLine = true,
                isError = count == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }, confirmButton = { TextButton({
        val n = count!!.toDouble()
        save(Recipe(name = name.trim(), ingredients = entries.joinToString("\n") { it.line() }, servings = count,
            kcal = (entries.sumOf { it.exactKcal ?: it.kcal.toDouble() } / n).roundToInt(),
            protein = entries.sumOf { it.proteinG } / n, carbs = entries.sumOf { it.carbsG } / n, fat = entries.sumOf { it.fatG } / n))
    }, enabled = count != null && name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}
