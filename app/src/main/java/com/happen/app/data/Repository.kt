package com.happen.app.data

import androidx.room.withTransaction
import com.happen.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

fun slotFor(minuteOfDay: Int): MealSlot = when (minuteOfDay) {
    in 4 * 60 until 10 * 60 + 30 -> MealSlot.BREAKFAST
    in 11 * 60 until 15 * 60 -> MealSlot.LUNCH
    in 17 * 60 + 30 until 22 * 60 -> MealSlot.DINNER
    else -> MealSlot.SNACKS
}

fun today(): Long = LocalDate.now().toEpochDay()

/** Where and when a new Entry goes. */
data class Place(val day: Long, val slot: MealSlot)

/** A reviewed line of an AI estimate. [bls] is the matching Food, if one fits. */
data class EstimateLine(val seen: EstimatedFood, val bls: Food?, val grams: Float, val useBls: Boolean = bls != null) {
    val per100 get() = if (useBls && bls != null) bls.per100 else seen.per100
}

class Repository(val db: HappenDatabase, val bls: BlsFoods, val off: OpenFoodFacts, val store: SettingsStore) {
    val dao = db.dao()

    suspend fun search(text: String): List<Food> = withContext(Dispatchers.Default) {
        val query = SearchQuery(text)
        val saved = dao.searchableFoods().mapNotNull { f ->
            val name = SearchName(listOfNotNull(f.nameDe, f.brand).joinToString(" "), listOfNotNull(f.nameEn, f.brand).joinToString(" "), f.nameRo, f.searchNames.split(','))
            name.score(query)?.let { it - 50 to f }
        }
        val matches = bls.names().mapNotNull { n -> n.name.score(query)?.let { it to n } }.sortedBy { it.first }.take(40)
        ensureActive() // more has been typed in the meantime
        val kept = dao.keptBlsFoods(matches.map { it.second.code }).associateBy { it.externalId }
        val generic = matches.map { (score, n) -> score to (kept[n.code] ?: bls.load(n)) }
        // a BLS Food with a Search Name can be found in both lists
        (saved + generic).sortedBy { it.first }.map { it.second }.distinctBy { if (it.source == Source.BLS) it.externalId else it.id }.take(50)
    }

    /** Stores the Food if needed and returns it with its id. */
    suspend fun keep(food: Food): Food {
        if (food.id != 0L) return food
        val existing = food.externalId?.let { dao.find(food.source, it) } ?: return food.copy(id = dao.insert(food))
        return existing.copy(nameDe = food.nameDe, nameEn = food.nameEn, nameRo = food.nameRo, brand = food.brand, per100 = food.per100, liquid = food.liquid, packServing = food.packServing)
            .also { dao.update(it) }
    }

    suspend fun byBarcode(code: String): Lookup<Food> {
        (dao.find(Source.OWN, code) ?: dao.find(Source.OPEN_FOOD_FACTS, code))?.let { return Lookup.Found(it) }
        return when (val r = off.product(code)) { is Lookup.Found -> Lookup.Found(keep(r.value)); else -> r }
    }

    suspend fun logFood(food: Food, amount: Float, place: Place) {
        val f = keep(food)
        dao.save(entry(place, EntryKind.FOOD, f.nameDe, f.nameEn, f.per100.scaled(amount / 100f)).copy(nameRo = f.nameRo, foodId = f.id, amount = amount, unit = if (f.liquid) "ml" else "g"))
        dao.markUsed(f.id, amount, System.currentTimeMillis())
    }

    suspend fun quickAdd(name: String, known: Map<Int, Float>, place: Place) =
        dao.save(entry(place, EntryKind.QUICK_ADD, name, name, Amounts.of(known)))

    /** [share] is the part of the whole Saved Meal that was eaten. */
    suspend fun logMeal(meal: MealWithItems, amounts: Map<Long, Float>, share: Float, amount: Float, unit: String, place: Place) {
        val parts = meal.items.map { it.food.per100.scaled((amounts[it.item.id] ?: it.item.amount) / 100f) }
        dao.save(entry(place, EntryKind.SAVED_MEAL, meal.meal.name, meal.meal.name, combine(parts).scaled(share)).copy(mealId = meal.meal.id, amount = amount, unit = unit))
        dao.markMealUsed(meal.meal.id, System.currentTimeMillis())
    }

