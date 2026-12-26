package com.happen.app.ui

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class NumbersTest {
    @Test fun readsDecimalCommaAndPoint() {
        assertEquals(1.5f, parseNumber(" 1,5 ")); assertEquals(1.5f, parseNumber("1.5")); assertEquals(0f, parseNumber("0"))
        listOf("", "abc", "-1", "NaN", "1.000,5").forEach { assertNull(it, parseNumber(it)) }
    }
    @Test fun refusesNumbersThatCouldGrowToInfinity() {
        listOf("9".repeat(38), "1e38", "10000002").forEach { assertNull(it, parseNumber(it)) }
        assertEquals(10_000_000f, parseNumber("10000000"))
    }
    @Test fun writesNumbersTheLocalWay() {
        assertEquals("1.235", formatNumber(1234.5f, Locale.GERMAN)); assertEquals("1,234.5", formatNumber(1234.5f, Locale.ENGLISH, 1))
        assertEquals("12,3", formatNumber(12.34f, Locale.GERMAN)); assertEquals("0,25", formatNumber(0.25f, Locale.GERMAN)); assertEquals("3", formatNumber(2.5f, Locale.ENGLISH, 0))
    }
}
