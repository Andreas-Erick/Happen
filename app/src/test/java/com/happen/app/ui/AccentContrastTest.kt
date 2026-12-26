package com.happen.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class AccentContrastTest {
    private fun luminance(argb: Long): Double {
        fun channel(shift: Int) = ((argb shr shift) and 0xFF).toDouble() / 255
        fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * linear(channel(16)) + 0.7152 * linear(channel(8)) + 0.0722 * linear(channel(0))
    }
    private fun check(what: String, a: Long, b: Long) {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        val ratio = (hi + 0.05) / (lo + 0.05)
        assertTrue("$what is only %.2f:1".format(ratio), ratio >= 4.5)
    }
    @Test fun everyAccentIsReadable() = Accent.entries.forEach {
        check("${it.name} light on canvas", it.light, Neutral.LIGHT_CANVAS)
        check("${it.name} light button", 0xFFFFFFFF, it.light)
        check("${it.name} dark on card", it.dark, Neutral.DARK_CARD)
        check("${it.name} dark button", it.onDark, it.dark)
    }
    @Test fun mutedTextIsReadable() {
        check("light muted", Neutral.LIGHT_MUTED, Neutral.LIGHT_CANVAS); check("light muted on well", Neutral.LIGHT_MUTED, Neutral.LIGHT_WELL)
        check("dark muted", Neutral.DARK_MUTED, Neutral.DARK_CARD); check("dark muted on well", Neutral.DARK_MUTED, Neutral.DARK_WELL)
    }
}
