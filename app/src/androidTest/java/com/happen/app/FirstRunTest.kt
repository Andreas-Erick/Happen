package com.happen.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.data.Target
import com.happen.app.ui.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** What somebody sees who has never entered anything. */
class FirstRunTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val vm = HappenViewModel(app, repo = Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store))
    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun waitFor(text: String) = rule.waitUntil(5000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    @After fun close() { vm.viewModelScope.cancel(); db.close() }

    @Test fun theFirstScreenExplainsTheTargetAndLeadsToIt() {
        var opened = false
        rule.setContent { HappenTheme(Accent.ROTKOHL) { DayScreen(vm, {}, {}, {}, { opened = true }) } }
        waitFor(text(R.string.target_why))
        rule.onNodeWithText(text(R.string.set_target)).performClick()
        assertTrue(opened)
    }

    @Test fun daysBeforeTheFirstTargetDoNotAskForOne() {
        runBlocking { db.dao().save(Target(today(), 2000)) }
        vm.day.value = today() - 3
        rule.setContent { HappenTheme(Accent.ROTKOHL) { DayScreen(vm, {}, {}, {}, {}) } }
        waitFor(text(R.string.kcal_eaten))
        rule.onNodeWithText(text(R.string.set_target)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.today)).performClick()
        waitFor(text(R.string.kcal_left))
        assertEquals(today(), vm.day.value)
    }

    @Test fun aSupplementIsTakenWithOneTapAndTakenBackWithAnother() {
        runBlocking { db.dao().save(Supplement(name = "Vitamin D", unit = DoseUnit.CAPSULE, amounts = emptyList())) }
        rule.setContent { HappenTheme(Accent.ROTKOHL) { androidx.compose.foundation.layout.Column { SupplementCard(vm) {} } } }
        waitFor("Vitamin D")
        fun taken() = runBlocking { db.dao().allSupplementEntries() }
        rule.onNode(isToggleable()).assertIsOff().performClick()
        rule.waitUntil(5000) { taken().size == 1 }
        rule.waitUntil(5000) { rule.onAllNodes(isToggleable() and isOn()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isToggleable()).performClick()
        rule.waitUntil(5000) { taken().isEmpty() }
    }

    @Test fun anEstimateWithoutAKeyShowsHowToGetOne() {
        rule.setContent { HappenTheme(Accent.ROTKOHL) { EstimateScreen(vm, {}, {}, {}) } }
        waitFor(text(R.string.key_steps))
        rule.onNodeWithText(text(R.string.api_key)).assertExists()
    }

    @Test fun loggingOnAnotherDaySaysSo() {
        vm.day.value = today() - 1
        rule.setContent { HappenTheme(Accent.ROTKOHL) { QuickAddScreen(vm, null, {}, {}) } }
        waitFor(text(R.string.adds_to, text(R.string.yesterday)))
    }
}
