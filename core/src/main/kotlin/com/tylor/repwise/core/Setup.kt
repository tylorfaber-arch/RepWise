package com.tylor.repwise.core

import java.time.DayOfWeek
import kotlin.math.abs
import kotlin.math.roundToInt

fun Int.includesDay(day: DayOfWeek) = this and (1 shl (day.value - 1)) != 0

fun trainingDaysFor(count: Int): Int {
    require(count in 1..7)
    return (0 until count).fold(0) { bits, index -> bits or (1 shl (index * 7 / count)) }
}

fun WeightGoal.matches(current: Double, target: Double) =
    when {
        this == WeightGoal.MAINTAIN -> true
        lbPerWeek < 0 -> target < current
        else -> target > current
    }

// Suggest a round display value only if a previous goal no longer fits the new direction.
fun WeightGoal.prefillTarget(current: Double, oldTarget: Double, system: UnitSystem): Double {
    if (this == WeightGoal.MAINTAIN) return current
    if (oldTarget > 0 && matches(current, oldTarget)) return oldTarget
    val display = Units.weightToDisplay(current, system)
    val difference = abs(lbPerWeek * 4) * if (system == UnitSystem.IMPERIAL) 1.0 else 1 / Units.LB_PER_KG
    val adjusted = display + if (lbPerWeek > 0) difference else -difference
    return Units.weightFromDisplay((adjusted * 10).roundToInt() / 10.0, system)
}

fun Exercise.availableWith(gear: Set<Equipment>, floorOnly: Boolean) =
    equipment in gear && !(floorOnly && id in setOf("pull_up", "chin_up", "dip", "hanging_leg_raise"))

fun List<Exercise>.focusOptions() = Focus.entries.filter { focus ->
    any { focus.accepts(it.primary) }
}

fun Focus.accepts(muscle: Muscle) =
    muscle in muscles && (this != Focus.AUTO || (muscle != Muscle.CORE && muscle != Muscle.CALVES))

fun trainingSets(compound: Boolean, workingSets: Int) =
    if (compound) workingSets else (workingSets - 1).coerceAtLeast(2)
