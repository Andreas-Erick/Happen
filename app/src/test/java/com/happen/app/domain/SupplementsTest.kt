package com.happen.app.domain

import com.happen.app.data.Supplement
import org.junit.Assert.*
import org.junit.Test

class SupplementsTest {
    private fun of(s: Substance, amount: Float, unit: LabelUnit) = listOf(StatedAmount(s, amount = amount, unit = unit))
    private fun check(expected: Float, a: Amounts, nutrient: Int) = assertEquals(expected, a[nutrient]!!, expected * 0.0001f)

    @Test fun convertsInternationalUnits() {
        val d = of(Substance.VITAMIN_D3, 1000f, LabelUnit.IU).toAmounts()
        check(25f, d, Nutrient.VITAMIN_D); check(25f, d, 16); assertNull(d[17])
        check(1500f, of(Substance.VITAMIN_A, 5000f, LabelUnit.IU).toAmounts(), Nutrient.RETINOL)
        check(268f, of(Substance.VITAMIN_E, 400f, LabelUnit.IU).toAmounts(), Nutrient.VITAMIN_E)
        check(180f, of(Substance.VITAMIN_E_SYNTHETIC, 400f, LabelUnit.IU).toAmounts(), Nutrient.VITAMIN_E)
    }
    @Test fun folicAcidCountsMoreThanFoodFolate() {
        val a = of(Substance.FOLIC_ACID, 400f, LabelUnit.UG).toAmounts()
        check(400f, a, Nutrient.FOLIC_ACID); check(680f, a, Nutrient.FOLATE)
    }
    @Test fun betaCaroteneIsNotRetinol() {
        val a = of(Substance.BETA_CAROTENE, 6f, LabelUnit.MG).toAmounts()
        check(6000f, a, 13); check(1000f, a, Nutrient.VITAMIN_A); assertNull(a[Nutrient.RETINOL])
    }
    @Test fun usesTheUnitsOfTheFoodTable() {
        check(1400f, of(Substance.VITAMIN_B6, 1.4f, LabelUnit.MG).toAmounts(), Nutrient.VITAMIN_B6)
        check(1000f, of(Substance.COPPER, 1f, LabelUnit.MG).toAmounts(), Nutrient.COPPER)
        check(0.3f, of(Substance.EPA, 300f, LabelUnit.MG).toAmounts(), Nutrient.EPA)
        check(400f, of(Substance.MAGNESIUM, 0.4f, LabelUnit.G).toAmounts(), Nutrient.MAGNESIUM)
        check(2.5f, of(Substance.SODIUM, 1000f, LabelUnit.MG).toAmounts(), Nutrient.SALT)
    }
    @Test fun theSameSubstanceTwiceIsAddedAndTheRestStaysUnknown() {
        val a = (of(Substance.VITAMIN_K1, 50f, LabelUnit.UG) + of(Substance.VITAMIN_K2, 75f, LabelUnit.UG)).toAmounts()
        check(125f, a, Nutrient.VITAMIN_K); assertNull(a[Nutrient.IRON])
    }
    @Test fun substancesWithoutANutrientAreAddedByName() {
        val creatine = StatedAmount(name = "Creatine", amount = 3f, unit = LabelUnit.G)
        val list = listOf(creatine, creatine.copy(name = "creatine ", amount = 500f, unit = LabelUnit.MG), StatedAmount(name = "Lactobacillus", amount = 10f, unit = LabelUnit.BILLION)) +
            of(Substance.SELENIUM, 55f, LabelUnit.UG) + of(Substance.ZINC, 10f, LabelUnit.MG)
        val rest = list.withoutNutrient()
        assertEquals(listOf(3.5f, 10f, 55f), rest.map { it.amount }); assertEquals(LabelUnit.G, rest.first().unit)
        assertNull(list.toAmounts()[Nutrient.KCAL])
    }
    @Test fun onlyWeightUnitsAreOfferedWithoutAConversion() {
        assertFalse(LabelUnit.IU in Substance.ZINC.units); assertTrue(LabelUnit.IU in Substance.VITAMIN_D3.units)
        assertTrue(Substance.entries.all { it.usual in it.units })
    }
    @Test fun totalsKeepSayingWhatIsUnknown() {
        val food = listOf(Amounts.of(emptyMap()), Amounts.of(mapOf(Nutrient.IRON to 2f)))
        assertEquals(NutrientTotal(16f, 1, 2), total(food, Nutrient.IRON).plus(14f))
        assertEquals(NutrientTotal(null, 2, 2), total(food, Nutrient.ZINC).plus(null))
        assertEquals(NutrientTotal(14f, 0, 0), total(emptyList(), Nutrient.IRON).plus(14f))
    }

