package com.tylor.repwise.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

enum class SyncStatus { PENDING, SYNCED, FAILED }

@Entity
data class Profile(
    @PrimaryKey val id: Int = 1,
    val goal: String = "HYPERTROPHY",          // core.Goal
    val equipment: String = "BARBELL,DUMBBELL,MACHINE,CABLE,BODYWEIGHT", // core.Equipment list
    val sex: String = "MALE",                   // core.Sex
    val weightKg: Double = 80.0,
    val heightCm: Double = 178.0,
    val age: Int = 30,
    val activity: String = "MODERATE",          // core.ActivityLevel
    val weightGoal: String = "MAINTAIN",        // core.WeightGoal
    val goalWeightKg: Double = 80.0,
    @ColumnInfo(defaultValue = "IMPERIAL") val units: String = "IMPERIAL", // core.UnitSystem
    @ColumnInfo(defaultValue = "") val usdaApiKey: String = "",   // optional free key from api.data.gov
    @ColumnInfo(defaultValue = "") val calorieApiKey: String = "", // calorieapi.com, adds restaurant food
    @ColumnInfo(defaultValue = "0") val trainingDays: Int = 0,
    @ColumnInfo(defaultValue = "4") val workingSets: Int = 4,
    @ColumnInfo(defaultValue = "6") val exerciseLimit: Int = 6,
    @ColumnInfo(defaultValue = "AUTO") val focus: String = "AUTO",
    @ColumnInfo(defaultValue = "0") val floorOnly: Boolean = false,
)

@Entity(indices = [Index("measuredAt")])
data class WeighIn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weightKg: Double,
    val measuredAt: Long,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val externalId: String? = null,            // Health Connect record this was copied from
)

@Entity
data class Workout(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    @ColumnInfo(defaultValue = "") val plan: String = "",
    val syncStatus: SyncStatus = SyncStatus.PENDING,
)

@Entity(
    foreignKeys = [ForeignKey(Workout::class, ["id"], ["workoutId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("workoutId"), Index("exerciseId")],
)
data class SetLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val exerciseId: String,
    val setNumber: Int,
    val reps: Int,
    val weightKg: Double,
    val completedAt: Long,
)

@Entity(indices = [Index("eatenAt")])
data class FoodEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kcal: Int,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    val meal: String = "SNACK",                // BREAKFAST, LUNCH, DINNER, SNACK
    @ColumnInfo(defaultValue = "1.0") val amount: Double = 1.0,
    @ColumnInfo(defaultValue = "SERVING") val unit: String = "SERVING", // core.FoodUnit
    val barcode: String? = null,
    val eatenAt: Long,
    val servingGrams: Double? = null,
    val exactKcal: Double? = null,
    @ColumnInfo(defaultValue = "0") val planned: Boolean = false,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "0") val revision: Long = 0,
    @ColumnInfo(defaultValue = "0") val sortOrder: Long = 0,
    val externalId: String? = null,            // Health Connect record this was copied from
    val syncStatus: SyncStatus = SyncStatus.PENDING,
)

/** What the user decided about another app's record when nothing else remembers it. */
@Entity
data class ExternalChoice(
    @PrimaryKey val id: String,
    val ignored: Boolean,
    val at: Long = 0,                          // counted workouts keep their time and calories
    val kcal: Int = 0,
    val title: String = "",
    val minutes: Double = 0.0,
)

@Dao
interface ExternalDao {
    @Query("SELECT * FROM ExternalChoice") fun choices(): Flow<List<ExternalChoice>>
    @Upsert suspend fun save(choices: List<ExternalChoice>)
    @Query("DELETE FROM ExternalChoice WHERE id = :id") suspend fun remove(id: String)
    @Query("DELETE FROM ExternalChoice WHERE ignored = 1") suspend fun restoreIgnored()
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM Profile WHERE id = 1") fun observe(): Flow<Profile?>
    @Query("SELECT * FROM Profile WHERE id = 1") suspend fun get(): Profile?
    @Upsert suspend fun save(profile: Profile)
}

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM Workout WHERE endedAt IS NULL AND plan != '' ORDER BY startedAt DESC LIMIT 1") suspend fun unfinished(): Workout?
    @Query("SELECT * FROM SetLog WHERE workoutId IN (SELECT id FROM Workout WHERE endedAt IS NOT NULL) ORDER BY completedAt DESC") fun completedSets(): Flow<List<SetLog>>
    @Insert suspend fun insert(workout: Workout): Long
    @Update suspend fun update(workout: Workout)
    @Query("SELECT * FROM Workout WHERE id = :id") suspend fun get(id: Long): Workout?
    @Query("SELECT * FROM Workout WHERE endedAt IS NOT NULL ORDER BY startedAt DESC") fun observeFinished(): Flow<List<Workout>>
    @Query("SELECT * FROM Workout WHERE endedAt IS NOT NULL AND syncStatus != 'SYNCED'") suspend fun unsynced(): List<Workout>
    @Query("DELETE FROM Workout WHERE id = :id") suspend fun delete(id: Long)

    @Insert suspend fun insertSet(set: SetLog): Long
    @Query("DELETE FROM SetLog WHERE id = :id") suspend fun deleteSet(id: Long)
    @Query("SELECT * FROM SetLog WHERE workoutId = :workoutId ORDER BY completedAt") fun observeSets(workoutId: Long): Flow<List<SetLog>>
    @Query("SELECT * FROM SetLog WHERE workoutId = :workoutId ORDER BY completedAt") suspend fun sets(workoutId: Long): List<SetLog>
    @Query("SELECT * FROM SetLog WHERE completedAt >= :since") fun observeSetsSince(since: Long): Flow<List<SetLog>>
    @Query("SELECT * FROM SetLog") suspend fun allSets(): List<SetLog>
}

