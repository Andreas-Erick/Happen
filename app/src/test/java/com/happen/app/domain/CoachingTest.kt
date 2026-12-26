package com.happen.app.domain

import org.junit.Assert.*
import org.junit.Test

class CoachingTest {
    private val man = Profile(Sex.MALE, 30, 180f, 80f, Activity.LOW)
    private fun weights(perDay: Double, days: Int = 28, noise: Double = 0.0) =
        (0 until days).map { WeighIn(it.toLong(), (80 + perDay * it + if (it % 2 == 0) noise else -noise).toFloat()) }
    private fun intake(kcal: Int, days: Int = 28) = (0 until days).associate { it.toLong() to kcal }

    @Test fun startsFromFormula() = assertEquals(2492, maintenanceEstimate(man)) // (800+1125-150+5)*1.4
    @Test fun paceSetsDeficit() = assertEquals(1869, startingTarget(man, Goal(Direction.LOSE, 0.5f)).kcal)
    @Test fun refusesTooLowTargets() {
        val t = startingTarget(Profile(Sex.FEMALE, 60, 155f, 55f, Activity.LOW), Goal(Direction.LOSE, 0.5f))
        assertEquals(1200, t.kcal); assertTrue(t.limited)
    }
    @Test fun refusesTooFastLoss() = assertEquals(Refusal.TOO_FAST, checkGoal(man, Goal(Direction.LOSE, 1.0f)))
    @Test fun allowsExactlyTheFastestPace() {
        assertNull(checkGoal(man, Goal(Direction.LOSE, 0.6f))); assertEquals(Refusal.TOO_FAST, checkGoal(man, Goal(Direction.LOSE, 0.61f)))
    }
    @Test fun refusesLossWhenUnderweight() =
        assertEquals(Refusal.UNDERWEIGHT, checkGoal(man.copy(weightKg = 59f), Goal(Direction.LOSE, 0.25f)))
    @Test fun refusesUnderAge() = assertEquals(Refusal.UNDER_18, checkGoal(man.copy(age = 17), Goal(Direction.MAINTAIN, 0f)))

