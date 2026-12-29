package com.happen.app.domain

import org.junit.Assert.*
import org.junit.Test

class ReferencesTest {
    private val man = Profile(Sex.MALE, 30, 180f, 80f, Activity.MODERATE)
    private val woman = man.copy(sex = Sex.FEMALE)

    @Test fun convertsToTheUnitsBlsUses() {
        val r = references(man, 2000)
        assertEquals(1600f, r[Nutrient.COPPER])     // 1.6 mg, BLS uses µg
        assertEquals(1700f, r[Nutrient.VITAMIN_B6]) // 1.7 mg, BLS uses µg
        assertEquals(0.25f, r[Nutrient.EPA_DHA])    // 250 mg, BLS uses g
    }
    @Test fun dependsOnSexAndAge() {
        assertEquals(350f, references(man, 2000)[Nutrient.MAGNESIUM])
        assertEquals(300f, references(woman, 2000)[Nutrient.MAGNESIUM])
        assertEquals(1000f, references(man.copy(age = 24), 2000)[Nutrient.CALCIUM])
        assertEquals(950f, references(man.copy(age = 25), 2000)[Nutrient.CALCIUM])
        assertEquals(16f, references(woman, 2000)[Nutrient.IRON])
        assertEquals(11f, references(woman.copy(postmenopausal = true), 2000)[Nutrient.IRON])
    }
    @Test fun scalesWithEnergyAndWeight() {
        val r = references(man, 2000)
        assertEquals(66.4f, r[Nutrient.PROTEIN]!!, 0.01f)
        assertEquals(0.1f * 2000 / 238.83f, r[Nutrient.THIAMIN]!!, 0.001f)
        assertEquals(8.89f, r[Nutrient.LINOLEIC]!!, 0.01f)
    }
    @Test fun fluorideStaysAtTheSafeLevel() = assertEquals(3300f, references(man, 2000)[Nutrient.FLUORIDE])
    @Test fun losingWeightRaisesProtein() {
        assertEquals(112f, references(man, 2000, losing = true)[Nutrient.PROTEIN]!!, 0.01f) // 1.4 * 80
        assertEquals(113.4f, references(man.copy(weightKg = 120f), 2000, losing = true)[Nutrient.PROTEIN]!!, 0.01f) // BMI 25 is 81 kg
    }
    @Test fun strengthTrainingRaisesProteinForEveryGoal() {
        listOf(true, false).forEach { assertEquals(128f, references(man, 2000, losing = it, training = true)[Nutrient.PROTEIN]!!, 0.01f) } // 1.6 * 80
        assertEquals(129.6f, references(man.copy(weightKg = 120f), 2000, training = true)[Nutrient.PROTEIN]!!, 0.01f) // BMI 25 is 81 kg
    }
    @Test fun noneForChildren() = assertTrue(references(man.copy(age = 17), 2000).isEmpty())

    @Test fun theOtherReferencesUseBlsUnitsToo() {
        val r = references(man, 2000)
        assertEquals(3000f, r[Nutrient.MANGANESE]); assertEquals(65f, r[Nutrient.MOLYBDENUM]); assertEquals(150f, r[Nutrient.IODINE]) // µg
        assertEquals(110f, r[Nutrient.VITAMIN_C]); assertEquals(95f, references(man.copy(sex = Sex.FEMALE), 2000)[Nutrient.VITAMIN_C]) // mg
        assertEquals(1.6f * 2000 / 238.83f, r[Nutrient.NIACIN_EQ]!!, 0.001f)
    }
}
