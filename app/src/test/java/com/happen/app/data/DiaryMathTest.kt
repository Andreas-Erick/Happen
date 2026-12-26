package com.happen.app.data

import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import com.happen.app.domain.combine
import org.junit.Assert.*
import org.junit.Test

class DiaryMathTest {
    private fun kcal(v: Float) = Amounts.of(mapOf(Nutrient.KCAL to v))
    private fun entry(day: Long, nutrients: Amounts) = Entry(day = day, minuteOfDay = 0, slot = MealSlot.LUNCH, kind = EntryKind.ESTIMATE, nameDe = "", nameEn = "", nutrients = nutrients)
    @Test fun aDayWithUnknownEnergyDoesNotCountAsEatingLess() {
        val partly = combine(listOf(kcal(300f), Amounts.of(emptyMap())))
        val days = dailyIntake(listOf(entry(1, kcal(700f)), entry(1, kcal(800f)), entry(2, kcal(700f)), entry(2, Amounts.of(emptyMap())), entry(3, partly)))
        assertEquals(mapOf(1L to 1500), days)
    }
    @Test fun incompleteDaysAreLeftOut() =
        assertEquals(mapOf(1L to 700), dailyIntake(listOf(entry(1, kcal(700f)), entry(2, kcal(900f))), incomplete = setOf(2L)))
    @Test fun shareOfASavedMeal() {
        val meal = SavedMeal(name = "Auflauf", servings = 4f, cookedWeight = 800f)
        assertEquals(0.5f, meal.share(2f, byWeight = false), 0.0001f)
        assertEquals(0.25f, meal.share(200f, byWeight = true), 0.0001f)
    }
}