    @Test fun learnsMaintenanceFromData() {
        val m = observedMaintenance(man, weights(-0.05, noise = 0.6), intake(2000), 27)!!
        assertEquals(2436.0, m.toDouble(), 60.0) // 2000 + 0.05 * 8719
    }
    @Test fun needsEnoughData() {
        assertNull(observedMaintenance(man, weights(-0.05, 10), intake(2000, 10), 9))
        assertNull(observedMaintenance(man, weights(-0.05), intake(2000, 8), 27))
    }
    @Test fun changesInSmallSteps() {
        val a = proposeAdjustment(man, Goal(Direction.LOSE, 0.5f), 2300, weights(0.0), intake(2000), 27)!!
        assertEquals(2150, a.newTarget)
    }
    @Test fun noProposalForTinyChange() =
        assertNull(proposeAdjustment(man, Goal(Direction.MAINTAIN, 0f), 2020, weights(0.0), intake(2000), 27))
    @Test fun ignoresBarelyLoggedDays() {
        val m = observedMaintenance(man, weights(0.0), intake(2000) + mapOf(5L to 150, 6L to 200), 27)!!
        assertEquals(2000.0, m.toDouble(), 5.0)
    }
    private val lose = Goal(Direction.LOSE, 0.5f)
    private fun propose(p: Profile, goal: Goal, target: Int) = proposeAdjustment(p, goal, target, weights(0.0), intake(2000), 27)?.newTarget
    @Test fun estimateDependsOnSexAndActivity() {
        assertEquals(2260, maintenanceEstimate(man.copy(sex = Sex.FEMALE))) // (800+1125-150-161)*1.4
        assertEquals(listOf(2492, 2848, 3204, 3560), Activity.entries.map { maintenanceEstimate(man.copy(activity = it)) })
    }
    @Test fun aMeasuredValueReplacesTheFormula() {
        assertEquals(1777, startingTarget(man, Goal(Direction.LOSE, 0.5f), maintenance = 2400).kcal) // 2400 - 623
        assertEquals(2400, startingTarget(man, Goal(Direction.MAINTAIN, 0f), maintenance = 2400).kcal)
    }
    @Test fun gainingAddsEnergy() = assertEquals(3115, startingTarget(man, Goal(Direction.GAIN, 0.5f)).kcal)
    @Test fun menNeverGoBelow1500() {
        assertEquals(EnergyTarget(1500, limited = true), startingTarget(Profile(Sex.MALE, 70, 160f, 55f, Activity.LOW), Goal(Direction.LOSE, 0.4f)))
        assertEquals(1500, propose(man, lose, 1560))
    }
    @Test fun unsafeGoalsGetNoProposal() {
        assertEquals(2150, propose(man, lose, 2300)) // the same data does lead to a proposal
        assertNull(propose(man.copy(age = 17), lose, 2300))
        assertNull(propose(man.copy(weightKg = 59f), Goal(Direction.LOSE, 0.25f), 2300))
        assertNull(propose(man, Goal(Direction.LOSE, 1f), 2300))
    }
    @Test fun limitsHoldAtTheirEdges() {
        val tall = man.copy(heightCm = 200f, weightKg = 74f) // BMI 18.5
        assertNull(checkGoal(tall.copy(age = 18), Goal(Direction.LOSE, 0.25f)))
        assertEquals(Refusal.UNDERWEIGHT, checkGoal(tall.copy(weightKg = 73.9f), Goal(Direction.LOSE, 0.25f)))
        assertNull(checkGoal(man, Goal(Direction.GAIN, 0.4f)))
        assertEquals(Refusal.TOO_FAST, checkGoal(man, Goal(Direction.GAIN, 0.41f)))
        val heavy = man.copy(weightKg = 150f) // 0.75 % would be 1.1 kg
        assertNull(checkGoal(heavy, Goal(Direction.LOSE, 0.9f))); assertEquals(Refusal.TOO_FAST, checkGoal(heavy, Goal(Direction.LOSE, 0.91f)))
    }
    @Test fun stepsAreAtLeast50AndAtMost150() {
        val keep = Goal(Direction.MAINTAIN, 0f)
        assertNull(propose(man, keep, 2049)); assertEquals(2000, propose(man, keep, 2050)); assertEquals(1950, propose(man, keep, 1800))
    }
    @Test fun onlyTheLastFourWeeksCount() =
        assertEquals(2000, observedMaintenance(man, weights(0.0, 60), (0L..59L).associateWith { if (it < 32) 3000 else 2000 }, 59))
    @Test fun needsTwelveWeighInsOverThreeWeeksAndFourteenLoggedDays() {
        fun on(days: Iterable<Int>) = days.map { WeighIn(it.toLong(), 80f) }
        assertNull(observedMaintenance(man, on((6..15) + 27), intake(2000), 27))
        assertNull(observedMaintenance(man, on((7..17) + 27), intake(2000), 27))
        val enough = on((6..16) + 27)
        assertEquals(2000, observedMaintenance(man, enough, intake(2000), 27))
        assertNull(observedMaintenance(man, enough, intake(2000, 13), 27)); assertEquals(2000, observedMaintenance(man, enough, intake(2000, 14), 27))
    }
    @Test fun trendSmoothsDayToDayChangesInAnyOrder() {
        val t = weightTrend(listOf(WeighIn(1, 70f), WeighIn(0, 80f)))
        assertEquals(listOf(0L, 1L), t.map { it.day })
        assertEquals(80f, t[0].kg, 0.001f); assertEquals(79f, t[1].kg, 0.001f)
    }
    @Test fun aGapLetsNewWeightCountMore() =
        assertEquals(73.487f, weightTrend(listOf(WeighIn(0, 80f), WeighIn(10, 70f))).last().kg, 0.001f) // 70 + 10 * 0.9^10

    @Test fun halfAMedianDayIsComplete() =
        assertEquals(setOf(1L, 2L, 3L), plausibleDays(mapOf(1L to 2000, 2L to 2000, 3L to 1000, 4L to 999)) { it }.keys)
}
