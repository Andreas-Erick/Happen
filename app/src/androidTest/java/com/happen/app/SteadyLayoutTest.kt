package com.happen.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import com.happen.app.ui.*
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Nothing jumps under a finger or loses its place. */
class SteadyLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val vm = HappenViewModel(app, repo = Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store))
    @After fun close() { vm.viewModelScope.cancel(); db.close() }

    @Test fun typingThroughAnInvalidNumberMovesNothing() {
        rule.setContent {
            var text by remember { mutableStateOf("") }
            HappenTheme(Accent.ROTKOHL) { Column { NumberField(text, { text = it }, "Weight", range = 20..400); androidx.compose.material3.Text("below") } }
        }
        fun top() = rule.onNodeWithText("below").getUnclippedBoundsInRoot().top
        val before = top()
        rule.onNode(hasSetTextAction()).performTextInput("7")
        rule.onNodeWithText(rule.activity.getString(R.string.valid_range, "20", "400")).assertExists()
        assertEquals(before, top())
        rule.onNode(hasSetTextAction()).performTextReplacement("74")
        assertEquals(before, top())
    }

    @Test fun goingBackToASearchKeepsThePlaceInTheList() {
        val screen = StateRestorationTester(rule)
        screen.setContent { HappenTheme(Accent.ROTKOHL) { AddScreen(vm, false, {}, {}, {}, {}, {}, {}) } }
        rule.onNode(hasSetTextAction()).performTextInput("a")
        rule.waitUntil(10000) { (vm.local?.second?.size ?: 0) > 30 }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        fun place() = rule.onNode(hasScrollToIndexAction()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        val before = place()
        assertTrue(before > 0)
        screen.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(before, place())
    }

    @Test fun aLoggedEstimateStaysOnScreenUntilTheScreenIsGone() {
        vm.estimate.value = listOf(EstimateLine(EstimatedFood("Suppe", "Suppe", 300f, Amounts.of(mapOf(Nutrient.KCAL to 50f))), null, 300f))
        var open by mutableStateOf(true)
        rule.setContent { HappenTheme(Accent.ROTKOHL) { if (open) EstimateScreen(vm, {}, {}, {}) } }
        rule.onNode(hasText("150", substring = true) and hasClickAction() and !hasSetTextAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Suppe").assertExists()
        open = false
        rule.waitForIdle()
        assertNull(vm.estimate.value)
    }
}
