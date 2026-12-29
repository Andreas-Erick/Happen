package com.happen.app.ui

import com.happen.app.data.*
import com.happen.app.data.Target
import com.happen.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class TrendStateTest {
    private val today = 20600L // in 2026
    private val losing = Settings(
        sex = Sex.MALE, birthYear = 1986, heightCm = 180f, activity = Activity.MODERATE,
        direction = Direction.LOSE, goalWeight = 80f, goalDate = today + 182, goalSince = today - 100,
    )
    private fun state(s: Settings) = trendState(
        s, (0L..27L).map { Weight(today - 27 + it, 90f) },
        (1L..28L).map { Entry(day = today - it, minuteOfDay = 0, slot = MealSlot.LUNCH, kind = EntryKind.FOOD, nameDe = "", nameEn = "", nutrients = Amounts.of(mapOf(Nutrient.KCAL to 2928f))) },
        Target(today - 100, 2600), emptySet(), today,
    )
    @Test fun proposesWhenTheTargetNoLongerFits() = state(losing).run {
        assertEquals(DateAdjustment(listOf(PlanOption(2276, today + 182)), 2928), (proposal as DateAdjustment).copy(options = proposal.options.take(1)))
        assertEquals(WeightSignal.PLATEAU, signal); assertEquals(2928, observed); assertTrue(enoughData)
    }
    @Test fun saysNothingWhileCoachingIsOff() = state(losing.copy(coachingOff = true)).run {
        assertNull(proposal); assertNull(signal); assertNull(expected); assertNull(observed)
        assertEquals(2600, target); assertEquals(90f, profile!!.weightKg, 0f)
    }
    @Test fun aRegainOnlyCountsWhileMaintaining() {
        val keeping = losing.copy(direction = Direction.MAINTAIN, keptWeight = 87f)
        assertEquals(3f, state(keeping).regained!!, 0.01f); assertNull(state(keeping.copy(keptWeight = null)).regained)
        assertNull(state(keeping.copy(direction = Direction.LOSE)).regained); assertNull(state(keeping.copy(coachingOff = true)).regained)
    }
    @Test fun keepingTheTargetSilencesTheProposalOnly() {
        val kept = state(losing.copy(adjustmentSnoozedUntil = today + 1))
        assertNull(kept.proposal); assertEquals(WeightSignal.PLATEAU, kept.signal)
        assertNotNull(state(losing.copy(adjustmentSnoozedUntil = today)).proposal)
    }
}
