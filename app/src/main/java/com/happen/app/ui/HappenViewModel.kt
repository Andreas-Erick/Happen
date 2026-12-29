package com.happen.app.ui

import android.app.Application
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.happen.app.HappenApp
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.data.Target
import com.happen.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class DayState(val entries: List<Entry>, val target: Int?)

data class TrendState(
    val weights: List<Weight>,
    val profile: Profile?,
    val proposal: Proposal?,
    val target: Int?,
    /** False while there is too little data since the Goal was set. */
    val enoughData: Boolean,
    /** Energy used per day, worked out from weight and diary, to start a Goal from. Data from before the last Goal counts too. */
    val observed: Int?,
    val expected: LongRange?,
    val signal: WeightSignal?,
    /** Kg above the Kept Weight, once it is enough to mention. */
    val regained: Float?,
)

/** The Supplements to show on a Day: those due, and everything taken. */
data class SupplementRow(val name: String, val supplement: Supplement?, val taken: List<SupplementEntry>)

/** A past Day nobody has yet called complete or incomplete. */
data class UnansweredDay(val day: Long, val entries: List<Entry>)

/** Seven Days up to the chosen one. [days] holds the ones with Entries, without Incomplete Days. */
data class WeekState(val days: Map<Long, List<Entry>>, val supplements: List<SupplementEntry>, val supplementDays: Int) {
    val over: List<OverLimit> = if (supplementDays < MIN_LIMIT_DAYS) emptyList()
        else overLimits(days.values.flatten().map { it.nutrients }, days.size, supplements.flatMap { it.amounts }, supplementDays)

    private companion object { const val MIN_LIMIT_DAYS = 3 } // a limit is about lasting intake
}

/** A Nutrient that is low in what was logged, with the person's own Foods that contain the most of it. */
data class GapState(val gap: NutrientGap, val foods: List<Food>)

sealed interface ScanOutcome {
    val provider: Provider
    data class Done(override val provider: Provider, val result: ScanResult, val count: Int, val first: Boolean) : ScanOutcome
    data class Failed(override val provider: Provider, val problem: EstimateProblem) : ScanOutcome
}

/** A Saved Meal being put together, kept while Foods are picked on other screens. */
data class MealDraft(val meal: SavedMeal, val items: List<Pair<Food, Float>>)

