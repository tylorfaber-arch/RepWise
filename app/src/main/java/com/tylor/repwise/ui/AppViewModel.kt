package com.tylor.repwise.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tylor.repwise.RepWiseApp
import com.tylor.repwise.core.*
import com.tylor.repwise.data.*
import com.tylor.repwise.food.FoodLookup
import com.tylor.repwise.health.ExternalRecord
import com.tylor.repwise.health.HealthSyncWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repwise = app as RepWiseApp
    private val db = repwise.database
    val healthConnect = repwise.healthConnect
    private val kitchen = db.kitchen()
    val recipes = kitchen.recipes()
    val groceries = kitchen.groceries()
    fun saveRecipe(recipe: Recipe) = viewModelScope.launch { kitchen.save(recipe) }
    fun deleteRecipe(recipe: Recipe) = viewModelScope.launch { kitchen.delete(recipe) }
    fun addGroceries(lines: String) = viewModelScope.launch {
        kitchen.add(lines.ingredientLines().map { Grocery(label = it) })
    }
    fun toggle(item: Grocery) = viewModelScope.launch { kitchen.update(item.copy(checked = !item.checked)) }
    fun remove(item: Grocery) = viewModelScope.launch { kitchen.remove(item) }
    fun clearChecked() = viewModelScope.launch { kitchen.clearChecked() }

    val profile: StateFlow<Profile> = db.profiles().observe().map { it ?: Profile() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Profile())

    // ---- Training ----

    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            kotlinx.coroutines.delay(30_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), System.currentTimeMillis())

    private val recentSets = db.workouts().observeSetsSince(System.currentTimeMillis() - 5 * DAY)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recovery: StateFlow<Map<Muscle, Double>> = combine(recentSets, clock) { sets, now ->
        RecoveryCalculator.recovery(sets.map { it.toCore() }, now)
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Muscle.entries.associateWith { 100.0 })

    private val _plan = MutableStateFlow<List<PlannedExercise>>(emptyList())
    val plan: StateFlow<List<PlannedExercise>> = _plan

    private val _activeWorkoutId = MutableStateFlow<Long?>(null)
    val activeWorkoutId: StateFlow<Long?> = _activeWorkoutId

    val activeSets: StateFlow<List<SetLog>> = _activeWorkoutId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else db.workouts().observeSets(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val finishedWorkouts = db.workouts().observeFinished()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun generateWorkout(focus: Focus) = viewModelScope.launch {
        if (_busy.value || _activeWorkoutId.value != null) return@launch
        _busy.value = true
        val p = profile.value
        _plan.value = previewWorkout(p, focus)
        _busy.value = false
    }

    fun previewWorkout(p: Profile, focus: Focus): List<PlannedExercise> {
        val recent = recentSets.value.filter { System.currentTimeMillis() - it.completedAt < 3 * DAY }
            .map { it.exerciseId }.toSet()
        return WorkoutGenerator().generate(
            recovery = recovery.value, equipment = p.equipmentSet(), goal = Goal.valueOf(p.goal),
            history = previous.value.values.flatten().map { it.toCore() }, recentExerciseIds = recent,
            focus = focus, maxExercises = p.exerciseLimit, workingSets = p.workingSets, floorOnly = p.floorOnly,
        )
    }

    fun applySetup(p: Profile, preview: List<PlannedExercise>, finished: () -> Unit) = viewModelScope.launch {
        db.profiles().save(p)
        if (_plan.value.isEmpty()) editPlan(preview)
        finished()
    }

    val previous = db.workouts().completedSets().map { history ->
        history.groupBy { it.exerciseId }.mapValues { (_, rows) ->
            rows.filter { it.workoutId == rows.first().workoutId }.reversed()
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _started = MutableStateFlow(0L)
    val started = _started.asStateFlow()
    private val _busy = MutableStateFlow(true)
    val busy = _busy.asStateFlow()

    init {
        viewModelScope.launch {
            db.workouts().unfinished()?.let {
                _plan.value = it.plan.decodePlan()
                _started.value = it.startedAt
                _activeWorkoutId.value = it.id
            }
            _busy.value = false
        }
    }

    fun editPlan(next: List<PlannedExercise>) {
        if (!_busy.value && _activeWorkoutId.value == null) _plan.value = next
    }

    fun suggestion(exercise: Exercise): PlannedExercise {
        val range = Progression.repRange(Goal.valueOf(profile.value.goal), exercise.compound)
        val (reps, weight) = Progression.suggest(previous.value[exercise.id].orEmpty().map { it.toCore() }, range)
        return PlannedExercise(exercise, trainingSets(exercise.compound, profile.value.workingSets), reps, weight)
    }

    fun startWorkout() = viewModelScope.launch {
        if (_busy.value || _activeWorkoutId.value != null || _plan.value.isEmpty()) return@launch
        _busy.value = true
        val muscles = _plan.value.map { it.exercise.primary }.distinct().joinToString(" & ") { it.name.pretty() }
        _started.value = System.currentTimeMillis()
        _activeWorkoutId.value = db.workouts().insert(
            Workout(title = muscles, startedAt = _started.value, plan = _plan.value.encodePlan())
        )
        _busy.value = false
    }

    fun logSet(exerciseId: String, reps: Int, weightKg: Double) = viewModelScope.launch {
        val id = _activeWorkoutId.value ?: return@launch
        if (_busy.value) return@launch
        _busy.value = true
        val n = (db.workouts().sets(id).filter { it.exerciseId == exerciseId }.maxOfOrNull { it.setNumber } ?: 0) + 1
        db.workouts().insertSet(SetLog(workoutId = id, exerciseId = exerciseId, setNumber = n,
            reps = reps, weightKg = weightKg, completedAt = System.currentTimeMillis()))
        _busy.value = false
    }

    fun deleteSet(setId: Long) = viewModelScope.launch { db.workouts().deleteSet(setId) }

    fun finishWorkout(atLastSet: Boolean = false) = viewModelScope.launch {
        val id = _activeWorkoutId.value ?: return@launch
        if (_busy.value) return@launch
        val workout = db.workouts().get(id) ?: return@launch
        _busy.value = true
        val last = db.workouts().sets(id).lastOrNull()
        if (last == null) db.workouts().delete(id)
        else {
            db.workouts().update(workout.copy(endedAt = if (atLastSet) last.completedAt else System.currentTimeMillis()))
            HealthSyncWorker.enqueue(getApplication())
        }
        _activeWorkoutId.value = null
        _plan.value = emptyList()
        _busy.value = false
    }

    // ---- Food (calorie budget) ----

    private val _date = MutableStateFlow<LocalDate?>(null)
    fun selectDay(date: LocalDate) { _date.value = date.takeUnless { it == LocalDate.now() } }

    val mealSlots = db.food().slots().map { saved ->
        defaultSlots.map { slot -> saved.find { it.code == slot.code } ?: slot }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, defaultSlots)

    fun saveSlots(slots: List<MealSlot>) = viewModelScope.launch { db.food().saveSlots(slots) }

    val diary = combine(clock, _date) { _, selected ->
        val today = LocalDate.now()
        Triple(selected ?: today, today, ZoneId.systemDefault())
    }.distinctUntilChanged()
        .flatMapLatest { (selected, today, zone) ->
            val end = if (selected in today.minusDays(6)..today) today else selected.plusDays(3)
            val days = (6L downTo 0L).map { end.minusDays(it) }
            val from = days.first().dayRange(zone).first
            val to = end.dayRange(zone).last
            combine(profile, db.food().observeBetween(from, to), finishedWorkouts, db.external().choices()) { p, entries, workouts, choices ->
                days.map { date ->
                    val range = date.dayRange(zone)
                    val meals = entries.filter { it.eatenAt in range }
                    val sessions = workouts.filter { it.startedAt in range }
                    val others = choices.filter { !it.ignored && it.at in range }
                    val exercise = sessions.sumOf { Calories.workoutKcal(p.weightKg, it.minutes) } + others.sumOf { it.kcal }
                    DiaryDay(date, meals, sessions, DayBudget(p.targets().kcal, meals.filterNot { it.planned }.sumOf { it.kcal }, exercise), date == selected, others)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun workoutSets(id: Long) = db.workouts().sets(id)

    val recentFoods = db.food().observeRecentFoods()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val targets: StateFlow<Macros> = profile.map { it.targets() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Profile().targets())

    fun addFood(entry: FoodEntry, date: LocalDate = LocalDate.now()) = addFoods(listOf(entry), date)

    fun addFoods(entries: List<FoodEntry>, date: LocalDate = LocalDate.now()) {
        val time = System.currentTimeMillis().onDiaryDate(date, ZoneId.systemDefault())
        writeFoods(entries.map { it.copy(eatenAt = time, planned = date > LocalDate.now()) }, copy = true)
    }

    fun writeFoods(entries: List<FoodEntry>, copy: Boolean = false) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val rows = entries.map { entry ->
            entry.copy(id = if (copy) 0 else entry.id, externalId = if (copy) null else entry.externalId, syncStatus = SyncStatus.PENDING,
                revision = maxOf(now, entry.revision + 1), sortOrder = if (copy) 0 else entry.sortOrder)
        }
        if (copy) db.food().insertAll(rows) else db.food().updateAll(rows)
        HealthSyncWorker.enqueue(getApplication())
    }

    fun reorderFoods(ids: List<Long>) = viewModelScope.launch { db.food().reorder(ids) }

    fun deleteFoods(entries: List<FoodEntry>) = writeFoods(entries.map {
        // Only the original ID is needed for an offline Health Connect deletion.
        FoodEntry(id = it.id, name = "", kcal = 0, eatenAt = 0, deleted = true, revision = it.revision)
    })

    /** Undo for a removal: the originals may already be purged, so they return as new rows. */
    fun restoreFoods(entries: List<FoodEntry>) = viewModelScope.launch {
        db.food().insertAll(entries.map {
            it.copy(id = 0, syncStatus = SyncStatus.PENDING, revision = System.currentTimeMillis())
        })
        HealthSyncWorker.enqueue(getApplication())
    }

    // ---- Other apps' entries in Health Connect ----

    private val _external = MutableStateFlow<List<ExternalRecord>>(emptyList())
    private val _externalError = MutableStateFlow<String?>(null)
    val externalError: StateFlow<String?> = _externalError

    fun refreshExternal() = viewModelScope.launch {
        runCatching { healthConnect.readOthers() }
            .onSuccess { _external.value = it; _externalError.value = null }
            .onFailure { _externalError.value = "Couldn't read Health Connect. ${it.message.orEmpty()}" }
    }

    /** Undecided records, each with the RepWise entry it appears to repeat. */
    val external: StateFlow<List<ExternalItem>> = combine(_external, db.food().observeAll(), finishedWorkouts,
        db.weighIns().observeAll(), db.external().choices()) { records, foods, workouts, weights, choices ->
        val zone = ZoneId.systemDefault()
        val decided = (choices.map { it.id } + foods.filterNot { it.deleted }.mapNotNull { it.externalId } +
            weights.mapNotNull { it.externalId }).toSet()
        val mine = foods.filterNot { it.deleted || it.planned }
        records.filter { it.id !in decided }.map { record ->
            ExternalItem(record, when (record) {
                is ExternalRecord.Food -> {
                    val theirs = Duplicates.Meal(record.name, record.kcal.roundToInt(), record.at, record.meal)
                    mine.find { Duplicates.sameFood(theirs, Duplicates.Meal(it.name, it.kcal, it.eatenAt, it.meal), zone) }
                        ?.let { "${it.name}, ${it.kcal} cal" }
                }
                is ExternalRecord.Session ->
                    workouts.find { Duplicates.sameWorkout(record.at, record.end, it.startedAt, it.endedAt ?: it.startedAt) }?.title
                        ?: choices.find { !it.ignored && it.minutes > 0 &&
                            Duplicates.sameWorkout(record.at, record.end, it.at, it.at + (it.minutes * 60_000).toLong()) }?.title
                is ExternalRecord.Weight ->
                    if (weights.any { Duplicates.sameWeighIn(record.kg, record.at, it.weightKg, it.measuredAt, zone) })
                        "your weigh-in that day" else null
            })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun count(record: ExternalRecord) = viewModelScope.launch {
        when (record) {
            is ExternalRecord.Food -> db.food().insert(FoodEntry(
                name = record.name.take(80), kcal = record.kcal.roundToInt(), exactKcal = record.kcal,
                proteinG = record.protein, carbsG = record.carbs, fatG = record.fat, meal = record.meal,
                eatenAt = record.at, revision = System.currentTimeMillis(), syncStatus = SyncStatus.SYNCED,
                externalId = record.id,
            ))
            is ExternalRecord.Session -> {
                val minutes = (record.end - record.at) / 60_000.0
                db.external().save(listOf(ExternalChoice(record.id, false, record.at,
                    record.kcal?.roundToInt() ?: Calories.workoutKcal(profile.value.weightKg, minutes),
                    "${record.title} (${record.app})", minutes)))
            }
            is ExternalRecord.Weight -> {
                val newest = db.weighIns().observeAll().first().firstOrNull()?.measuredAt ?: 0
                db.weighIns().insert(WeighIn(weightKg = record.kg, measuredAt = record.at,
                    syncStatus = SyncStatus.SYNCED, externalId = record.id))
                if (record.at > newest) db.profiles().save(profile.value.copy(weightKg = record.kg))
            }
        }
    }

    fun ignore(records: List<ExternalRecord>) = viewModelScope.launch {
        db.external().save(records.map { ExternalChoice(it.id, true) })
    }

    fun uncount(id: String) = viewModelScope.launch { db.external().remove(id) }

    fun restoreIgnored() = viewModelScope.launch { db.external().restoreIgnored() }

    private val lookup = FoodLookup({ profile.value.usdaApiKey.ifBlank { FoodLookup.DEMO_KEY } }, { profile.value.calorieApiKey })

    /** Barcode or text lookup state for the add-food sheet. */
    private val _lookupBusy = MutableStateFlow(false)
    val lookupBusy: StateFlow<Boolean> = _lookupBusy
    private val _lookupMessage = MutableStateFlow<String?>(null)
    val lookupMessage: StateFlow<String?> = _lookupMessage
    private val _searchResults = MutableStateFlow<List<FoodNutrition>>(emptyList())
    val searchResults: StateFlow<List<FoodNutrition>> = _searchResults
    private val _scanned = MutableStateFlow<FoodNutrition?>(null)
    val scanned: StateFlow<FoodNutrition?> = _scanned

    private var lookupJob: kotlinx.coroutines.Job? = null
    private fun runLookup(block: suspend () -> Unit) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch { block() }
    }

    fun lookupBarcode(code: String) = runLookup {
        _lookupBusy.value = true; _lookupMessage.value = null
        val found = lookup.byBarcode(code)
        _scanned.value = found
        if (found == null) _lookupMessage.value = "No match for barcode $code. Enter it manually below."
        _lookupBusy.value = false
    }

    fun searchFood(query: String) = runLookup {
        if (query.isBlank()) { _lookupBusy.value = false; _searchResults.value = emptyList(); return@runLookup }
        _lookupBusy.value = true; _lookupMessage.value = null
        val found = lookup.search(query.trim())
        _searchResults.value = found.foods.rankedFor(found.query)
        _lookupMessage.value = found.warning ?: "Nothing found.".takeIf { _searchResults.value.isEmpty() }
        _lookupBusy.value = false
    }

    fun clearLookup() { lookupJob?.cancel(); _lookupBusy.value = false; _scanned.value = null; _searchResults.value = emptyList(); _lookupMessage.value = null }

    fun setLookupMessage(msg: String?) { _lookupMessage.value = msg }

    fun addPortion(food: FoodNutrition, amount: Double, unit: FoodUnit, meal: String, date: LocalDate) {
        val m = food.macrosFor(amount, unit) ?: return
        addFood(FoodEntry(
            name = listOfNotNull(food.brand, food.name).joinToString(" ").take(80),
            kcal = m.kcal.roundToInt(), exactKcal = m.kcal, servingGrams = food.servingGrams, proteinG = m.proteinG, carbsG = m.carbsG, fatG = m.fatG,
            meal = meal, amount = amount, unit = unit.name, barcode = food.barcode, eatenAt = 0,
        ), date)
    }

    // ---- Weight & profile ----

    val weighIns = db.weighIns().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addWeighIn(kg: Double) = viewModelScope.launch {
        db.weighIns().insert(WeighIn(weightKg = kg, measuredAt = System.currentTimeMillis()))
        db.profiles().save(profile.value.copy(weightKg = kg))
        HealthSyncWorker.enqueue(getApplication())
    }

    fun saveProfile(p: Profile) = viewModelScope.launch { db.profiles().save(p) }

    fun syncNow() = HealthSyncWorker.enqueue(getApplication())

    companion object { const val DAY = 24 * 3_600_000L }
}

fun SetLog.toCore() = LoggedSet(exerciseId, reps, weightKg, completedAt)

fun Profile.unitSystem(): UnitSystem = runCatching { UnitSystem.valueOf(units) }.getOrDefault(UnitSystem.IMPERIAL)

fun Profile.equipmentSet(): Set<Equipment> =
    equipment.split(",").filter { it.isNotBlank() }.map { Equipment.valueOf(it) }.toSet()

fun Profile.targets(): Macros = Calories.dailyTarget(
    Sex.valueOf(sex), weightKg, heightCm, age, ActivityLevel.valueOf(activity), WeightGoal.valueOf(weightGoal)
)

data class ExternalItem(val record: ExternalRecord, val duplicateOf: String?)

data class DiaryDay(val date: LocalDate, val food: List<FoodEntry>, val sessions: List<Workout>, val budget: DayBudget, val selected: Boolean,
    val otherSessions: List<ExternalChoice>)
val Workout.minutes: Double get() = ((endedAt ?: startedAt) - startedAt) / 60_000.0

fun Profile.availableExercises() = ExerciseLibrary.all.filter { it.availableWith(equipmentSet(), floorOnly) }

fun Profile.defaultFocus() = availableExercises().focusOptions().find { it.name == focus } ?: Focus.AUTO
