package com.happen.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.domain.*
import com.happen.app.ui.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Android can end the app in the background and bring back its screens. Nothing wrong may be saved from them. */
class EndedAppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val made = mutableListOf<HappenViewModel>()
    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        HappenViewModel(app, saved, Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store)).also { made += it }
    private fun text(id: Int) = rule.activity.getString(id)
    private fun tap(id: Int) {
        val button = (hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()
        rule.waitUntil(5000) { rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(button)[0].performClick()
    }
    @After fun close() { made.forEach { it.viewModelScope.cancel() }; db.close() }

    @Test fun theChosenDayAndMealSlotComeBack() {
        val saved = SavedStateHandle()
        viewModel(saved).apply { day.value = today() - 1; slot.value = MealSlot.LUNCH }
        val after = viewModel(saved)
        assertEquals(today() - 1, after.day.value)
        assertEquals(MealSlot.LUNCH, after.slot.value)
    }

    @Test fun anAppEndedYesterdayOpensToday() {
        val after = viewModel(SavedStateHandle(mapOf("now" to today() - 1, "day" to today() - 1)))
        after.refreshToday()
        assertEquals(today(), after.day.value)
    }

    @Test fun aLostSavedMealIsNotLoggedAsEaten() {
        var vm by mutableStateOf(viewModel())
        val screen = StateRestorationTester(rule)
        screen.setContent { HappenTheme(Accent.ROTKOHL) { HappenNavigation(vm, MutableStateFlow(false)) } }
        listOf(R.string.add_food, R.string.saved_meals, R.string.new_meal, R.string.add_ingredient).forEach(::tap)
        rule.onNodeWithText(text(R.string.search_food)).assertExists()
        vm = viewModel()
        screen.emulateSavedInstanceStateRestore()
        rule.waitUntil(5000) { rule.onAllNodesWithText(text(R.string.meals_empty)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(text(R.string.search_food)).assertDoesNotExist()
    }

    @Test fun aNewEstimateStartsWithItsOwnAmounts() {
        fun line(name: String, grams: Float) = EstimateLine(EstimatedFood(name, name, grams, Amounts.of(mapOf(Nutrient.KCAL to 100f))), null, grams)
        var vm by mutableStateOf(viewModel().apply { estimate.value = listOf(line("Reis", 150f)) })
        val screen = StateRestorationTester(rule)
        screen.setContent { HappenTheme(Accent.ROTKOHL) { EstimateScreen(vm, {}, {}, {}) } }
        rule.onNodeWithText("150 kcal").assertExists()
        vm = viewModel()
        screen.emulateSavedInstanceStateRestore()
        rule.runOnIdle { vm.estimate.value = listOf(line("Suppe", 300f), line("Brot", 50f)) }
        rule.onNodeWithText("300 kcal").assertExists()
        rule.onNodeWithText("50").performTextReplacement("80")
        rule.onNodeWithText("80 kcal").assertExists()
    }

    @Test fun takingTwiceInAHurryLogsOneDose() {
        runBlocking { db.dao().save(Supplement(name = "Zink", unit = DoseUnit.TABLET, amounts = emptyList())) }
        val vm = viewModel()
        rule.setContent { HappenTheme(Accent.ROTKOHL) { HappenNavigation(vm, MutableStateFlow(false)) } }
        rule.waitUntil(5000) { vm.dayState.value != null }
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text(R.string.all_supplements)))
        tap(R.string.all_supplements)
        val take = rule.onNode(hasText(text(R.string.take)) and hasClickAction())
        take.assertExists()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        repeat(2) { take.performClick(); rule.mainClock.advanceTimeBy(32) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.waitUntil(5000) { runBlocking { db.dao().allSupplementEntries().isNotEmpty() } }
        assertEquals(1, runBlocking { db.dao().allSupplementEntries().size })
    }

    @Test fun choicesAreReadAsOneOfSeveral() {
        rule.setContent { HappenTheme(Accent.ROTKOHL) { Choices(listOf("a", "b"), "a", { it }) {} } }
        rule.onNodeWithText("a").assertIsSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }
}