/** Everything Trend shows about the Goal. Without coaching only the weights, the profile and the Target remain. */
internal fun trendState(s: Settings, weights: List<Weight>, entries: List<Entry>, target: Target?, incomplete: Set<Long>, today: Long): TrendState {
    val weighIns = weights.map { WeighIn(it.day, it.kg) }
    val profile = s.profile(weightTrend(weighIns).lastOrNull()?.kg, LocalDate.ofEpochDay(today).year)
    val intake = dailyIntake(entries, incomplete)
    val coached = profile.takeUnless { s.coachingOff }
    val measured = coached?.let { observedMaintenance(it, weighIns, intake, today, s.goalSince) }
    return TrendState(
        weights, profile,
        if (coached == null || target == null || s.adjustmentSnoozedUntil > today) null else propose(coached, s.goal, target.kcal, weighIns, intake, today),
        target?.kcal, measured != null, measured ?: coached?.let { observedMaintenance(it, weighIns, intake, today) },
        coached?.let { expectedDates(it, s.goal, weighIns, today) },
        if (coached == null || target == null) null else weightSignal(coached, s.goal, target.kcal, weighIns, today),
        s.keptWeight?.takeIf { s.direction == Direction.MAINTAIN }?.let { kept -> coached?.let { regained(it, kept, weighIns, today) } },
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class HappenViewModel @JvmOverloads constructor(
    app: Application, saved: SavedStateHandle = SavedStateHandle(), val repo: Repository = (app as HappenApp).repository,
) : AndroidViewModel(app) {
    private val dao = repo.dao

    val settings = repo.store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val providersWithKey = repo.store.providersWithKey.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    // Android brings back the open screen after ending the app, so what that screen is about to log has to come back too
    private val now = saved.getMutableStateFlow("now", today())
    val day = saved.getMutableStateFlow("day", today())
    val slot = saved.getMutableStateFlow("slot", MealSlot.SNACKS)
    val selected = MutableStateFlow<Food?>(null)
    var barcode: String? = null
    private val incomplete = dao.dayMarks().map { all -> all.filterNot { it.complete }.map { it.day }.toSet() }
    val incompleteDays = incomplete.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val dayState: StateFlow<DayState?> = day.flatMapLatest { d ->
        combine(dao.entries(d), dao.target(d)) { entries, target -> DayState(entries, target?.kcal) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val recent = dao.recentFoods().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val meals = dao.meals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val nutrientInfo = flow { emit(repo.bls.nutrients()) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val trend: StateFlow<TrendState?> = now.flatMapLatest { t ->
        combine(repo.store.settings, dao.weights(), dao.entriesBetween(t - 28, t - 1), dao.target(t), incomplete) { s, weights, entries, target, incomplete -> trendState(s, weights, entries, target, incomplete, t) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What to ask "Was this everything?" about: the last Day of the past week with Entries, if there is no answer yet. */
    val unanswered: StateFlow<UnansweredDay?> = now.flatMapLatest { t ->
        combine(dao.lastLoggedDay(t - 7, t - 1), dao.dayMarks()) { last, marks -> last?.takeIf { d -> marks.none { it.day == d } } }
    }.distinctUntilChanged().flatMapLatest { d -> if (d == null) flowOf(null) else dao.entries(d).map { UnansweredDay(d, it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val supplements = dao.supplements().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val supplementRows: StateFlow<List<SupplementRow>> = day.flatMapLatest { d ->
        combine(dao.supplements(), dao.supplementEntries(d, d)) { all, taken ->
            val known = all.map { s -> SupplementRow(s.name, s, taken.filter { it.supplementId == s.id }) }.filter { it.taken.isNotEmpty() || it.supplement!!.isDue(d) }
            val deleted = taken.filter { e -> all.none { it.id == e.supplementId } }.groupBy { it.supplementId }.values.map { SupplementRow(it.first().name, null, it) }
            known + deleted
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Foods logged often for the Meal Slot being filled. */
    val usual = combine(slot, now, ::Pair).flatMapLatest { (s, t) -> dao.usualFoods(s, t - 60) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gaps: StateFlow<List<GapState>> = now.flatMapLatest { t ->
        combine(dao.entriesBetween(t - 28, t - 1), dao.supplementEntries(t - 28, t - 1), trend.filterNotNull(), settings.filterNotNull(), incomplete) { entries, taken, trend, s, incomplete ->
            val profile = trend.profile ?: return@combine emptyList()
            val complete = dailyIntake(entries, incomplete).let { plausibleDays(it) { kcal -> kcal } }.keys
            val days = entries.filter { it.day in complete }.groupBy({ it.day }, { it.nutrients })
            val added = taken.filter { it.day in complete }.map { it.nutrients }
            val reference = references(profile, trend.target ?: maintenanceEstimate(profile), s.losing, s.training) + s.ownTargets.filterKeys { it != Nutrient.KCAL }
            val foods = dao.recentFoods().first()
            nutrientGaps(days, { n -> total(added, n).known?.div(days.size) }, reference.filterKeys { it in GAP_NUTRIENTS }).map { gap ->
                fun usually(f: Food) = (f.per100[gap.nutrient] ?: 0f) * (f.lastAmount ?: 0f) / 100
                GapState(gap, foods.filter { usually(it) >= reference.getValue(gap.nutrient) / 10 }.sortedByDescending(::usually).distinctBy { it.nameEn }.take(3))
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Moves on to the new Day if the app stayed open past midnight. */
    fun refreshToday() {
        val t = today()
        if (now.value == t) return
        if (day.value == now.value) day.value = t
        now.value = t
    }

    /** The last seven Days including the chosen one. Kept ready like [trend], so that the Nutrients tab opens complete. */
    val week: StateFlow<WeekState?> = day.flatMapLatest { endDay ->
        combine(dao.entriesBetween(endDay - 6, endDay), dao.supplementEntries(endDay - 6, endDay), incomplete) { entries, taken, incomplete ->
            WeekState(entries.filter { it.day !in incomplete }.groupBy { it.day }, taken, (entries.map { it.day } + taken.map { it.day }).distinct().size)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val draft = MutableStateFlow<MealDraft?>(null)
    val estimate = MutableStateFlow<List<EstimateLine>?>(null)
    /** The amounts typed for [estimate]. Kept here, because saved with the screen they would return for a later estimate. */
    var estimateTexts: SnapshotStateList<String>? = null
    val estimating = MutableStateFlow(false)
    val estimateMessage = MutableStateFlow<Int?>(null)

    /** The last search in the foods on the phone. */
    var local: Pair<String, List<Food>>? = null

    /** The last branded search, so going back from a Food does not need another request. */
    var online: Pair<String, Lookup<List<Food>>>? = null

    /** Runs here so that rotating the phone neither loses the answer nor allows a second paid request. */
    private fun ask(provider: Provider, event: String, work: suspend (key: String, model: AiModel) -> Int?) {
        if (estimating.value) return
        estimating.value = true
        estimateMessage.value = null
        launch {
            try {
                val key = repo.store.apiKey(provider) ?: throw EstimateException(EstimateProblem.BAD_KEY, "key=unavailable")
                estimateMessage.value = work(key, repo.store.settings.first().model(provider))
            } catch (e: EstimateException) {
                ErrorLog.add("$event $provider model=${settings.value?.model(provider)?.id} ${e.problem} ${e.detail}", e.cause)
                estimateMessage.value = e.problem.message()
            } finally {
                estimating.value = false
            }
        }
    }

    fun requestEstimate(provider: Provider, description: String, photo: () -> String?) = ask(provider, "ai.estimate") { key, model ->
        val found = repo.estimate(provider, model, key, description, withContext(Dispatchers.Default) { photo() })
        if (found.isEmpty()) R.string.no_food_seen else { estimateTexts = null; estimate.value = found; null }
    }

    /** A Supplement read from a label, waiting to be checked. */
    val readLabel = MutableStateFlow<Supplement?>(null)
    private var labelRound = 0

    /** A label still being read belongs to the form it was asked from, not to the next one. */
    fun forgetLabel() { labelRound++; readLabel.value = null; estimateMessage.value = null }

    fun requestLabel(provider: Provider, photos: () -> List<String>) = ask(provider, "ai.label") { key, model ->
        val round = labelRound
        val found = Estimator.readLabel(provider, model, key, withContext(Dispatchers.Default) { photos() })
        if (round != labelRound) null else if (found == null) R.string.no_label_seen else { readLabel.value = found; null }
    }

    val scanning = MutableStateFlow(false)
    /** The outcome of the last model scan, until another provider is chosen. */
    val scan = MutableStateFlow<ScanOutcome?>(null)

    fun scanModels(provider: Provider) {
        if (scanning.value) return
        scanning.value = true
        scan.value = null
        launch {
            try {
                val key = repo.store.apiKey(provider) ?: throw EstimateException(EstimateProblem.BAD_KEY, "key=unavailable")
                val found = AiModels.scan(provider, key)
                repo.store.update { s -> AiModels.apply(s, provider, found).also { scan.value = ScanOutcome.Done(provider, it, found.size, s.modelLists[provider].isNullOrEmpty()) }.settings }
            } catch (e: EstimateException) {
                ErrorLog.add("ai.scan $provider ${e.problem} ${e.detail}", e.cause)
                scan.value = ScanOutcome.Failed(provider, e.problem)
            } finally {
                scanning.value = false
            }
        }
    }

    fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    fun update(change: (Settings) -> Settings) = launch { repo.store.update(change) }

    fun setTarget(kcal: Int) = launch { dao.save(Target(today(), kcal)) }

    fun accept(p: TargetAdjustment) = launch {
        dao.save(Target(today(), p.newTarget))
        repo.store.update { it.copy(adjustmentSnoozedUntil = today() + 7) }
    }
    fun accept(o: PlanOption) = launch {
        dao.save(Target(today(), o.target))
        repo.store.update { it.copy(goalDate = o.date, adjustmentSnoozedUntil = today() + 14) }
    }
    /** The Goal Weight is reached, so from now on the Goal is to keep it. */
    fun accept(p: GoalReached) = launch {
        dao.save(Target(today(), p.maintenance.coerceAtLeast(lowestTarget(repo.store.settings.first().sex ?: Sex.FEMALE))))
        repo.store.update { it.copy(direction = Direction.MAINTAIN, keptWeight = it.goalWeight, goalWeight = null, goalDate = null, goalSince = today()) }
    }
    /** The person is fine with the [trend] as it is now. */
    fun keepWeight(trend: Float) = update { it.copy(keptWeight = trend) }
    fun keepTarget() = update { it.copy(adjustmentSnoozedUntil = today() + if (it.goal.weight == null) 7 else 14) }

    fun mark(day: Long, complete: Boolean) = launch { dao.save(DayMark(day, complete)) }
    fun take(s: Supplement) = day.value.let { d -> launch { repo.take(s, d) } }

    private companion object {
        /** Those with enough data in BLS. Salt, water and fluoride also come from sources nobody logs. */
        val GAP_NUTRIENTS = setOf(
            Nutrient.PROTEIN, Nutrient.FIBRE, Nutrient.ALA, Nutrient.EPA_DHA, Nutrient.VITAMIN_A, Nutrient.VITAMIN_C, Nutrient.VITAMIN_D, Nutrient.VITAMIN_E, Nutrient.VITAMIN_K,
            Nutrient.THIAMIN, Nutrient.RIBOFLAVIN, Nutrient.NIACIN_EQ, Nutrient.VITAMIN_B6, Nutrient.FOLATE, Nutrient.VITAMIN_B12, Nutrient.CALCIUM, Nutrient.IRON,
            Nutrient.MAGNESIUM, Nutrient.ZINC, Nutrient.POTASSIUM,
        )
    }
}
