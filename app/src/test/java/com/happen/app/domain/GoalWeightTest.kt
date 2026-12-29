package com.happen.app.domain

import org.junit.Assert.*
import org.junit.Test

/** The expected numbers were worked out outside the app from the equations in Hall et al. 2011. */
class GoalWeightTest {
    private val man = Profile(Sex.MALE, 40, 180f, 90f, Activity.MODERATE)
    private val today = 200L
    private fun goal(kg: Float, date: Long, since: Long = 100) = Goal(if (kg < 90) Direction.LOSE else Direction.GAIN, 0f, GoalWeight(kg, date), since)
    private fun weights(from: Double, perDay: Double = 0.0) = (0L..27L).map { WeighIn(today - 27 + it, (from + perDay * it).toFloat()) }
    private val intake = (0L..27L).associate { today - 27 + it to 2928 }
    private fun ask(goal: Goal, target: Int, weights: List<WeighIn> = weights(90.0)) = propose(man, goal, target, weights, intake, today)

    @Test fun aRegainIsMentionedFromTwoKgAboveTheKeptWeight() {
        assertEquals(2f, regained(man, 88f, weights(90.0), today)!!, 0.01f)
        assertNull(regained(man, 88.1f, weights(90.0), today)); assertNull(regained(man, 95f, weights(90.0), today))
    }
    @Test fun aHeavyMorningIsNotARegain() {
        assertNull(regained(man, 88f, weights(88.0).dropLast(1) + WeighIn(today, 92f), today))
        assertNull(regained(man, 88f, listOf(WeighIn(today - 90, 88f), WeighIn(today, 91f)), today)) // the trend is all but the last weigh-in here
    }
    @Test fun oldWeighInsSayNothingAboutARegain() = assertNull(regained(man, 80f, weights(90.0), today + 30))
    @Test fun noWayBackToAnUnhealthyWeightIsSuggested() {
        assertNull(regained(man.copy(weightKg = 62f), 59f, weights(62.0), today)) // BMI 18.5 is 59.94 kg
        assertNull(regained(man.copy(age = 17), 80f, weights(90.0), today)); assertNull(regained(man, 80f, emptyList(), today))
    }

    @Test fun aDateGivesATarget() {
        assertEquals(2928, maintenanceEstimate(man))
        assertEquals(DatePlan(2276, today + 120), datePlan(man, GoalWeight(80f, today + 182), today))
    }
    @Test fun aLaterDateAllowsMoreFood() {
        val targets = listOf(130L, 182L, 365L, 1000L).map { datePlan(man, GoalWeight(80f, today + it), today).target!! }
        assertEquals(targets.sorted(), targets); assertTrue(targets.last() < 2692) // what keeps 80 kg level
    }
    @Test fun anEarlyDateIsRefusedWithTheEarliestRealisticOne() {
        assertEquals(DatePlan(null, today + 120), datePlan(man, GoalWeight(80f, today + 119), today))
        assertNotNull(datePlan(man, GoalWeight(80f, today + 120), today).target)
    }
    @Test fun theEarliestDateStaysAboveTheLowestTarget() {
        val small = Profile(Sex.FEMALE, 60, 155f, 55f, Activity.LOW) // level on 1481, so only 281 kcal to save
        val earliest = datePlan(small, GoalWeight(50f, today), today).earliest!!
        assertTrue(datePlan(small, GoalWeight(50f, earliest), today).target!! in 1200..1205)
    }
    @Test fun someGoalsAreOutOfReachOnTheLowestTarget() =
        assertEquals(DatePlan(null, null), datePlan(Profile(Sex.FEMALE, 70, 150f, 48f, Activity.LOW), GoalWeight(42f, today + 3000), today))
    @Test fun gainingNeedsMoreFood() {
        val light = Profile(Sex.MALE, 30, 180f, 80f, Activity.LOW)
        assertEquals(2698, datePlan(light, GoalWeight(85f, today + 300), today).target)
    }
    @Test fun refusesUnhealthyAndBackwardGoals() {
        assertEquals(Refusal.GOAL_UNDERWEIGHT, checkGoal(man, goal(59.9f, 900))); assertNull(checkGoal(man, goal(60f, 900))) // BMI 18.5 is 59.94 kg
        assertEquals(Refusal.WRONG_SIDE, checkGoal(man, Goal(Direction.LOSE, 0f, GoalWeight(95f, 900))))
        assertEquals(Refusal.WRONG_SIDE, checkGoal(man, Goal(Direction.GAIN, 0f, GoalWeight(90f, 900))))
    }

