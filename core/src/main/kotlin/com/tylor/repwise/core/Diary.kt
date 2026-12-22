package com.tylor.repwise.core

import java.time.LocalDate
import java.time.ZoneId

fun LocalDate.dayRange(zone: ZoneId): LongRange =
    atStartOfDay(zone).toInstant().toEpochMilli() until plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

fun String.quantity(): Double? = trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it.isFinite() && it >= 0 && it <= 100_000 }

fun String.ingredientLines(): List<String> =
    lineSequence().map { it.trim().removePrefix("•").trim() }.filter { it.isNotEmpty() }.toList()

// Prefer a matching generic ingredient over products that only share its name.
fun List<FoodNutrition>.rankedFor(query: String): List<FoodNutrition> {
    val term = query.trim().lowercase().removeSuffix("s")
    return sortedBy { food ->
        val name = food.name.lowercase()
        val ingredient = name.substringBefore(',').trim().removeSuffix("s")
        when {
            ingredient == term && food.brand.isNullOrBlank() && (',' !in name || name.endsWith(", raw")) -> 0
            ingredient == term && food.brand.isNullOrBlank() -> 1
            ingredient == term -> 2
            name.startsWith(term) -> 3
            else -> 4
        }
    }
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
