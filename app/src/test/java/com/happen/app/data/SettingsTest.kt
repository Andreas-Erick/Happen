package com.happen.app.data

import com.happen.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class SettingsTest {
    private val lose = Settings(direction = Direction.LOSE, kgPerWeek = 0.4f, goalWeight = 70f, goalDate = 20500, goalSince = 20000)
    @Test fun aGoalNeedsBothWeightAndDateAndAnEndWhenMaintaining() {
        assertEquals(Goal(Direction.LOSE, 0.4f, GoalWeight(70f, 20500), 20000), lose.goal)
        assertNull(lose.copy(goalWeight = null).goal.weight); assertNull(lose.copy(goalDate = null).goal.weight)
        assertEquals(Goal(Direction.MAINTAIN, 0f, null, 20000), lose.copy(direction = Direction.MAINTAIN).goal)
    }
    @Test fun nobodyIsLosingWhileCoachingIsOff() {
        assertTrue(lose.losing); assertFalse(lose.copy(coachingOff = true).losing); assertFalse(lose.copy(direction = Direction.GAIN).losing)
    }
    @Test fun theWeightIsRememberedFromWhenMaintainingStarted() {
        val keep = lose.copy(direction = Direction.MAINTAIN)
        assertEquals(72f, keep.keeping(72f).keptWeight); assertEquals(72f, keep.keeping(72f).keeping(75f).keptWeight)
        assertNull(keep.keeping(72f).copy(direction = Direction.LOSE).keeping(75f).keptWeight)
        assertNull(keep.keeping(72f).copy(coachingOff = true).keeping(75f).keptWeight); assertNull(keep.keeping(null).keptWeight)
    }
    @Test fun trainingDoesNotCountWhileCoachingIsOff() {
        assertFalse(lose.training); assertTrue(lose.copy(strengthTraining = true).training); assertFalse(lose.copy(strengthTraining = true, coachingOff = true).training)
    }
    @Test fun aProfileNeedsEveryAnswer() {
        val s = Settings(sex = Sex.FEMALE, birthYear = 1990, heightCm = 170f)
        assertEquals(Profile(Sex.FEMALE, 36, 170f, 65f, Activity.LOW), s.profile(65f, 2026))
        listOf(s.copy(sex = null), s.copy(birthYear = null), s.copy(heightCm = null)).forEach { assertNull(it.profile(65f, 2026)) }; assertNull(s.profile(null, 2026))
    }
}
