package com.happen.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.happen.app.data.*
import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import com.happen.app.ui.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Rule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancel
import org.junit.Test

class EstimateReviewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val vm = HappenViewModel(app, repo = Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store))
    @After fun close() { vm.viewModelScope.cancel(); db.close() }
    private fun kcal(v: Float) = Amounts.of(mapOf(Nutrient.KCAL to v))

    @Test fun nothingIsLoggedUntilTheReviewedAmountIsConfirmed() {
        vm.day.value = 1
        val rice = Food(source = Source.BLS, externalId = "x", nameDe = "BLS-Reis", nameEn = "BLS-Reis", per100 = kcal(100f))
        vm.estimate.value = listOf(
            EstimateLine(EstimatedFood("Reis", "Reis", 150f, kcal(120f)), rice, 150f),
            EstimateLine(EstimatedFood("Suppe", "Suppe", 300f, Amounts.of(emptyMap())), null, 300f),
        )
        var done = false
        rule.setContent { HappenTheme(Accent.ROTKOHL) { EstimateScreen(vm, {}, {}, { done = true }) } }
        rule.onNodeWithText("150 kcal").assertExists()
        rule.onNodeWithText("? kcal").assertExists() // unknown, not 0
        rule.onNodeWithText("150").performTextReplacement("200")
        rule.onNodeWithText("200 kcal").assertExists()
        runBlocking { assertTrue(vm.repo.dao.entries(1).first().isEmpty()) }
        rule.onNode(hasText("\u2265 200", substring = true) and hasClickAction()).performClick()
        rule.waitUntil(5000) { done && runBlocking { vm.repo.dao.entries(1).first().size == 2 } }
        runBlocking {
            val logged = vm.repo.dao.entries(1).first()
            assertEquals(setOf("BLS-Reis", "Suppe"), logged.map { it.nameDe }.toSet())
            assertTrue(logged.all { it.kind == EntryKind.ESTIMATE })
        }
    }
}
