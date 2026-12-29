package com.happen.app.data

import com.happen.app.domain.Activity
import com.happen.app.domain.Direction
import com.happen.app.domain.Sex
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.TimeZone
import com.happen.app.domain.Amounts
import com.happen.app.domain.LabelUnit
import com.happen.app.domain.UpperLimit
import com.happen.app.ui.WeekState
import com.happen.app.domain.Nutrient
import com.happen.app.domain.StatedAmount
import com.happen.app.domain.Substance
import com.happen.app.domain.toAmounts
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val food = Food(1, Source.OWN, null, "Brot", "Bread", per100 = Amounts.of(mapOf(Nutrient.KCAL to 250f)))
    private val entry = Entry(1, 20000, 485, MealSlot.BREAKFAST, EntryKind.FOOD, "=Brot, \"dunkel\"", "Bread", 1, null, 50f, "g", food.per100.scaled(0.5f))
    private val backup = Backup(settings = Settings(ownTargets = mapOf(Nutrient.PROTEIN to 120f)), foods = listOf(food), portions = emptyList(), entries = listOf(entry), meals = emptyList(), mealItems = emptyList(), weights = listOf(Weight(20000, 80f)), targets = emptyList())

    @Test fun roundTrip() {
        val b = Backup.decode(backup.encode())!!
        assertEquals(backup.settings, b.settings)
        assertEquals(125f, b.entries.single().nutrients[Nutrient.KCAL])
        assertNull(b.entries.single().nutrients[Nutrient.IRON])
    }
    private val stated = listOf(StatedAmount(Substance.ZINC, amount = 10f, unit = LabelUnit.MG), StatedAmount(name = "=Creatine", amount = 3f, unit = LabelUnit.G))
    private val taken = SupplementEntry(1, 20000, 490, 5, "Multi", DoseUnit.CAPSULE, 2f, stated, stated.toAmounts())
    @Test fun supplementsSurviveTheRoundTrip() {
        val full = backup.copy(supplements = listOf(Supplement(5, "Multi", DoseUnit.CAPSULE, 2f, 2f, stated, 0b11)), supplementEntries = listOf(taken), dayMarks = listOf(DayMark(20000, false)),
            settings = Settings(goalWeight = 75f, goalDate = 20500, goalSince = 20000, coachingOff = true, strengthTraining = true, keptWeight = 72f))
        val b = Backup.decode(full.encode())!!
        assertEquals(full.supplements, b.supplements); assertEquals(full.dayMarks, b.dayMarks); assertEquals(full.settings, b.settings)
        assertEquals(stated, b.supplementEntries.single().amounts); assertEquals(10f, b.supplementEntries.single().nutrients[Nutrient.ZINC])
        listOf(taken.copy(day = 1_000_000), taken.copy(dose = 0f), taken.copy(minuteOfDay = -1), taken.copy(amounts = listOf(stated[0].copy(amount = -1f)))).forEach {
            assertNull("$it", Backup.decode(full.copy(supplementEntries = listOf(it)).encode()))
        }
    }
    @Test fun anImpossibleKeptWeightIsDropped() =
        assertNull(Backup.decode(backup.copy(settings = Settings(keptWeight = -1f)).encode())!!.settings.keptWeight)
    @Test fun csvListsSupplementsAsTheirOwnRows() {
        val info = listOf(NutrientInfo(Nutrient.ZINC, "", "Zinc", "mg", "", ""))
        val rows = csv(listOf(entry), info, listOf(taken)).lines()
        assertEquals("date,time,meal_slot,kind,name_de,name_en,amount,unit,Zinc [mg],other", rows[0])
        assertTrue(rows[1], rows[1].endsWith(",50.0,g,,"))
        assertEquals("2024-10-04,08:10,,supplement,Multi,Multi,2.0,capsule,10.0,'=Creatine 3.0 g", rows[2])
    }
    @Test fun rejectsOtherFiles() {
        assertNull(Backup.decode("{}")); assertNull(Backup.decode("hello")); assertNull(Backup.decode(backup.copy(app = "other").encode()))
        assertNull(Backup.decode(backup.copy(format = 99).encode()))
    }
    @Test fun csvKeepsUnknownBlankAndNeutralisesFormulas() {
        val info = listOf(NutrientInfo(Nutrient.KCAL, "", "Energy", "kcal", "", ""), NutrientInfo(Nutrient.IRON, "", "Iron", "mg", "", ""))
        val row = csv(listOf(entry), info).lines()[1]
        assertTrue(row, row.startsWith("2024-10-04,08:05,breakfast,food,\"'=Brot, \"\"dunkel\"\"\",Bread,50.0,g,"))
        assertTrue(row, row.endsWith(",125.0,"))
    }
    @Test fun slotsFollowTheClock() {
        assertEquals(MealSlot.BREAKFAST, slotFor(8 * 60)); assertEquals(MealSlot.LUNCH, slotFor(12 * 60))
        assertEquals(MealSlot.SNACKS, slotFor(16 * 60)); assertEquals(MealSlot.DINNER, slotFor(19 * 60)); assertEquals(MealSlot.SNACKS, slotFor(60))
    }
    @Test fun readsABackupWrittenByVersion1() {
        val raw = ByteBuffer.allocate(Nutrient.COUNT * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(Nutrient.COUNT) { raw.putFloat(if (it == Nutrient.KCAL) 250f else Float.NaN) }
        val a = Base64.getEncoder().encodeToString(raw.array())
        val b = Backup.decode("""{"app":"happen","format":1,
            "settings":{"accent":"ROTKOHL","listView":true,"provider":"GEMINI","models":{"GEMINI":{"id":"g","name":"G","effort":false,"endsOn":"2027-01-01"}},"sex":"FEMALE","birthYear":1990,"heightCm":170.0,
                "postmenopausal":true,"activity":"ACTIVE","direction":"LOSE","kgPerWeek":0.4,"ownTargets":{"3":120.0},"adjustmentSnoozedUntil":20001},
            "foods":[{"id":1,"source":"OWN","externalId":"40","nameDe":"Brot","nameEn":"Bread","brand":"B","per100":"$a","liquid":true,"packServing":30.0,"lastAmount":50.0,"lastUsedAt":9}],
            "portions":[{"id":2,"foodId":1,"label":"Scheibe","amount":45.0}],
            "entries":[{"id":3,"day":20000,"minuteOfDay":485,"slot":"SNACKS","kind":"SAVED_MEAL","nameDe":"Brot","nameEn":"Bread","foodId":1,"mealId":4,"amount":50.0,"unit":"g","nutrients":"$a"}],
            "meals":[{"id":4,"name":"M","servings":4.0,"cookedWeight":800.0,"lastUsedAt":9}],"mealItems":[{"id":5,"mealId":4,"foodId":1,"amount":400.0}],
            "weights":[{"day":20000,"kg":80.5}],"targets":[{"fromDay":19000,"kcal":2100}]}""")!!
        assertEquals(Settings(accent = "ROTKOHL", listView = true, provider = Provider.GEMINI, models = mapOf(Provider.GEMINI to AiModel("g", "G", endsOn = "2027-01-01")), sex = Sex.FEMALE,
            birthYear = 1990, heightCm = 170f, postmenopausal = true, activity = Activity.ACTIVE, direction = Direction.LOSE, kgPerWeek = 0.4f, ownTargets = mapOf(Nutrient.PROTEIN to 120f), adjustmentSnoozedUntil = 20001), b.settings)
        val f = b.foods.single(); val e = b.entries.single()
        assertEquals(250f, f.per100[Nutrient.KCAL]); assertNull(f.per100[Nutrient.IRON]); assertEquals(250f, e.nutrients[Nutrient.KCAL])
        assertEquals(Food(1, Source.OWN, "40", "Brot", "Bread", "B", f.per100, true, 30f, 50f, 9), f)
        assertEquals(Entry(3, 20000, 485, MealSlot.SNACKS, EntryKind.SAVED_MEAL, "Brot", "Bread", 1, 4, 50f, "g", e.nutrients), e)
        assertEquals(listOf(Portion(2, 1, "Scheibe", 45f)), b.portions)
        assertEquals(listOf(SavedMeal(4, "M", 4f, 800f, 9)), b.meals); assertEquals(listOf(SavedMealItem(5, 4, 1, 400f)), b.mealItems)
        assertEquals(listOf(Weight(20000, 80.5f)), b.weights); assertEquals(listOf(Target(19000, 2100)), b.targets)
    }
    @Test fun csvNamesEveryColumn() = assertEquals(
        "date,time,meal_slot,kind,name_de,name_en,amount,unit,\"Fat, total [g]\"", csv(emptyList(), listOf(NutrientInfo(Nutrient.FAT, "Fett", "Fat, total", "g", "", ""))),
    )
    @Test fun slotsChangeOnTheMinute() = assertEquals(
        listOf(MealSlot.SNACKS, MealSlot.BREAKFAST, MealSlot.BREAKFAST, MealSlot.SNACKS, MealSlot.SNACKS, MealSlot.LUNCH, MealSlot.LUNCH, MealSlot.SNACKS, MealSlot.SNACKS, MealSlot.DINNER, MealSlot.DINNER, MealSlot.SNACKS),
        listOf(239, 240, 629, 630, 659, 660, 899, 900, 1049, 1050, 1319, 1320).map(::slotFor),
    )
    @Test fun aDayFollowsTheLocalClock() {
        val before = TimeZone.getDefault()
        fun todayIn(zone: String): Long { TimeZone.setDefault(TimeZone.getTimeZone(zone)); return today() }
        try {
            val west = todayIn("Etc/GMT+12"); val east = todayIn("Pacific/Kiritimati") // 26 hours apart, so never the same date
            assertTrue("$west $east", east > west)
        } finally { TimeZone.setDefault(before) }
    }
    @Test fun rejectsDaysTheAppCannotShow() {
        assertNotNull(Backup.decode(backup.encode()))
        listOf(9_000_000_000_000_000_000, -1_000_000, 1_000_000).forEach { day ->
            assertNull("weight $day", Backup.decode(backup.copy(weights = listOf(Weight(day, 80f))).encode()))
            assertNull("entry $day", Backup.decode(backup.copy(entries = listOf(entry.copy(day = day))).encode()))
            assertNull("target $day", Backup.decode(backup.copy(targets = listOf(Target(day, 2000))).encode()))
        }
        assertNull(Backup.decode(backup.copy(entries = listOf(entry.copy(minuteOfDay = 1440))).encode()))
        assertNull(Backup.decode(backup.copy(meals = listOf(SavedMeal(1, "M", servings = 0f))).encode()))
    }
    @Test fun dropsSettingsTheAppCannotShow() {
        val good = AiModel("g", "G", endsOn = "2027-01-01"); val bad = AiModel("b", "B", endsOn = "soon")
        val s = Settings(models = mapOf(Provider.CLAUDE to bad, Provider.GEMINI to good), modelLists = mapOf(Provider.CLAUDE to listOf(bad, good)), heightCm = 0f, birthYear = -5, ownTargets = mapOf(Nutrient.PROTEIN to 120f, 999 to 1f, Nutrient.IRON to -1f))
        val r = Backup.decode(backup.copy(settings = s).encode())!!.settings
        assertEquals(mapOf(Provider.GEMINI to good), r.models); assertEquals(listOf(good), r.modelLists[Provider.CLAUDE])
        assertNull(r.heightCm); assertNull(r.birthYear); assertEquals(mapOf(Nutrient.PROTEIN to 120f), r.ownTargets)
    }
    @Test fun impossibleAmountsBecomeUnknown() {
        val bytes = food.per100.toBytes()
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putFloat(Nutrient.IRON * 4, Float.POSITIVE_INFINITY).putFloat(Nutrient.ZINC * 4, -3f)
        val a = Amounts.fromBytes(bytes)
        assertNull(a[Nutrient.IRON]); assertNull(a[Nutrient.ZINC]); assertEquals(250f, a[Nutrient.KCAL])
    }
    @Test fun csvNeutralisesEveryTextCell() {
        val row = csv(listOf(entry.copy(nameDe = "\t=1+1", nameEn = "\r=1+1", unit = "=1,2")), emptyList())
        assertTrue(row, row.endsWith(",'\t=1+1,\"'\r=1+1\",50.0,\"'=1,2\""))
    }

    private val zinc = StatedAmount(Substance.ZINC, amount = 10f, unit = LabelUnit.MG)
    private val empty = Backup(settings = Settings(), foods = emptyList(), portions = emptyList(), entries = emptyList(), meals = emptyList(), mealItems = emptyList(), weights = emptyList(), targets = emptyList())
    @Test fun rejectsAmountsAndMarksTheAppCannotShow() {
        val s = Supplement(name = "Zinc", amounts = listOf(zinc))
        listOf(
            empty.copy(supplements = listOf(s.copy(dose = 0f))), empty.copy(supplements = listOf(s.copy(per = 0f))), empty.copy(supplements = listOf(s.copy(amounts = listOf(zinc.copy(amount = -1f))))),
            empty.copy(dayMarks = listOf(DayMark(1_000_000, false))), empty.copy(weights = listOf(Weight(20000, 0f))), empty.copy(targets = listOf(Target(20000, 0))),
        ).forEach { assertNull("$it", Backup.decode(it.encode())) }
        assertNotNull(Backup.decode(empty.copy(supplements = listOf(s)).encode()))
    }
    @Test fun dropsAnImpossibleGoalAndKeepsTheTargetForEpaAndDha() {
        fun restored(s: Settings) = Backup.decode(empty.copy(settings = s).encode())!!.settings
        assertNull(restored(Settings(goalWeight = 5f)).goalWeight); assertNull(restored(Settings(goalDate = 1_000_000)).goalDate)
        val own = mapOf(Nutrient.EPA_DHA to 0.5f)
        assertEquals(own, restored(Settings(ownTargets = own)).ownTargets)
    }
    @Test fun aLimitNeedsThreeDaysWithSupplements() {
        val taken = SupplementEntry(1, 20000, 490, 5, "Zinc", DoseUnit.CAPSULE, 1f, listOf(zinc.copy(amount = 200f)), listOf(zinc.copy(amount = 200f)).toAmounts())
        assertTrue(WeekState(emptyMap(), listOf(taken), 2).over.isEmpty())
        assertEquals(listOf(UpperLimit.ZINC), WeekState(emptyMap(), listOf(taken), 3).over.map { it.limit })
    }
}