    @Test fun limitsCompareTheAverageDay() {
        val zinc = List(7) { of(Substance.ZINC, 20f, LabelUnit.MG) }.flatten()
        val food = List(7) { Amounts.of(mapOf(Nutrient.ZINC to 6f)) }
        val over = overLimits(food, 7, zinc, 7).single()
        assertEquals(UpperLimit.ZINC, over.limit); assertEquals(26.0, over.average, 0.001)
        assertTrue(overLimits(food, 7, zinc.take(6), 7).isEmpty()) // 6 + 17.1
        assertTrue(overLimits(emptyList(), 0, of(Substance.ZINC, 25f, LabelUnit.MG), 1).isEmpty()) // exactly the limit
    }
    @Test fun limitsForAddedFormsLeaveFoodOut() {
        val food = listOf(Amounts.of(mapOf(Nutrient.MAGNESIUM to 600f, Nutrient.FOLIC_ACID to 2000f)))
        assertTrue(overLimits(food, 1, emptyList(), 1).isEmpty())
        assertEquals(listOf(UpperLimit.MAGNESIUM), overLimits(food, 1, of(Substance.MAGNESIUM, 300f, LabelUnit.MG), 1).map { it.limit })
    }
    @Test fun carotenePlantsDoNotTouchTheRetinolLimit() =
        assertTrue(overLimits(emptyList(), 0, of(Substance.BETA_CAROTENE, 60f, LabelUnit.MG), 1).isEmpty())
    @Test fun theTwoKindsOfNiacinHaveTheirOwnLimit() {
        assertTrue(overLimits(emptyList(), 0, of(Substance.NICOTINAMIDE, 500f, LabelUnit.MG), 1).isEmpty())
        assertEquals(listOf(UpperLimit.NICOTINIC_ACID), overLimits(emptyList(), 0, of(Substance.NICOTINIC_ACID, 16f, LabelUnit.MG), 1).map { it.limit })
        assertEquals(listOf(UpperLimit.SELENIUM), overLimits(emptyList(), 0, of(Substance.SELENIUM, 300f, LabelUnit.UG), 1).map { it.limit })
    }

    @Test fun scheduleFollowsTheWeekday() {
        val s = Supplement(name = "D3", unit = com.happen.app.data.DoseUnit.ML, amounts = emptyList(), weekdays = 0b0000101) // Monday and Wednesday
        val monday = java.time.LocalDate.of(2026, 12, 28).toEpochDay()
        assertEquals(listOf(true, false, true, false, false, false, false), (0L..6L).map { s.isDue(monday + it) })
        assertTrue((0L..6L).all { s.copy(weekdays = Supplement.EVERY_DAY).isDue(monday + it) }); assertFalse(s.copy(weekdays = 0).isDue(monday))
    }

    @Test fun gapsNeedTwoWeeksAndKnownAmounts() {
        val reference = mapOf(Nutrient.IRON to 10f, Nutrient.ZINC to 10f, Nutrient.CALCIUM to 900f)
        fun days(n: Int, food: Amounts) = (1L..n).associateWith { listOf(food) }
        val food = Amounts.of(mapOf(Nutrient.KCAL to 2000f, Nutrient.IRON to 5f, Nutrient.ZINC to 7f))
        val none = { _: Int -> null as Float? }
        assertTrue(nutrientGaps(days(13, food), none, reference).isEmpty())
        assertEquals(listOf(NutrientGap(Nutrient.IRON, 0.5f)), nutrientGaps(days(14, food), none, reference)) // calcium is unknown, zinc is close enough
        assertTrue(nutrientGaps(days(14, food), { if (it == Nutrient.IRON) 4f else null }, reference).isEmpty())
        val mostlyUnknown = days(14, food).mapValues { it.value + Amounts.of(mapOf(Nutrient.KCAL to 300f)) }
        assertTrue(nutrientGaps(mostlyUnknown, none, reference).isEmpty())
    }

