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
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LabelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HappenApp
    private val db = Room.inMemoryDatabaseBuilder(app, HappenDatabase::class.java).build()
    private val vm = HappenViewModel(app, repo = Repository(db, app.repository.bls, OpenFoodFacts(), app.repository.store))
    @After fun close() { vm.viewModelScope.cancel(); db.close() }

    @Test fun aReadLabelFillsTheFormAndIsSavedWithoutTyping() {
        val amounts = listOf(StatedAmount(Substance.VITAMIN_D3, amount = 20f, unit = LabelUnit.UG), StatedAmount(Substance.MAGNESIUM, amount = 150.5f, unit = LabelUnit.MG), StatedAmount(null, "Coenzyme Q10", 30f, LabelUnit.MG))
        var done = false
        rule.setContent { HappenTheme(Accent.ROTKOHL) { SupplementEditor(vm, null, {}, {}) { done = true } } }
        rule.onNodeWithText(rule.activity.getString(R.string.save)).assertIsNotEnabled()
        rule.runOnIdle { vm.readLabel.value = Supplement(name = "Multi Vital", unit = DoseUnit.CAPSULE, dose = 2f, per = 2f, amounts = amounts) }
        rule.onNodeWithText(rule.activity.getString(R.string.check_label)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.save)).performClick()
        rule.waitUntil(5000) { done }
        val saved = runBlocking { db.dao().supplements().first() }.single()
        assertEquals(Supplement(saved.id, "Multi Vital", DoseUnit.CAPSULE, 2f, 2f, amounts, Supplement.EVERY_DAY), saved)
    }
}
