package com.tylor.repwise.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.core.ingredientLines
import com.tylor.repwise.core.quantity
import com.tylor.repwise.data.FoodEntry
import com.tylor.repwise.data.Grocery
import com.tylor.repwise.data.Recipe
import kotlin.math.roundToInt

@Composable
fun KitchenScreen(vm: AppViewModel, modifier: Modifier) {
    val recipes by vm.recipes.collectAsStateWithLifecycle(emptyList())
    val groceries by vm.groceries.collectAsStateWithLifecycle(emptyList())
    val slots by vm.mealSlots.collectAsStateWithLifecycle()
    val needed = groceries.filterNot { it.checked }
    var shopping by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Recipe?>(null) }
    var logging by remember { mutableStateOf<Recipe?>(null) }
    var searching by remember { mutableStateOf<Grocery?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Heading(if (shopping) "Shopping list" else "Recipes", "Kitchen")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!shopping, { shopping = false }, { Text("Recipes · ${recipes.size}") })
            FilterChip(shopping, { shopping = true }, { Text("Shopping · ${needed.size}") })
        }
        key(shopping) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                if (!shopping) {
                    item {
                        Hero {
                            Text(if (recipes.isEmpty()) "Save your first recipe" else "Your cookbook", style = MaterialTheme.typography.titleLarge)
                            Text("Keep ingredients and steps together. Shop the full recipe or log a serving.", color = Mist)
                            HeroButton("New recipe") { editing = 0L }
                        }
                    }
                    items(recipes, key = { it.id }) { recipe ->
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Panel {
                            Text(recipe.name, style = MaterialTheme.typography.titleLarge)
                            Text("Makes ${recipe.servings} serving(s)" + (recipe.kcal?.let { " · $it cal each" } ?: ""))
                            if (expanded) {
                                Text(recipe.ingredients.ingredientLines().joinToString("\n") { "•  $it" })
                                if (recipe.instructions.isNotBlank()) Text(recipe.instructions)
                                Row {
                                    TextButton({ editing = recipe.id }) { Text("Edit") }
                                    TextButton({ deleting = recipe }) { Text("Delete") }
                                }
                            }
                            Row {
                                TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide recipe" else "View recipe") }
                                if (recipe.kcal != null) TextButton({ logging = recipe }) { Text("Log food") }
                            }
                            FilledTonalButton({
                                vm.addGroceries(recipe.ingredients)
                                shopping = true
                            }, Modifier.fillMaxWidth()) { Text("Add ingredients to list") }
                        }
                    }
                } else {
                    item {
                        Panel {
                            Meter("Shopping progress", "${groceries.size - needed.size} / ${groceries.size}",
                                (groceries.size - needed.size).toFloat() / groceries.size.coerceAtLeast(1))
                            OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("One item per line") })
                            Row {
                                Button({ vm.addGroceries(input); input = "" }, enabled = input.ingredientLines().isNotEmpty()) { Text("Add items") }
                                TextButton({
                                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(Intent.EXTRA_TEXT, needed.joinToString("\n") { it.label })
                                    context.startActivity(Intent.createChooser(send, "Share shopping list"))
                                }, enabled = needed.isNotEmpty()) { Text("Share list") }
                            }
                        }
                    }
                    items(groceries, key = { it.id }) { item ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(item.checked, { vm.toggle(item) })
                                Text(item.label, Modifier.weight(1f), textDecoration = if (item.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                TextButton({ searching = item }) { Text("Shop") }
                                IconButton({ vm.remove(item) }) { Text("×", style = MaterialTheme.typography.titleLarge) }
                            }
                        }
                    }
                    if (needed.size < groceries.size) item {
                        OutlinedButton({ vm.clearChecked() }) { Text("Clear checked items") }
                    }
                    item {
                        Panel {
                            Text("Shop with ACME", style = MaterialTheme.typography.titleMedium)
                            Text("Have a recipe link? Import it in ACME’s recipe book to shop the ingredients.")
                            TextButton({ open("https://www.acmemarkets.com/personal-digital-shoppable-recipe-book.html") }) { Text("Open ACME recipe book") }
                        }
                    }
                }
            }
        }
    }
    editing?.let { id ->
        val recipe = if (id == 0L) Recipe() else recipes.find { it.id == id }
        if (recipe != null) RecipeEditor(recipe, { editing = null }) { vm.saveRecipe(it); editing = null }
    }
    deleting?.let { recipe ->
        AlertDialog({ deleting = null }, title = { Text("Delete ${recipe.name}?") },
            text = { Text("Your shopping list and food diary will stay unchanged.") },
            confirmButton = { TextButton({ vm.deleteRecipe(recipe); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
    }
    searching?.let { item ->
        var query by remember(item) { mutableStateOf(item.label) }
        AlertDialog({ searching = null }, title = { Text("Find in store") },
            text = { OutlinedTextField(query, { query = it }, label = { Text("Search for") }) },
            confirmButton = {
                TextButton({ open("https://www.walmart.com/search?q=" + Uri.encode(query)) }, enabled = query.isNotBlank()) { Text("Walmart") }
                TextButton({ open("https://www.acmemarkets.com/shop/search-results.html?q=" + Uri.encode(query)) }, enabled = query.isNotBlank()) { Text("ACME") }
            }, dismissButton = { TextButton({ searching = null }) { Text("Close") } })
    }
    logging?.let { r ->
        var amount by remember { mutableStateOf("1") }
        var meal by remember { mutableStateOf(slots.firstOrNull { it.enabled && it.code == "LUNCH" }?.code ?: slots.first { it.enabled }.code) }
        val count = amount.quantity() ?: 0.0
        val calories = ((r.kcal ?: 0) * count).roundToInt()
        AlertDialog({ logging = null }, title = { Text(r.name) }, text = {
            Column {
                MealPicker(slots, meal) { meal = it }
                OutlinedTextField(amount, { amount = it }, label = { Text("Servings") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("$calories cal")
            }
        }, confirmButton = { TextButton({
            vm.addFood(FoodEntry(name = r.name, kcal = calories, amount = count, meal = meal, eatenAt = 0,
                proteinG = r.protein * count, carbsG = r.carbs * count, fatG = r.fat * count))
            logging = null
            Toast.makeText(context, "Added to ${slots.label(meal).lowercase()}", Toast.LENGTH_SHORT).show()
        }, enabled = count > 0 && calories <= 100000) { Text("Log today") } },
            dismissButton = { TextButton({ logging = null }) { Text("Cancel") } })
    }
}

@Composable
private fun RecipeEditor(r: Recipe, close: () -> Unit, save: (Recipe) -> Unit) {
    var name by rememberSaveable { mutableStateOf(r.name) }
    var ingredients by rememberSaveable { mutableStateOf(r.ingredients) }
    var steps by rememberSaveable { mutableStateOf(r.instructions) }
    var servings by rememberSaveable { mutableStateOf(r.servings.toString()) }
    var kcal by rememberSaveable { mutableStateOf(r.kcal?.toString().orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(r.protein.takeIf { it > 0 }?.let(::fmt).orEmpty()) }
    var carbs by rememberSaveable { mutableStateOf(r.carbs.takeIf { it > 0 }?.let(::fmt).orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(r.fat.takeIf { it > 0 }?.let(::fmt).orEmpty()) }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val valid = name.isNotBlank() && ingredients.ingredientLines().isNotEmpty() &&
        (servings.toIntOrNull() ?: 0) > 0 && (kcal.isBlank() || kcal.quantity() != null) &&
        listOf(protein, carbs, fat).all { it.isBlank() || it.quantity() != null }
    AlertDialog(close, title = { Text(if (r.id == 0L) "New recipe" else "Edit recipe") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Recipe name") }, singleLine = true)
            OutlinedTextField(ingredients, { ingredients = it }, label = { Text("Ingredients · one per line") }, minLines = 3)
            OutlinedTextField(steps, { steps = it }, label = { Text("Instructions") }, minLines = 2)
            OutlinedTextField(servings, { servings = it }, label = { Text("Servings per batch") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text("Per serving · optional", style = MaterialTheme.typography.titleMedium)
            Text("Enter calories to log this recipe in your diary.")
            OutlinedTextField(kcal, { kcal = it }, label = { Text("Calories") }, keyboardOptions = decimal)
            OutlinedTextField(protein, { protein = it }, label = { Text("Protein (g)") }, keyboardOptions = decimal)
            OutlinedTextField(carbs, { carbs = it }, label = { Text("Carbs (g)") }, keyboardOptions = decimal)
            OutlinedTextField(fat, { fat = it }, label = { Text("Fat (g)") }, keyboardOptions = decimal)
        }
    }, confirmButton = { TextButton({
        save(r.copy(name = name.trim(), ingredients = ingredients.trim(), instructions = steps.trim(),
            servings = servings.toInt(), kcal = kcal.quantity()?.roundToInt(), protein = protein.quantity() ?: 0.0,
            carbs = carbs.quantity() ?: 0.0, fat = fat.quantity() ?: 0.0))
    }, enabled = valid) { Text("Save recipe") } }, dismissButton = { TextButton(close) { Text("Cancel") } })
}
