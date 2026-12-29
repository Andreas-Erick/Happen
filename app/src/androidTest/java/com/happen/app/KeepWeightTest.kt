package com.happen.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.domain.*
import com.happen.app.ui.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Holding a weight after the Goal: the card on Trend and what its buttons do. */
class KeepWeightTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val store = app.repository.store
    private val before = runBlocking { store.settings.first() }
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val vm = HappenViewModel(app, repo = Repository(db, app.repository.bls, OpenFoodFacts(), store))
    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun waitFor(text: String) = rule.waitUntil(5000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun settings() = runBlocking { store.settings.first() }

    @Before fun maintainAt72() = runBlocking {
        store.update { Settings(sex = Sex.MALE, birthYear = 1990, heightCm = 180f, keptWeight = 72f) }
        (0L..9L).forEach { db.dao().save(Weight(today() - it, 75f)) }
    }
    @After fun close() { vm.viewModelScope.cancel(); db.close(); runBlocking { store.update { before } } }

    @Test fun theNewWeightCanBeKept() {
        rule.setContent { HappenTheme(Accent.ROTKOHL) { TrendScreen(vm, {}, {}) } }
        waitFor(text(R.string.regained))
        rule.onNodeWithText(text(R.string.regained_text, formatNumber(3f, java.util.Locale.getDefault(), 1), formatNumber(72f, java.util.Locale.getDefault(), 1))).assertExists()
        rule.onNodeWithText(text(R.string.keep_new_weight)).performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText(text(R.string.regained)).fetchSemanticsNodes().isEmpty() }
        assertEquals(75f, settings().keptWeight!!, 0.01f)
    }

    @Test fun theWayBackOnlyLeavesTheDateToChoose() {
        rule.setContent { HappenTheme(Accent.ROTKOHL) { GoalScreen(vm, wayBack = true) {} } }
        waitFor(text(R.string.goal_weight))
        rule.onNode(hasSetTextAction() and hasText("72")).assertExists()
        rule.onNodeWithText(text(R.string.choose_goal_date)).assertExists()
        assertEquals(Direction.MAINTAIN, settings().direction) // nothing is saved yet
    }
}
