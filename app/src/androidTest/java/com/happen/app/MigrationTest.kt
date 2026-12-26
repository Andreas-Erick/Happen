package com.happen.app

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.happen.app.data.*
import com.happen.app.data.Target
import com.happen.app.domain.Amounts
import com.happen.app.domain.LabelUnit
import com.happen.app.domain.Nutrient
import com.happen.app.domain.StatedAmount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Fills a database exactly as version 1.2 created it, then opens it with this version. Uses its own file, never the real diary. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"
    @After fun clean() { context.deleteDatabase(name) }

    @Test fun nothingIsLostFromVersion1() = runBlocking {
        context.deleteDatabase(name)
        val schema = InstrumentationRegistry.getInstrumentation().context.assets.open("com.happen.app.data.HappenDatabase/1.json").bufferedReader().readText()
            .let { Json.parseToJsonElement(it).jsonObject.getValue("database").jsonObject }
        val amounts = Amounts.of(mapOf(Nutrient.KCAL to 250f)).toBytes()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile!!.mkdirs() }, null).use { old ->
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { table ->
                fun run(sql: JsonObject) = old.execSQL(sql.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table.getValue("tableName").jsonPrimitive.content))
                run(table); table["indices"]?.jsonArray?.forEach { run(it.jsonObject) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            old.version = 1
            old.execSQL("INSERT INTO food VALUES (1,'OWN','40','Brot','Bread','B',?,1,30.0,50.0,9)", arrayOf(amounts))
            old.execSQL("INSERT INTO portion VALUES (2,1,'Scheibe',45.0)")
            old.execSQL("INSERT INTO saved_meal VALUES (4,'M',4.0,800.0,9)"); old.execSQL("INSERT INTO saved_meal_item VALUES (5,4,1,400.0)")
            old.execSQL("INSERT INTO weight VALUES (20000,80.5)"); old.execSQL("INSERT INTO target VALUES (19000,2100)")
            for (i in 1..500) old.execSQL("INSERT INTO entry VALUES ($i,${19500 + i},485,'SNACKS','FOOD','Brot','Bread',1,NULL,50.0,'g',?)", arrayOf(amounts))
        }
        val db = HappenDatabase.open(context, name)
        try {
            val food = db.dao().allFoods().single()
            assertEquals(Food(1, Source.OWN, "40", "Brot", "Bread", "B", food.per100, true, 30f, 50f, 9, "", ""), food)
            assertEquals(250f, food.per100[Nutrient.KCAL]); assertNull(food.per100[Nutrient.IRON])
            assertEquals(listOf(Portion(2, 1, "Scheibe", 45f)), db.dao().allPortions())
            assertEquals(listOf(SavedMeal(4, "M", 4f, 800f, 9)), db.dao().allMeals()); assertEquals(listOf(SavedMealItem(5, 4, 1, 400f)), db.dao().allItems())
            assertEquals(listOf(Weight(20000, 80.5f)), db.dao().allWeights()); assertEquals(listOf(Target(19000, 2100)), db.dao().allTargets())
            val entries = db.dao().allEntries()
            assertEquals((1L..500L).toList(), entries.map { it.id }); assertEquals((19501L..20000L).toList(), entries.map { it.day })
            assertTrue(entries.all { it.nutrients[Nutrient.KCAL] == 250f && it.nutrients[Nutrient.IRON] == null && it.nameDe == "Brot" && it.nameRo == "" })
            val stated = listOf(StatedAmount(name = "Creatine", amount = 3f, unit = LabelUnit.G)) // the new tables work too
            db.dao().save(Supplement(name = "Creatine", unit = DoseUnit.GRAM, amounts = stated)); db.dao().save(DayMark(20000, false))
            assertEquals(stated, db.dao().supplements().first().single().amounts); assertFalse(db.dao().dayMarks().first().single().complete)
        } finally { db.close() }
    }
}