    /** The units are those of the component table in bls.db. */
    @Test fun oneMilligramOfEverySubstanceLandsInTheUnitBlsUses() {
        val micrograms = mapOf(
            Substance.VITAMIN_A to Nutrient.RETINOL, Substance.BETA_CAROTENE to 13, Substance.VITAMIN_B6 to Nutrient.VITAMIN_B6, Substance.BIOTIN to Nutrient.BIOTIN,
            Substance.FOLIC_ACID to Nutrient.FOLIC_ACID, Substance.VITAMIN_B12 to Nutrient.VITAMIN_B12, Substance.VITAMIN_D3 to Nutrient.VITAMIN_D, Substance.VITAMIN_D2 to Nutrient.VITAMIN_D,
            Substance.VITAMIN_K1 to Nutrient.VITAMIN_K, Substance.VITAMIN_K2 to Nutrient.VITAMIN_K, Substance.CHROMIUM to 53, Substance.COPPER to Nutrient.COPPER,
            Substance.FLUORIDE to Nutrient.FLUORIDE, Substance.IODINE to Nutrient.IODINE, Substance.MANGANESE to Nutrient.MANGANESE, Substance.MOLYBDENUM to Nutrient.MOLYBDENUM,
        )
        val milligrams = mapOf(
            Substance.VITAMIN_B1 to Nutrient.THIAMIN, Substance.VITAMIN_B2 to Nutrient.RIBOFLAVIN, Substance.NICOTINAMIDE to Nutrient.NIACIN_EQ, Substance.NICOTINIC_ACID to Nutrient.NIACIN_EQ,
            Substance.PANTOTHENIC_ACID to Nutrient.PANTOTHENIC, Substance.VITAMIN_C to Nutrient.VITAMIN_C, Substance.VITAMIN_E to Nutrient.VITAMIN_E, Substance.VITAMIN_E_SYNTHETIC to Nutrient.VITAMIN_E,
            Substance.CALCIUM to Nutrient.CALCIUM, Substance.CHLORIDE to 41, Substance.IRON to Nutrient.IRON, Substance.MAGNESIUM to Nutrient.MAGNESIUM, Substance.PHOSPHORUS to Nutrient.PHOSPHORUS,
            Substance.POTASSIUM to Nutrient.POTASSIUM, Substance.SODIUM to Nutrient.SODIUM, Substance.ZINC to Nutrient.ZINC,
        )
        val grams = mapOf(Substance.EPA to Nutrient.EPA, Substance.DHA to Nutrient.DHA, Substance.ALA to Nutrient.ALA, Substance.FIBRE to Nutrient.FIBRE)
        listOf(micrograms to 1000f, milligrams to 1f, grams to 0.001f).forEach { (all, expected) ->
            all.forEach { (s, n) -> assertEquals("$s", expected, of(s, 1f, LabelUnit.MG).toAmounts()[n]!!, expected * 0.0001f) }
        }
        assertEquals(Substance.entries.filter { it.into.isNotEmpty() }.toSet(), micrograms.keys + milligrams.keys + grams.keys)
        assertEquals(25f, of(Substance.VITAMIN_D2, 1000f, LabelUnit.IU).toAmounts()[Nutrient.VITAMIN_D]!!, 0.001f)
    }

