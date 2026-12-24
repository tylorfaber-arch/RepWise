package com.tylor.repwise.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import kotlin.reflect.KClass
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.tylor.repwise.core.Calories
import com.tylor.repwise.core.ExerciseLibrary
import com.tylor.repwise.core.SegmentKey
import com.tylor.repwise.data.FoodEntry
import com.tylor.repwise.data.SetLog
import com.tylor.repwise.data.WeighIn
import com.tylor.repwise.data.Workout
import java.time.Instant
import java.time.ZoneId

/** Something another app recorded. */
sealed interface ExternalRecord {
    val id: String
    val app: String
    val at: Long

    data class Food(override val id: String, override val app: String, override val at: Long, val name: String,
        val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val meal: String) : ExternalRecord
    data class Session(override val id: String, override val app: String, override val at: Long,
        val end: Long, val title: String, val kcal: Double?) : ExternalRecord
    data class Weight(override val id: String, override val app: String, override val at: Long,
        val kg: Double) : ExternalRecord
}

class HealthConnectManager(private val context: Context) {

    val permissions = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
    )

    /** Asked for separately: writing keeps working if the user declines to share other apps' data. */
    val readPermissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(NutritionRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    suspend fun canReadAny(): Boolean =
        isAvailable() && client.permissionController.getGrantedPermissions().any { it in readPermissions }

    /** The last [days] of food, workouts and weigh-ins that other apps put in Health Connect. */
    suspend fun readOthers(days: Long = 30): List<ExternalRecord> {
        if (!isAvailable()) return emptyList()
        val granted = client.permissionController.getGrantedPermissions()
        val now = Instant.now()
        val range = TimeRangeFilter.between(now.minus(Duration.ofDays(days)), now.plus(Duration.ofDays(1)))
        suspend fun <T : Record> read(type: KClass<T>): List<T> {
            if (HealthPermission.getReadPermission(type) !in granted) return emptyList()
            val all = mutableListOf<T>()
            var page: String? = null
            do {
                val response = client.readRecords(ReadRecordsRequest(type, range, pageToken = page))
                all += response.records
                page = response.pageToken
            } while (page != null)
            return all.filter { it.metadata.dataOrigin.packageName != context.packageName }
        }

        val food = read(NutritionRecord::class).mapNotNull { r ->
            val kcal = r.energy?.inKilocalories ?: return@mapNotNull null
            ExternalRecord.Food(r.metadata.id, appName(r), r.startTime.toEpochMilli(), r.name ?: "Food",
                kcal, r.protein?.inGrams ?: 0.0, r.totalCarbohydrate?.inGrams ?: 0.0, r.totalFat?.inGrams ?: 0.0,
                when (r.mealType) {
                    MealType.MEAL_TYPE_BREAKFAST -> "BREAKFAST"
                    MealType.MEAL_TYPE_LUNCH -> "LUNCH"
                    MealType.MEAL_TYPE_DINNER -> "DINNER"
                    else -> "SNACK"
                })
        }
        val burned = read(ActiveCaloriesBurnedRecord::class)
        val workouts = read(ExerciseSessionRecord::class).map { r ->
            // Only the same app's calories inside the session; null when it recorded none.
            val kcal = burned.filter {
                it.metadata.dataOrigin == r.metadata.dataOrigin && it.startTime >= r.startTime && it.endTime <= r.endTime
            }.takeIf { it.isNotEmpty() }?.sumOf { it.energy.inKilocalories }
            ExternalRecord.Session(r.metadata.id, appName(r), r.startTime.toEpochMilli(),
                r.endTime.toEpochMilli(), r.title ?: "Workout", kcal)
        }
        val weights = read(WeightRecord::class).map {
            ExternalRecord.Weight(it.metadata.id, appName(it), it.time.toEpochMilli(), it.weight.inKilograms)
        }
        return (food + workouts + weights).sortedByDescending { it.at }
    }

    private fun appName(record: Record): String {
        val id = record.metadata.dataOrigin.packageName
        return runCatching {
            context.packageManager.run { getApplicationLabel(getApplicationInfo(id, 0)).toString() }
        }.getOrDefault(id)
    }

    fun isAvailable(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun hasAllPermissions(): Boolean =
        isAvailable() && client.permissionController.getGrantedPermissions().containsAll(permissions)

    /**
     * Writes a finished workout as a strength-training session with one segment per set,
     * plus an estimated active-calories record. Re-sending the same workout overwrites the
     * earlier copy because the clientRecordId stays the same and the version goes up.
     */
    suspend fun writeWorkout(workout: Workout, sets: List<SetLog>, bodyWeightKg: Double) {
        val start = Instant.ofEpochMilli(workout.startedAt)
        val end = Instant.ofEpochMilli(workout.endedAt ?: return)
        val offset = ZoneId.systemDefault().rules.getOffset(start)
        val version = System.currentTimeMillis()

        val session = ExerciseSessionRecord(
            startTime = start,
            startZoneOffset = offset,
            endTime = end,
            endZoneOffset = offset,
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = workout.title,
            metadata = Metadata(clientRecordId = "workout-${workout.id}", clientRecordVersion = version),
            segments = segmentsFor(sets, start, end),
        )
        val minutes = (workout.endedAt - workout.startedAt) / 60_000.0
        val calories = ActiveCaloriesBurnedRecord(
            startTime = start,
            startZoneOffset = offset,
            endTime = end,
            endZoneOffset = offset,
            energy = Energy.kilocalories(Calories.workoutKcal(bodyWeightKg, minutes).toDouble()),
            metadata = Metadata(clientRecordId = "workout-kcal-${workout.id}", clientRecordVersion = version),
        )
        client.insertRecords(listOf(session, calories))
    }

    suspend fun writeFood(entry: FoodEntry) {
        // An edited time can be later today; keep the whole record in the past.
        val time = minOf(Instant.ofEpochMilli(entry.eatenAt), Instant.now().minusSeconds(60))
        val offset = ZoneId.systemDefault().rules.getOffset(time)
        val record = NutritionRecord(
            startTime = time,
            startZoneOffset = offset,
            endTime = time.plusSeconds(60),
            endZoneOffset = offset,
            name = entry.name,
            energy = Energy.kilocalories(entry.kcal.toDouble()),
            protein = Mass.grams(entry.proteinG),
            totalCarbohydrate = Mass.grams(entry.carbsG),
            totalFat = Mass.grams(entry.fatG),
            mealType = when (entry.meal) {
                "BREAKFAST" -> MealType.MEAL_TYPE_BREAKFAST
                "LUNCH" -> MealType.MEAL_TYPE_LUNCH
                "DINNER" -> MealType.MEAL_TYPE_DINNER
                else -> MealType.MEAL_TYPE_SNACK
            },
            metadata = Metadata(clientRecordId = "food-${entry.id}", clientRecordVersion = System.currentTimeMillis()),
        )
        client.insertRecords(listOf(record))
    }

    suspend fun writeWeight(weighIn: WeighIn) {
        val time = Instant.ofEpochMilli(weighIn.measuredAt)
        client.insertRecords(listOf(WeightRecord(
            time = time,
            zoneOffset = ZoneId.systemDefault().rules.getOffset(time),
            weight = Mass.kilograms(weighIn.weightKg),
            metadata = Metadata(clientRecordId = "weight-${weighIn.id}", clientRecordVersion = System.currentTimeMillis()),
        )))
    }

    suspend fun deleteFood(entryId: Long) {
        client.deleteRecords(NutritionRecord::class, emptyList(), listOf("food-$entryId"))
    }

    /**
     * Health Connect wants segments inside the session and not overlapping. We don't know
     * exactly when a set started, so each set's segment runs from the previous set's finish
     * (or the session start) to its own completion time.
     */
    private fun segmentsFor(sets: List<SetLog>, start: Instant, end: Instant): List<ExerciseSegment> {
        var cursor = start
        return sets.sortedBy { it.completedAt }.mapNotNull { set ->
            val setEnd = Instant.ofEpochMilli(set.completedAt).coerceIn(start, end)
            if (!setEnd.isAfter(cursor)) return@mapNotNull null
            val segment = ExerciseSegment(
                startTime = cursor,
                endTime = setEnd,
                segmentType = segmentType(ExerciseLibrary.get(set.exerciseId)?.segment),
                repetitions = set.reps,
            )
            cursor = setEnd
            segment
        }
    }

    private fun segmentType(key: SegmentKey?): Int = when (key) {
        SegmentKey.BENCH_PRESS -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_BENCH_PRESS
        SegmentKey.SQUAT -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_SQUAT
        SegmentKey.DEADLIFT -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_DEADLIFT
        SegmentKey.LAT_PULL_DOWN -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LAT_PULL_DOWN
        SegmentKey.LUNGE -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LUNGE
        SegmentKey.LEG_PRESS -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_PRESS
        SegmentKey.LEG_CURL -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_CURL
        SegmentKey.LEG_EXTENSION -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_LEG_EXTENSION
        SegmentKey.PULL_UP -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_PULL_UP
        SegmentKey.PLANK -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_PLANK
        SegmentKey.HIP_THRUST -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_HIP_THRUST
        SegmentKey.WEIGHTLIFTING, null -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_WEIGHTLIFTING
    }
}
