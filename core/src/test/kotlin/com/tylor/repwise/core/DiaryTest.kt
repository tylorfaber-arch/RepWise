package com.tylor.repwise.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class DiaryTest {
    @Test fun genericIngredientFirst() {
        val raw = FoodNutrition("Bananas, raw", kcalPer100g = 89.0)
        val branded = raw.copy(name = "Banana", brand = "Brand")
        val options = listOf(branded, raw.copy(name = "Bananas, dehydrated"), raw)
        assertEquals(raw, options.rankedFor("Banana").first())
    }
    @Test fun misspelledDishFindsTheDish() {
        val omelet = FoodNutrition("Egg omelet or scrambled egg, with cheese", kcalPer100g = 190.0)
        val substitute = omelet.copy(name = "Egg substitute, omelet, with cheese")
        val spread = FoodNutrition("Cheese spread, cream cheese base", kcalPer100g = 290.0)
        val query = correctedQuery("cheese omlete", listOf(substitute.name, omelet.name))
        assertEquals("cheese omelet", query)
        assertEquals(listOf(omelet, substitute), listOf(spread, substitute, omelet).rankedFor(query))
    }
    @Test fun britishAndAmericanSpellingsBothMatch() {
        val branded = FoodNutrition("Cheese Omelette", brand = "Brand", kcalPer100g = 200.0)
        assertEquals(listOf(branded), listOf(branded).rankedFor("cheese omelet"))
    }
    @Test fun exerciseIdsAreUnique() {
        assertEquals(ExerciseLibrary.all.size, ExerciseLibrary.all.distinctBy { it.id }.size)
    }
    @Test fun focusedWorkoutsUseAvailableEquipment() {
        for (focus in Focus.entries) {
            val plan = WorkoutGenerator().generate(Muscle.entries.associateWith { 100.0 }, setOf(Equipment.BODYWEIGHT), Goal.STRENGTH, emptyList(), focus = focus)
            assertTrue(plan.isNotEmpty())
            assertTrue(plan.all { it.exercise.primary in focus.muscles && it.exercise.equipment == Equipment.BODYWEIGHT })
            assertEquals(plan.size, plan.distinctBy { it.exercise.id }.size)
        }
    }
    @Test fun shoppingLines() {
        assertEquals(listOf("2 eggs", "1 cup milk"), "  2 eggs \r\n\n• 1 cup milk ".ingredientLines())
    }

    @Test fun sessionRestorationAndExtraSets() {
        val plan = listOf(PlannedExercise(ExerciseLibrary.all.first(), 3, 10, 12.5),
            PlannedExercise(ExerciseLibrary.all.last(), 2, 8, null))
        assertEquals(plan, plan.encodePlan().decodePlan())
        assertEquals(3, plan.completedSets(mapOf(plan.first().exercise.id to 4)))
        assertTrue("unknown|1|2|3".decodePlan().isEmpty())
    }

    @Test fun localDaysDoNotOverlap() {
        val zone = ZoneId.of("America/New_York")
        for ((date, hours) in listOf("2026-03-08" to 23, "2026-11-01" to 25)) {
            val day = LocalDate.parse(date)
            val range = day.dayRange(zone)
            assertEquals(hours * 3600000L, range.last - range.first + 1)
            assertEquals(day.plusDays(1).dayRange(zone).first, range.last + 1)
        }
    }

    @Test fun decimalInput() {
        assertEquals(2.5, "2,5".quantity()!!, 0.0)
        listOf("-2", "NaN", "Infinity", "", "abc").forEach { assertNull(it.quantity()) }
    }

    @Test fun portionsConvertBetweenUnits() {
        assertEquals(2.0, FoodUnit.SERVING.portionFactor(FoodUnit.SERVING, 1.0, 2.0, null)!!, 0.0)
        assertEquals(1.5, FoodUnit.GRAM.portionFactor(FoodUnit.SERVING, 2.0, 90.0, 30.0)!!, 1e-9)
        assertNull(FoodUnit.GRAM.portionFactor(FoodUnit.SERVING, 1.0, 100.0, null))
        assertNull(FoodUnit.GRAM.portionFactor(FoodUnit.GRAM, 100.0, 0.0, null))
    }

    @Test fun fractionInput() {
        assertEquals(.5, "1/2".portionAmount()!!, 0.0)
        assertEquals(1.25, "1,25".portionAmount()!!, 0.0)
        listOf("0", "1/0", "0/0", "1/2/3", "/", "").forEach { assertNull(it, it.portionAmount()) }
    }

    @Test fun movingAcrossDstKeepsClockTime() {
        val zone = ZoneId.of("America/New_York")
        val saturday = LocalDate.parse("2026-03-07").atTime(8, 30).atZone(zone).toInstant().toEpochMilli()
        val moved = java.time.Instant.ofEpochMilli(saturday.onDiaryDate(LocalDate.parse("2026-03-08"), zone)).atZone(zone)
        assertEquals(LocalDate.parse("2026-03-08").atTime(8, 30), moved.toLocalDateTime())
    }
}
