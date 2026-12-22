package com.tylor.repwise.core

import com.tylor.repwise.core.Muscle.*
class WorkoutGenerator(
    private val library: List<Exercise> = ExerciseLibrary.all,
) {
    /**
     * Picks the [muscleCount] most-recovered major muscles, then one compound and one
     * isolation exercise for each (as equipment allows), capped at [maxExercises].
     * Exercises done in [recentExerciseIds] are deprioritised so sessions rotate.
     */
    fun generate(
        recovery: Map<Muscle, Double>,
        equipment: Set<Equipment>,
        goal: Goal,
        history: List<LoggedSet>,
        recentExerciseIds: Set<String> = emptySet(),
        muscleCount: Int = 3,
        maxExercises: Int = 6,
        focus: Focus = Focus.AUTO,
        workingSets: Int = 4,
        floorOnly: Boolean = false,
    ): List<PlannedExercise> {
        val available = library.filter { it.availableWith(equipment, floorOnly) }
        val targets = recovery.entries
            .filter { focus.accepts(it.key) }
            .filter { m -> available.any { it.primary == m.key } }
            .sortedByDescending { it.value }
            .take(if (focus == Focus.AUTO) muscleCount else focus.muscles.size)
            .map { it.key }

        val picks = mutableListOf<Exercise>()
        if (focus == Focus.CORE_ONLY) picks.addAll(available.filter { it.primary == CORE }.take(3))
        for (muscle in targets) {
            val options = available.filter { it.primary == muscle }
                .sortedBy { if (it.id in recentExerciseIds) 1 else 0 }
            options.firstOrNull { it.compound }?.let(picks::add)
            options.firstOrNull { !it.compound }?.let(picks::add)
        }
        val ordered = picks.distinct().sortedByDescending { it.compound }.take(maxExercises)

        return ordered.map { ex ->
            val range = Progression.repRange(goal, ex.compound)
            val last = lastSession(history, ex.id)
            val (reps, weight) = Progression.suggest(last, range)
            PlannedExercise(ex, sets = trainingSets(ex.compound, workingSets), targetReps = reps, suggestedWeightKg = weight)
        }
    }

    /** Sets of [exerciseId] from the most recent day it was trained. */
    private fun lastSession(history: List<LoggedSet>, exerciseId: String): List<LoggedSet> {
        val sets = history.filter { it.exerciseId == exerciseId }
        val latest = sets.maxOfOrNull { it.completedAtMillis } ?: return emptyList()
        return sets.filter { latest - it.completedAtMillis < 12 * 3_600_000L }
    }
}

enum class Focus(val muscles: Set<Muscle>) {
    AUTO(Muscle.entries.toSet()),
    PUSH(setOf(CHEST, SHOULDERS, TRICEPS)),
    PULL(setOf(BACK, BICEPS)),
    LEGS(setOf(QUADS, GLUTES, HAMSTRINGS, CALVES)),
    CORE_ONLY(setOf(CORE))
}