    @Test fun onPlanThereIsNothingToSuggest() = assertNull(ask(goal(80f, today + 182), 2276))
    @Test fun behindPlanOffersLessFoodOrALaterDate() {
        val p = ask(goal(80f, today + 182), 2400) as DateAdjustment
        assertEquals(listOf(PlanOption(2276, today + 182), PlanOption(2400, today + 240)), p.options)
        assertEquals(2928, p.maintenance)
    }
    @Test fun whenTheDateIsLostOnlyALaterOneIsOffered() {
        assertEquals(listOf(PlanOption(2400, today + 240)), (ask(goal(80f, today + 60), 2400) as DateAdjustment).options)
        val far = (ask(goal(80f, today + 60), 2900) as DateAdjustment).options.single() // 2900 kcal never gets there
        assertEquals(today + 120, far.date); assertTrue("$far", far.target in 1900..2100)
    }
    @Test fun noCorrectionsInTheLastFourWeeks() {
        assertNull(ask(goal(80f, today + 27), 2400)); assertNotNull(ask(goal(80f, today + 28), 2400)); assertNotNull(ask(goal(80f, today - 1), 2400))
    }
    @Test fun reachingTheGoalWeightSuggestsMaintaining() {
        assertEquals(GoalReached(2928), ask(goal(80f, today + 10), 2276, weights(80.0)))
        assertNull(ask(goal(80f, today + 10), 2276, weights(80.4)))
        assertEquals(GoalReached(2692), propose(man, goal(80f, today + 10), 2276, listOf(WeighIn(today, 80f)), emptyMap(), today).let { it as GoalReached }.copy(maintenance = 2692))
    }
    @Test fun theFirstTwoWeeksOfAGoalDoNotCount() {
        assertNull(ask(goal(80f, today + 182, since = today - 34), 2400)); assertNotNull(ask(goal(80f, today + 182, since = today - 35), 2400))
    }

    @Test fun expectedDateIsARangeAroundTheTrend() {
        val range = expectedDates(man, goal(85.65f, today + 200), weights(90.0, -0.05), today)!! // 3 kg left at 0.05 kg a day
        assertTrue("$range", today + 65 in range && range.first >= today + 45 && range.last <= today + 100)
    }
    @Test fun anUncertainDateIsNotShown() {
        assertNull(expectedDates(man, goal(70f, today + 900), weights(90.0, -0.05), today))
        assertNull(expectedDates(man, goal(80f, today + 182), weights(90.0), today))
    }

    @Test fun aStandstillIsOnlyNamedWhenItIsClear() {
        val lose = Goal(Direction.LOSE, 0.5f)
        fun signal(w: List<WeighIn>) = weightSignal(man, lose, 2245, w, today)
        assertEquals(WeightSignal.PLATEAU, signal(weights(90.0)))
        assertNull(signal(weights(90.0, -0.07)))
        val scattered = weights(90.0).mapIndexed { i, w -> w.copy(kg = w.kg + if (i % 2 == 0) 1.5f else -1.5f) }
        assertNull(signal(scattered)) // could be either
        val stalled = weights(90.0).mapIndexed { i, w -> w.copy(kg = 90f - 0.12f * minOf(i, 17)) }
        assertEquals(WeightSignal.WATER, signal(stalled))
    }