    suspend fun logEstimate(lines: List<EstimateLine>, place: Place) = dao.insertEntries(lines.map {
        val names = if (it.useBls && it.bls != null) it.bls.nameDe to it.bls.nameEn else it.seen.nameDe to it.seen.nameEn
        entry(place, EntryKind.ESTIMATE, names.first, names.second, it.per100.scaled(it.grams / 100f)).copy(nameRo = it.bls?.nameRo?.takeIf { _ -> it.useBls }.orEmpty(), amount = it.grams, unit = "g")
    })

    /** Foods kept by version 1.2 or older have no Romanian name yet. Past Entries stay as they are. */
    suspend fun addRomanianNames() = dao.withoutRomanianName().forEach { f -> bls.romanianName(f.externalId)?.let { dao.setRomanianName(f.id, it) } }

    /** Logs one Dose, or [dose] units. */
    suspend fun take(supplement: Supplement, day: Long, dose: Float = supplement.dose) {
        val now = LocalTime.now()
        val amounts = supplement.amounts.map { it.scaled(dose / supplement.per) }
        dao.save(SupplementEntry(day = day, minuteOfDay = now.hour * 60 + now.minute, supplementId = supplement.id, name = supplement.name, unit = supplement.unit, dose = dose, amounts = amounts, nutrients = amounts.toAmounts()))
    }

    suspend fun changeDose(entry: SupplementEntry, dose: Float) {
        val factor = dose / entry.dose
        dao.save(entry.copy(dose = dose, amounts = entry.amounts.map { it.scaled(factor) }, nutrients = entry.nutrients.scaled(factor)))
    }

    private fun entry(place: Place, kind: EntryKind, de: String, en: String, nutrients: Amounts): Entry {
        val now = LocalTime.now()
        return Entry(day = place.day, minuteOfDay = now.hour * 60 + now.minute, slot = place.slot, kind = kind, nameDe = de, nameEn = en, nutrients = nutrients)
    }

    suspend fun saveMeal(meal: SavedMeal, items: List<Pair<Food, Float>>) = db.runInTx {
        val id = if (meal.id == 0L) dao.save(meal) else meal.id.also { dao.save(meal) }
        dao.deleteItems(id)
        dao.insertItems(items.map { (food, amount) -> SavedMealItem(mealId = id, foodId = keep(food).id, amount = amount) })
    }

    suspend fun estimate(provider: Provider, model: AiModel, key: String, description: String, jpegBase64: String?): List<EstimateLine> =
        Estimator.estimate(provider, model, key, description, jpegBase64).map { seen ->
            val match = withContext(Dispatchers.Default) {
                val name = SearchQuery(seen.nameDe)
                bls.names().mapNotNull { n -> n.name.score(name)?.let { it to n } }.sortedBy { it.first }.take(8)
                    .map { bls.load(it.second) }.firstOrNull { Estimator.plausible(it.per100, seen.per100) }
            }
            EstimateLine(seen, match, seen.grams)
        }

    suspend fun weightNow(): Float? = dao.weights().first().maxByOrNull { it.day }?.kg
}

private suspend fun HappenDatabase.runInTx(block: suspend () -> Unit) = withTransaction { block() }

/** Energy eaten per Day. Incomplete Days are left out, and so are Days with an unknown amount, because their total is only a lower bound. */
fun dailyIntake(entries: List<Entry>, incomplete: Set<Long> = emptySet()): Map<Long, Int> = entries.filter { it.day !in incomplete }.groupBy { it.day }.mapNotNull { (day, list) ->
    val t = total(list.map { it.nutrients }, Nutrient.KCAL)
    if (t.unknownFoods > 0) null else t.known?.let { day to it.toInt() }
}.toMap()

/** The part of the whole Saved Meal that [amount] is: grams of the cooked weight, or servings. */
fun SavedMeal.share(amount: Float, byWeight: Boolean): Float = amount / (cookedWeight.takeIf { byWeight } ?: servings)
