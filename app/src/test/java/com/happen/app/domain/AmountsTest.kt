package com.happen.app.domain

import org.junit.Assert.*
import org.junit.Test

class AmountsTest {
    private fun of(vararg pairs: Pair<Int, Float>) = Amounts.of(pairs.toMap())

    @Test fun unknownIsNotZero() {
        val a = of(Nutrient.KCAL to 100f)
        assertNull(a[Nutrient.MAGNESIUM])
        assertEquals(0f, of(Nutrient.MAGNESIUM to 0f)[Nutrient.MAGNESIUM])
    }

    @Test fun totalCountsFoodsWithoutData() {
        val t = total(listOf(of(Nutrient.IRON to 2f), of(Nutrient.IRON to 3f), of(Nutrient.KCAL to 9f)), Nutrient.IRON)
        assertEquals(5f, t.known)
        assertEquals(1, t.unknownFoods)
        assertEquals(3, t.foods)
    }

    @Test fun totalIsUnknownWhenNothingHasData() {
        assertNull(total(listOf(of(), of()), Nutrient.IRON).known)
    }

    @Test fun combiningKeepsKnownPartButMarksItIncomplete() {
        val meal = combine(listOf(of(Nutrient.IRON to 2f), of(Nutrient.KCAL to 50f)))
        assertEquals(2f, meal[Nutrient.IRON])
        assertTrue(meal.isIncomplete(Nutrient.IRON))
        assertEquals(1, total(listOf(meal), Nutrient.IRON).unknownFoods)
        assertNull(meal[Nutrient.ZINC])
    }

    @Test fun scalingKeepsUnknownAndIncomplete() {
        val meal = combine(listOf(of(Nutrient.IRON to 2f), of())).scaled(0.5f)
        assertEquals(1f, meal[Nutrient.IRON])
        assertTrue(meal.isIncomplete(Nutrient.IRON))
        assertNull(meal[Nutrient.ZINC])
    }

    @Test fun bytesRoundTrip() {
        val a = combine(listOf(of(Nutrient.IRON to 2f, Nutrient.KCAL to 7f), of(Nutrient.KCAL to 1f)))
        val b = Amounts.fromBytes(a.toBytes())
        assertEquals(8f, b[Nutrient.KCAL])
        assertFalse(b.isIncomplete(Nutrient.KCAL))
        assertTrue(b.isIncomplete(Nutrient.IRON))
        assertNull(b[Nutrient.ZINC])
    }
    @Test fun epaAndDhaAreOnlyKnownTogether() {
        val both = of(Nutrient.EPA to 0.1f, Nutrient.DHA to 0.2f)
        assertEquals(0.3f, both[Nutrient.EPA_DHA]!!, 0.0001f)
        assertNull(of(Nutrient.EPA to 0.1f)[Nutrient.EPA_DHA]); assertNull(of(Nutrient.DHA to 0.2f)[Nutrient.EPA_DHA])
        assertTrue(combine(listOf(both, of(Nutrient.EPA to 1f)))[Nutrient.EPA_DHA] != null)
        assertTrue(combine(listOf(both, of(Nutrient.EPA to 1f))).isIncomplete(Nutrient.EPA_DHA))
        assertTrue(combine(listOf(both, of(Nutrient.DHA to 1f))).isIncomplete(Nutrient.EPA_DHA))
        assertFalse(combine(listOf(both, both)).isIncomplete(Nutrient.EPA_DHA))
    }
    /** Stored entries, backups and bls.db all use this layout: 138 little-endian floats, then the incomplete flags. */
    @Test fun storedLayoutNeverChanges() {
        val bytes = combine(listOf(of(Nutrient.KJ to 1f, Nutrient.KCAL to 1f), of(Nutrient.KJ to 1f))).toBytes()
        assertEquals(138 * 4 + 1, bytes.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0x40, 0, 0, 0x80.toByte(), 0x3F), bytes.copyOf(8))
        assertEquals(2, bytes.last().toInt()) // only energy in kcal is incomplete
    }
}
