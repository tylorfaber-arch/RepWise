package com.tylor.repwise.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Rules for "another app probably logged this too". They only flag; the user decides. */
object Duplicates {
    private const val MINUTE = 60_000L

    data class Meal(val name: String, val kcal: Int, val at: Long, val meal: String)

    fun sameFood(a: Meal, b: Meal, zone: ZoneId): Boolean {
        if (day(a.at, zone) != day(b.at, zone)) return false
        if (abs(a.kcal - b.kcal) > maxOf(10, maxOf(a.kcal, b.kcal) / 20)) return false
        // Apps often stamp a meal with a default time, so the meal or name can stand in for it.
        return a.meal == b.meal || similar(a.name, b.name) || abs(a.at - b.at) <= 90 * MINUTE
    }

    /** True when two sessions share more than half of the shorter one. */
    fun sameWorkout(startA: Long, endA: Long, startB: Long, endB: Long): Boolean {
        val shared = minOf(endA, endB) - maxOf(startA, startB)
        return shared > 0 && shared * 2 > minOf(endA - startA, endB - startB)
    }

    fun sameWeighIn(kgA: Double, atA: Long, kgB: Double, atB: Long, zone: ZoneId): Boolean =
        day(atA, zone) == day(atB, zone) && abs(kgA - kgB) <= 0.2

    private fun day(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    private fun similar(a: String, b: String): Boolean {
        val x = a.lowercase().filter { it.isLetterOrDigit() }
        val y = b.lowercase().filter { it.isLetterOrDigit() }
        return x.length >= 4 && y.length >= 4 && (x in y || y in x)
    }
}
