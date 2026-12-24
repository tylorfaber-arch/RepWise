package com.tylor.repwise.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class DuplicatesTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(time: String) = LocalDateTime.parse("2026-12-$time").atZone(zone).toInstant().toEpochMilli()

    @Test fun food() {
        val mine = Duplicates.Meal("Greek yogurt", 150, at("20T08:10"), "BREAKFAST")
        fun same(other: Duplicates.Meal) = Duplicates.sameFood(mine, other, zone)
        assertTrue(same(mine.copy(name = "Yogurt, Greek, plain", kcal = 155, at = at("20T12:00"))))
        assertTrue(same(mine.copy(name = "Unknown", meal = "SNACK", at = at("20T09:00"))))
        assertTrue(same(mine.copy(meal = "SNACK", at = at("20T20:00"))))
        assertFalse(same(mine.copy(kcal = 220)))
        assertFalse(same(mine.copy(at = at("21T08:10"))))
        assertFalse(same(mine.copy(name = "Banana", meal = "DINNER", at = at("20T19:00"))))
    }

    @Test fun workouts() {
        assertTrue(Duplicates.sameWorkout(at("20T10:00"), at("20T11:00"), at("20T10:05"), at("20T10:50")))
        assertFalse(Duplicates.sameWorkout(at("20T10:00"), at("20T11:00"), at("20T10:45"), at("20T11:45")))
        assertFalse(Duplicates.sameWorkout(at("20T10:00"), at("20T11:00"), at("20T12:00"), at("20T13:00")))
    }

    @Test fun weighIns() {
        assertTrue(Duplicates.sameWeighIn(80.0, at("20T07:00"), 80.1, at("20T22:00"), zone))
        assertFalse(Duplicates.sameWeighIn(80.0, at("20T07:00"), 81.0, at("20T07:00"), zone))
        assertFalse(Duplicates.sameWeighIn(80.0, at("20T07:00"), 80.0, at("21T07:00"), zone))
    }
}