@Entity
data class MealSlot(
    @PrimaryKey val code: String,
    val label: String,
    val enabled: Boolean,
    val percent: Int,
)

@Dao
interface FoodDao {
    @Query("SELECT * FROM MealSlot") fun slots(): Flow<List<MealSlot>>
    @Upsert suspend fun saveSlots(slots: List<MealSlot>)
    @Update suspend fun updateAll(entries: List<FoodEntry>)
    @Query("UPDATE FoodEntry SET syncStatus = :status WHERE id = :id AND revision = :revision")
    suspend fun markSync(id: Long, revision: Long, status: SyncStatus)
    @Query("DELETE FROM FoodEntry WHERE id = :id AND deleted = 1 AND revision = :revision")
    suspend fun purge(id: Long, revision: Long)
    @Query("UPDATE FoodEntry SET sortOrder = :position WHERE id = :id")
    suspend fun position(id: Long, position: Long)
    @Transaction
    suspend fun reorder(ids: List<Long>) {
        ids.forEachIndexed { i, id -> position(id, i + 1L) }
    }
    @Insert suspend fun insert(entry: FoodEntry): Long
    @Insert suspend fun insertAll(entries: List<FoodEntry>)
    @Query("SELECT * FROM FoodEntry WHERE deleted = 0 AND eatenAt BETWEEN :from AND :to ORDER BY CASE WHEN sortOrder > 0 THEN sortOrder ELSE eatenAt END, id")
    fun observeBetween(from: Long, to: Long): Flow<List<FoodEntry>>
    /** Recent distinct foods, newest first, for one-tap re-logging. */
    @Query("SELECT * FROM FoodEntry WHERE id IN (SELECT MAX(id) FROM FoodEntry WHERE deleted = 0 GROUP BY name) ORDER BY eatenAt DESC LIMIT 20")
    fun observeRecentFoods(): Flow<List<FoodEntry>>
    @Query("SELECT * FROM FoodEntry") fun observeAll(): Flow<List<FoodEntry>>
    @Query("SELECT * FROM FoodEntry WHERE syncStatus != 'SYNCED'") suspend fun unsynced(): List<FoodEntry>
}

@Dao
interface WeighInDao {
    @Insert suspend fun insert(weighIn: WeighIn): Long
    @Update suspend fun update(weighIn: WeighIn)
    @Query("SELECT * FROM WeighIn ORDER BY measuredAt DESC") fun observeAll(): Flow<List<WeighIn>>
    @Query("SELECT * FROM WeighIn WHERE syncStatus != 'SYNCED'") suspend fun unsynced(): List<WeighIn>
}

@Database(entities = [Profile::class, Workout::class, SetLog::class, FoodEntry::class, WeighIn::class, Recipe::class, Grocery::class, MealSlot::class, ExternalChoice::class], version = 7, autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7)])
abstract class RepWiseDatabase : RoomDatabase() {
    abstract fun kitchen(): KitchenDao
    abstract fun external(): ExternalDao
    abstract fun profiles(): ProfileDao
    abstract fun workouts(): WorkoutDao
    abstract fun food(): FoodDao
    abstract fun weighIns(): WeighInDao

    companion object {
        fun create(context: Context): RepWiseDatabase =
            Room.databaseBuilder(context, RepWiseDatabase::class.java, "repwise.db").build()
    }
}

@Entity
data class Recipe(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val ingredients: String = "",
    val instructions: String = "",
    val servings: Int = 1,
    val kcal: Int? = null,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
)

@Entity
data class Grocery(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val checked: Boolean = false,
)

@Dao
interface KitchenDao {
    @Query("SELECT * FROM Recipe ORDER BY name COLLATE NOCASE") fun recipes(): Flow<List<Recipe>>
    @Upsert suspend fun save(recipe: Recipe)
    @Delete suspend fun delete(recipe: Recipe)
    @Query("SELECT * FROM Grocery ORDER BY checked, id") fun groceries(): Flow<List<Grocery>>
    @Insert suspend fun add(items: List<Grocery>)
    @Update suspend fun update(item: Grocery)
    @Delete suspend fun remove(item: Grocery)
    @Query("DELETE FROM Grocery WHERE checked = 1") suspend fun clearChecked()
}