    @Test fun aGoalIsOnlyReachedOnARecentWeighInSinceItWasSet() {
        fun reached(day: Long, since: Long = 100) = propose(man, goal(80f, today + 100, since), 2276, listOf(WeighIn(day, 80f)), emptyMap(), today)
        assertEquals(GoalReached(2768), reached(today)) // (800+1125-200+5)*1.6, nothing is overwritten here
        assertNotNull(reached(today - 13)); assertNull(reached(today - 14))
        assertNotNull(reached(today - 5, since = today - 5)); assertNull(reached(today - 6, since = today - 5))
    }
    @Test fun aGainIsReachedFromBelow() {
        assertEquals(GoalReached(2928), ask(goal(95f, today + 10), 3100, weights(95.0))); assertNull(ask(goal(95f, today + 10), 3100, weights(94.6)))
    }
    @Test fun minorsGetNoAdviceOnAGoalWeight() {
        val minor = man.copy(age = 17); val g = goal(80f, today + 182)
        assertNull(propose(minor, g, 2400, weights(80.0), intake, today))
        assertNull(expectedDates(minor, goal(85.65f, today + 200), weights(90.0, -0.05), today))
        assertNull(weightSignal(minor, Goal(Direction.LOSE, 0.5f), 2245, weights(90.0), today))
    }
    @Test fun nothingIsProposedWhileTheSmoothedWeightCatchesUp() = // the line is already below 80 kg, the Weight Trend not yet
        assertNull(ask(goal(80f, today + 182), 2276, weights(82.4, -0.1)))
    @Test fun aTargetThatIsTooLowIsNotOfferedAgain() =
        assertEquals(listOf(PlanOption(2276, today + 182)), (ask(goal(80f, today + 182), 1600) as DateAdjustment).options) // 1600 would be faster than allowed
    @Test fun aPlanChangesFrom50KcalOn() {
        assertNull(ask(goal(80f, today + 182), 2325)); assertNotNull(ask(goal(80f, today + 182), 2326))
    }
    @Test fun expectedDatesFollowTheDirection() {
        assertEquals(today + 49..today + 94, expectedDates(man, goal(85.65f, today + 200), weights(90.0, -0.05), today))
        val gain = expectedDates(man, goal(94.35f, today + 200), weights(90.0, 0.05), today)!!
        assertTrue("$gain", today + 65 in gain)
        assertNull(expectedDates(man, goal(89f, today + 200), weights(90.0, -0.05), today)) // already there
    }
    @Test fun aStandstillIsJudgedByWhatThePlanCanGive() {
        assertEquals(WeightSignal.PLATEAU, weightSignal(man, goal(80f, today + 182), 2276, weights(90.0), today))
        assertNull(weightSignal(man, Goal(Direction.GAIN, 0.25f), 2245, weights(90.0), today))
        val small = Profile(Sex.FEMALE, 60, 155f, 55f, Activity.LOW) // the lowest Target gives only about half the pace
        assertNull(weightSignal(small, Goal(Direction.LOSE, 0.4f), 1200, weights(55.0, -0.01), today))
    }
    @Test fun waterNeedsFiveRecentWeighIns() {
        val stalled = weights(90.0).mapIndexed { i, w -> w.copy(kg = 90f - 0.12f * minOf(i, 17)) }
        fun signal(recent: Int) = weightSignal(man, Goal(Direction.LOSE, 0.5f), 2245, stalled.filter { it.day < today - 9 } + stalled.takeLast(recent), today)
        assertEquals(WeightSignal.WATER, signal(5)); assertNull(signal(4))
    }
    /** Worked out outside the app from the equations in Hall et al. 2011. The last two hit the limits for the share of fat. */
    @Test fun theModelKnowsWomenAndExtremeBodies() {
        assertEquals(1956, datePlan(Profile(Sex.FEMALE, 40, 165f, 75f, Activity.MODERATE), GoalWeight(68f, today + 300), today).target)
        assertEquals(2884, startingTarget(Profile(Sex.MALE, 20, 190f, 60f, Activity.MODERATE), Goal(Direction.GAIN, 0.25f)).kcal)
        assertEquals(2237, datePlan(Profile(Sex.FEMALE, 60, 160f, 160f, Activity.LOW), GoalWeight(140f, today + 365), today).target)
    }
}
