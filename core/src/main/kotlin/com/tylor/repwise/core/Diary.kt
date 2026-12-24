package com.tylor.repwise.core

import java.time.LocalDate
import java.time.ZoneId

fun LocalDate.dayRange(zone: ZoneId): LongRange =
    atStartOfDay(zone).toInstant().toEpochMilli() until plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

fun String.quantity(): Double? = trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it.isFinite() && it >= 0 && it <= 100_000 }

fun String.ingredientLines(): List<String> =
    lineSequence().map { it.trim().removePrefix("•").trim() }.filter { it.isNotEmpty() }.toList()

private fun String.words(): List<String> = lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

private fun editDistance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1).also { it[0] = i }
        for (j in 1..b.length) {
            next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        row = next
    }
    return row[b.length]
}

/** How many letters of a word may be wrong and still count: short words are too easy to confuse. */
private fun slack(word: String) = when { word.length < 4 -> 0; word.length < 6 -> 1; else -> 2 }

private fun sameWord(typed: String, found: String) =
    found.startsWith(typed.removeSuffix("s")) || editDistance(typed, found) <= slack(typed)

/** Fixes misspelled words using the words that actually occur in [names]. */
fun correctedQuery(query: String, names: List<String>): String {
    val known = names.flatMap { it.words() }.groupingBy { it }.eachCount()
    return query.words().joinToString(" ") { word ->
        if (known.keys.any { it.startsWith(word.removeSuffix("s")) }) word
        else known.entries.filter { editDistance(word, it.key) <= slack(word) }
            .minWithOrNull(compareBy({ editDistance(word, it.key) }, { -it.value }))?.key ?: word
    }
}

/** Source label of crowd-entered restaurant rows, which rank behind checked data. */
const val CALORIE_UNVERIFIED = "Calorie API"

/**
 * Keeps the foods that match the most words of [query], then puts plain ingredients first,
 * then generic foods ahead of branded products.
 */
fun List<FoodNutrition>.rankedFor(query: String): List<FoodNutrition> {
    val typed = query.words()
    val term = query.trim().lowercase().removeSuffix("s")
    val missing = associateWith { food ->
        val words = (food.name + " " + food.brand.orEmpty()).words()
        typed.count { t -> words.none { sameWord(t, it) } }
    }
    val best = missing.values.minOrNull() ?: return emptyList()
    fun tier(food: FoodNutrition): Int {
        val name = food.name.lowercase()
        val ingredient = name.substringBefore(',').trim().removeSuffix("s")
        return when {
            ingredient == term && food.brand.isNullOrBlank() && (',' !in name || name.endsWith(", raw")) -> 0
            ingredient == term && food.brand.isNullOrBlank() -> 1
            ingredient == term -> 2
            food.brand.isNullOrBlank() -> 3
            name.startsWith(term) -> 4
            else -> 5
        }
    }
    // Variants nobody means unless they say so.
    val unasked = listOf("substitute", "white").filter { it !in typed }
    return filter { missing[it] == best }.sortedWith(
        compareBy(
            { tier(it) }, { f -> unasked.count { it in f.name.words() } },
            { it.source == CALORIE_UNVERIFIED }, { it.name.words().size },
        ),
    )
}

// Keep the local clock time when an entry crosses a DST boundary.
fun Long.onDiaryDate(date: LocalDate, zone: ZoneId): Long {
    val original = java.time.Instant.ofEpochMilli(this).atZone(zone)
    return original.with(date).toInstant().toEpochMilli()
}

fun FoodUnit.portionSize(servingGrams: Double?): Double? = when {
    this == FoodUnit.SERVING -> servingGrams
    else -> grams ?: ml
}

fun FoodUnit.portionFactor(original: FoodUnit, base: Double, amount: Double, servingGrams: Double?): Double? {
    if (base <= 0 || amount <= 0) return null
    if (this == original) return amount / base
    val from = original.portionSize(servingGrams) ?: return null
    val to = portionSize(servingGrams) ?: return null
    return amount * to / (base * from)
}

fun String.portionAmount(): Double? {
    val parts = trim().split('/')
    if (parts.size == 1) return quantity()?.takeIf { it > 0 }
    if (parts.size != 2) return null
    val top = parts[0].quantity() ?: return null
    val bottom = parts[1].quantity() ?: return null
    return (top / bottom).takeIf { it > 0 && it <= 100000 }
}
