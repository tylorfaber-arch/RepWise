package com.tylor.repwise.core

// Each line stores a stable exercise ID and its targets at the start of the session.
fun List<PlannedExercise>.encodePlan() = joinToString("\n") {
    "${it.exercise.id}|${it.sets}|${it.targetReps}|${it.suggestedWeightKg ?: ""}"
}

fun String.decodePlan(): List<PlannedExercise> = lines().mapNotNull { line ->
    val fields = line.split('|')
    if (fields.size != 4) return@mapNotNull null
    val exercise = ExerciseLibrary.get(fields[0]) ?: return@mapNotNull null
    val sets = fields[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
    val reps = fields[2].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
    PlannedExercise(exercise, sets, reps, fields[3].quantity())
}

fun List<PlannedExercise>.completedSets(counts: Map<String, Int>) =
    sumOf { minOf(it.sets, counts[it.exercise.id] ?: 0) }

// Stay on a lift until its final set, then wrap around to any skipped work.
fun List<PlannedExercise>.nextUnfinished(start: Int, counts: Map<String, Int>): Int? {
    for (offset in indices) {
        val index = (start + offset) % size
        if ((counts[this[index].exercise.id] ?: 0) < this[index].sets) return index
    }
    return null
}