    /** As EFSA states them, so a limit in the wrong unit is noticed. */
    @Test fun everyLimitStartsJustAboveItsAmount() {
        val limits = mapOf(
            UpperLimit.RETINOL to of(Substance.VITAMIN_A, 3000f, LabelUnit.UG), UpperLimit.VITAMIN_D to of(Substance.VITAMIN_D3, 100f, LabelUnit.UG), UpperLimit.VITAMIN_E to of(Substance.VITAMIN_E, 300f, LabelUnit.MG),
            UpperLimit.VITAMIN_B6 to of(Substance.VITAMIN_B6, 12f, LabelUnit.MG), UpperLimit.FOLIC_ACID to of(Substance.FOLIC_ACID, 1000f, LabelUnit.UG), UpperLimit.NICOTINAMIDE to of(Substance.NICOTINAMIDE, 900f, LabelUnit.MG),
            UpperLimit.NICOTINIC_ACID to of(Substance.NICOTINIC_ACID, 10f, LabelUnit.MG), UpperLimit.CALCIUM to of(Substance.CALCIUM, 2500f, LabelUnit.MG), UpperLimit.MAGNESIUM to of(Substance.MAGNESIUM, 250f, LabelUnit.MG),
            UpperLimit.ZINC to of(Substance.ZINC, 25f, LabelUnit.MG), UpperLimit.IODINE to of(Substance.IODINE, 600f, LabelUnit.UG), UpperLimit.COPPER to of(Substance.COPPER, 5f, LabelUnit.MG),
            UpperLimit.MOLYBDENUM to of(Substance.MOLYBDENUM, 600f, LabelUnit.UG), UpperLimit.IRON to of(Substance.IRON, 40f, LabelUnit.MG), UpperLimit.MANGANESE to of(Substance.MANGANESE, 8f, LabelUnit.MG),
            UpperLimit.FLUORIDE to of(Substance.FLUORIDE, 3.3f, LabelUnit.MG), UpperLimit.SELENIUM to of(Substance.SELENIUM, 255f, LabelUnit.UG), UpperLimit.BORON to of(Substance.BORON, 10f, LabelUnit.MG),
        )
        fun over(stated: List<StatedAmount>) = overLimits(emptyList(), 0, stated, 1).map { it.limit }
        limits.forEach { (limit, stated) ->
            assertEquals("$limit", emptyList<UpperLimit>(), over(stated)); assertEquals("$limit", listOf(limit), over(stated.map { it.scaled(1.01f) }))
        }
        assertEquals(UpperLimit.entries.toSet(), limits.keys)
        assertEquals(setOf(UpperLimit.IRON, UpperLimit.MANGANESE, UpperLimit.FLUORIDE), UpperLimit.entries.filter { it.safeLevel }.toSet())
    }
    @Test fun foodsAndSupplementsHaveTheirOwnNumberOfDays() {
        val food = List(2) { Amounts.of(mapOf(Nutrient.ZINC to 15f)) }
        assertEquals(30.0, overLimits(food, 2, List(4) { of(Substance.ZINC, 15f, LabelUnit.MG) }.flatten(), 4).single().average, 0.001)
        assertEquals(30.0, overLimits(food, 2, of(Substance.ZINC, 15f, LabelUnit.MG), 1).single().average, 0.001)
    }

    private fun gaps(foods: List<Amounts>, reference: Map<Int, Float>) = nutrientGaps((1L..14L).associateWith { foods }, { null }, reference)
    @Test fun gapsAreTheThreeLowestPerDay() {
        val half = Amounts.of(mapOf(Nutrient.KCAL to 1000f, Nutrient.IRON to 3f, Nutrient.ZINC to 1f, Nutrient.CALCIUM to 2f, Nutrient.IODINE to 3.4f, Nutrient.COPPER to 3.5f))
        val reference = listOf(Nutrient.IRON, Nutrient.ZINC, Nutrient.CALCIUM, Nutrient.IODINE, Nutrient.COPPER).associateWith { 10f }
        assertEquals(listOf(NutrientGap(Nutrient.ZINC, 0.2f), NutrientGap(Nutrient.CALCIUM, 0.4f), NutrientGap(Nutrient.IRON, 0.6f)), gaps(listOf(half, half), reference)) // two Foods a Day
        assertEquals(listOf(Nutrient.IODINE), gaps(listOf(half, half), reference.filterKeys { it == Nutrient.IODINE || it == Nutrient.COPPER }).map { it.nutrient }) // 68 % is low, 70 % is not
    }
    @Test fun gapsStaySilentWhenTheDataHasHoles() {
        val iron = mapOf(Nutrient.IRON to 10f)
        val known = Amounts.of(mapOf(Nutrient.KCAL to 900f, Nutrient.IRON to 1f))
        fun without(kcal: Float) = Amounts.of(mapOf(Nutrient.KCAL to kcal))
        assertEquals(1, gaps(listOf(known, without(100f)), iron).size); assertTrue(gaps(listOf(known, without(110f)), iron).isEmpty()) // at most a tenth of the energy
        assertTrue(gaps(listOf(known, Amounts.of(emptyMap())), iron).isEmpty())
        assertTrue(gaps(listOf(combine(listOf(known, without(10f)))), iron).isEmpty()) // known only in part
    }
}
