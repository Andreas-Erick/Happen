package com.happen.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.data.Target
import com.happen.app.domain.Amounts
import com.happen.app.domain.LabelUnit
import com.happen.app.domain.Nutrient
import com.happen.app.domain.StatedAmount
import com.happen.app.domain.Substance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Uses its own database in memory, never the real diary. */
@RunWith(AndroidJUnit4::class)
class DiaryTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val repo = Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store)
    private val place = Place(20000, MealSlot.LUNCH)
    private fun food(kcal: Float) = Food(source = Source.OWN, externalId = null, nameDe = "Brot", nameEn = "Bread", per100 = Amounts.of(mapOf(Nutrient.KCAL to kcal)))
    private suspend fun entries() = db.dao().entries(20000).first()

    @After fun close() = db.close()

    @Test fun editingAFoodLeavesPastEntriesAlone() = runBlocking {
        val food = repo.keep(food(200f))
        repo.logFood(food, 50f, place)
        db.dao().update(food.copy(nameDe = "Neu", per100 = Amounts.of(mapOf(Nutrient.KCAL to 900f))))
        assertEquals("Brot", entries().single().nameDe)
        assertEquals(100f, entries().single().nutrients[Nutrient.KCAL]!!, 0.01f)
    }

    @Test fun savedMealLogsItsShareAndKeepsUnknowns() = runBlocking {
        val food = repo.keep(food(200f))
        repo.saveMeal(SavedMeal(name = "Auflauf", servings = 4f, cookedWeight = 800f), listOf(food to 400f))
        val meal = db.dao().meals().first().single()
        repo.logMeal(meal, emptyMap(), 200f / 800f, 200f, "g", place)
        val entry = entries().single()
        assertEquals(200f, entry.nutrients[Nutrient.KCAL]!!, 0.01f)
        assertNull(entry.nutrients[Nutrient.IRON])
    }

    @Test fun backupBringsEverythingBack() = runBlocking {
        val food = repo.keep(food(200f))
        db.dao().insert(Portion(foodId = food.id, label = "Scheibe", amount = 45f))
        repo.saveMeal(SavedMeal(name = "Auflauf"), listOf(food to 400f))
        repo.logFood(food, 50f, place)
        db.dao().save(Weight(20000, 80f)); db.dao().save(Target(19000, 2000))
        val text = db.export(Settings()).encode()
        repo.logFood(food(90f), 10f, place); repo.saveMeal(SavedMeal(name = "Neu"), listOf(food to 1f))
        db.dao().save(Weight(20001, 70f)); db.dao().save(Target(20001, 1500))
        db.restore(Backup.decode(text)!!)
        assertEquals(text, db.export(Settings()).encode())
        assertEquals(listOf(Weight(20000, 80f)), db.dao().allWeights()); assertEquals(listOf(Target(19000, 2000)), db.dao().allTargets())
    }

    private val zinc = Supplement(name = "Zink", unit = DoseUnit.TABLET, dose = 1f, per = 2f, amounts = listOf(StatedAmount(Substance.ZINC, amount = 20f, unit = LabelUnit.MG)))
    private suspend fun taken() = db.dao().supplementEntries(20000, 20000).first()
    @Test fun aTakenDoseCountsItsShareAndStaysWhenTheSupplementChanges() = runBlocking {
        val id = db.dao().save(zinc)
        val saved = db.dao().supplements().first().single()
        repo.take(saved, 20000)
        assertEquals(10f, taken().single().nutrients[Nutrient.ZINC]!!, 0.01f) // the label is for two tablets
        db.dao().save(saved.copy(name = "Neu", amounts = listOf(StatedAmount(Substance.ZINC, amount = 90f, unit = LabelUnit.MG))))
        assertEquals("Zink", taken().single().name); assertEquals(10f, taken().single().nutrients[Nutrient.ZINC]!!, 0.01f)
        repo.changeDose(taken().single(), 3f)
        assertEquals(30f, taken().single().nutrients[Nutrient.ZINC]!!, 0.01f)
        db.dao().delete(db.dao().supplements().first().single())
        assertEquals(1, taken().size)
        db.dao().delete(taken().single())
        assertTrue(taken().isEmpty())
    }
    @Test fun backupBringsSupplementsBack() = runBlocking {
        db.dao().save(zinc); repo.take(db.dao().supplements().first().single(), 20000); db.dao().save(DayMark(19999, false))
        val text = db.export(Settings()).encode()
        db.dao().delete(taken().single()); db.dao().save(DayMark(19999, true))
        db.restore(Backup.decode(text)!!)
        assertEquals(text, db.export(Settings()).encode()); assertEquals("Zink", taken().single().name)
    }
    @Test fun aBrokenBackupChangesNothing() = runBlocking {
        repo.logFood(food(200f), 50f, place)
        val good = db.export(Settings())
        val broken = good.copy(portions = listOf(Portion(1, foodId = 999, label = "x", amount = 1f)))
        assertTrue(runCatching { db.restore(broken) }.isFailure)
        assertEquals(good.encode(), db.export(Settings()).encode())
    }

    @Test fun aRestoreThatCannotSaveTheSettingsChangesNothing() = runBlocking {
        repo.logFood(food(200f), 50f, place)
        val before = db.export(Settings()).encode()
        assertTrue(runCatching { db.restore(Backup(settings = Settings(), foods = emptyList(), portions = emptyList(), entries = emptyList(), meals = emptyList(), mealItems = emptyList(), weights = emptyList(), targets = emptyList())) { error("full") } }.isFailure)
        assertEquals(before, db.export(Settings()).encode())
    }

    @Test fun searchFindsGermanAndEnglishNames() = runBlocking {
        assertEquals("Hafer Flocken", repo.search("haferflocken").first().nameDe)
        assertEquals("Hafer Flocken", repo.search("oat flakes").first().nameDe)
    }

    @Test fun searchFindsRomanianAndOwnNames() = runBlocking {
        listOf("mămăligă", "mamaliga").forEach { assertEquals(it, "Mămăligă", repo.search(it).first().nameRo) }
        assertTrue(repo.search("ouă").first().nameRo.startsWith("Ou"))
        val kept = repo.keep(repo.search("mamaliga").first())
        db.dao().setSearchNames(kept.id, "terci galben, bunica")
        assertEquals(kept.id, repo.search("bunica").first().id)
        assertEquals("terci galben, bunica", repo.keep(repo.search("polenta").first { it.externalId == kept.externalId }).searchNames)
        assertEquals("terci galben, bunica", repo.keep(repo.bls.load(repo.bls.names().first { it.code == kept.externalId })).searchNames) // using the bundled food again keeps them
    }

    @Test fun aKeyNoHeaderMayContainIsReportedAsBadKey() = runBlocking {
        val error = runCatching { Estimator.estimate(Provider.CLAUDE, AiModels.DEFAULTS.getValue(Provider.CLAUDE), "sk-\u2026abc\n", "Pizza", null) }.exceptionOrNull()
        assertEquals(EstimateProblem.BAD_KEY, (error as EstimateException).problem)
    }

    @Test fun aTargetAppliesFromItsDayUntilTheNext() = runBlocking {
        db.dao().save(Target(100, 2000)); db.dao().save(Target(200, 1800))
        assertEquals(listOf(null, 2000, 2000, 1800, 1800), listOf(99L, 100L, 199L, 200L, 300L).map { db.dao().target(it).first()?.kcal })
    }
    @Test fun editingASavedMealReplacesItsFoodsAndLeavesEntriesAlone() = runBlocking {
        val food = repo.keep(food(200f))
        repo.saveMeal(SavedMeal(name = "Auflauf", servings = 4f), listOf(food to 400f))
        val meal = db.dao().meals().first().single()
        repo.logMeal(meal, mapOf(meal.items.single().item.id to 100f), 0.5f, 2f, "servings", place) // 100 g this time, half of it eaten
        repo.saveMeal(meal.meal.copy(name = "Neu"), listOf(food to 50f))
        assertEquals(listOf(50f), db.dao().meals().first().single().items.map { it.item.amount })
        assertEquals("Auflauf", entries().single().nameDe); assertEquals(100f, entries().single().nutrients[Nutrient.KCAL]!!, 0.01f)
    }
    @Test fun aProductIsStoredOnceAndOwnFoodsWinForTheSameBarcode() = runBlocking {
        fun product(kcal: Float) = food(kcal).copy(source = Source.OPEN_FOOD_FACTS, externalId = "40", liquid = true)
        val first = repo.keep(product(200f)); repo.logFood(first, 30f, place)
        val again = repo.keep(product(250f))
        assertEquals(first.id, again.id); assertEquals(30f, again.lastAmount); assertEquals("ml", entries().single().unit)
        assertEquals(250f, (repo.byBarcode("40") as Lookup.Found).value.per100[Nutrient.KCAL])
        val own = repo.keep(food(90f).copy(externalId = "40"))
        assertEquals(own.id, (repo.byBarcode("40") as Lookup.Found).value.id)
    }
    @Test fun bundledAmountsAreReadCorrectly() = runBlocking {
        assertEquals(348f, repo.search("haferflocken").first().per100[Nutrient.KCAL]!!, 0.5f)
    }

    @Test fun usualFoodsNeedThreeDaysInTheSameMealSlot() = runBlocking {
        val food = repo.keep(food(200f))
        suspend fun usual() = db.dao().usualFoods(MealSlot.LUNCH, 19990).first().map { it.id }
        listOf(place, place, Place(20001, MealSlot.LUNCH), Place(20002, MealSlot.SNACKS)).forEach { repo.logFood(food, 50f, it) }
        assertEquals(emptyList<Long>(), usual()) // three Entries at lunch, but on two Days
        repo.logFood(food, 50f, Place(20002, MealSlot.LUNCH))
        assertEquals(listOf(food.id), usual())
    }
}
