package com.tylor.repwise.core

import java.time.DayOfWeek
import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    @Test fun followAlongReturnsToSkippedWork() {
        val plan = ExerciseLibrary.all.take(3).map { PlannedExercise(it, 2, 8, null) }
        val counts = plan.associate { it.exercise.id to 2 }.toMutableMap()
        assertNull(plan.nextUnfinished(0, counts))
        counts[plan.first().exercise.id] = 1
        assertEquals(0, plan.nextUnfinished(2, counts))
        counts[plan[1].exercise.id] = 0
        assertEquals(1, plan.nextUnfinished(1, counts))
    }
    @Test fun scheduleContainsChosenNumberOfDays() {
        for (count in 1..7) {
            val days = trainingDaysFor(count)
            assertEquals(count, DayOfWeek.entries.count { days.includesDay(it) })
            assertTrue(days.includesDay(DayOfWeek.MONDAY))
        }
    }

    @Test fun targetsPreserveExistingValuesAndAdaptToDirection() {
        for (system in UnitSystem.entries) {
            assertEquals(80.0, WeightGoal.MAINTAIN.prefillTarget(80.0, 85.0, system), 0.0)
            assertEquals(75.0, WeightGoal.LOSE_1.prefillTarget(80.0, 75.0, system), 0.0)
            for (goal in WeightGoal.entries) {
                val next = goal.prefillTarget(80.0, 80.0, system)
                assertTrue(goal.matches(80.0, next))
            }
        }
    }

    @Test fun noEquipmentDoesNotRequireBars() {
        val gear = setOf(Equipment.BODYWEIGHT)
        val choices = ExerciseLibrary.all.filter { it.availableWith(gear, true) }.focusOptions()
        assertFalse(Focus.PULL in choices)
        for (focus in choices) {
            val plan = WorkoutGenerator().generate(Muscle.entries.associateWith { 100.0 }, gear,
                Goal.STRENGTH, emptyList(), maxExercises = 3, focus = focus, workingSets = 2, floorOnly = true)
            assertTrue(plan.size in 1..3)
            assertTrue(plan.all { it.sets == 2 && it.exercise.equipment == Equipment.BODYWEIGHT })
            assertFalse(plan.any { it.exercise.id in setOf("dip", "chin_up", "pull_up", "hanging_leg_raise") })
        }
    }
}
