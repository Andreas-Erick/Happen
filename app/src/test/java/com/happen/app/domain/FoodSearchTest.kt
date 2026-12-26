package com.happen.app.domain

import org.junit.Assert.*
import org.junit.Test

class FoodSearchTest {
    private val foods = listOf(
        "Haferflockenplätzchen" to "Oatmeal biscuits",
        "Hafer Flocken" to "Oat flakes",
        "Bananen im Ausbackteig frittiert" to "Bananas in frying batter deep-fried",
        "Banane roh" to "Banana raw",
        "Speisequark Magerstufe, Magerquark < 10 % Fett i. Tr." to "Quark < 10 % fat in dry matter",
        "Weißbrot" to "White bread",
    ).map { SearchName(it.first, it.second) }

    private fun search(q: String) = foods.mapNotNull { f -> f.score(q)?.let { f to it } }.sortedBy { it.second }.map { it.first.de }

    @Test fun ignoresSpacesInCompoundWords() = assertEquals("Hafer Flocken", search("haferflocken").first())
    @Test fun findsEnglishNames() = assertEquals("Hafer Flocken", search("oat flakes").first())
    @Test fun prefersSimpleFoods() = assertEquals("Banane roh", search("banane").first())
    @Test fun matchesInsideCompounds() = assertEquals(1, search("magerquark").size)
    @Test fun wordsInAnyOrder() = assertEquals(listOf("Banane roh"), search("roh banane"))
    @Test fun foldsSpecialLetters() {
        assertEquals(listOf("Weißbrot"), search("weissbrot"))
        assertEquals("Haferflockenplätzchen", search("platzchen").first())
    }
    @Test fun findsRomanianNamesWithAndWithoutDiacritics() {
        val egg = SearchName("Ei roh", "Egg raw", "Ouă", listOf("ou"))
        val cabbage = SearchName("Weißkohl", "White cabbage", "Varză", listOf("varză albă"))
        listOf("ouă", "oua", "OU").forEach { assertNotNull(it, egg.score(it)) }
        listOf("varză albă", "varza alba").forEach { assertNotNull(it, cabbage.score(it)) }
        val potato = SearchName("Kartoffel", "Potato", "x", listOf("ștîr țață")) // comma below, and the older cedilla letters
        assertNotNull(potato.score("ştîr ţaţă")); assertNotNull(potato.score("stir tata"))
    }
    @Test fun romanianAndOwnNamesDoNotMatchInsideWords() {
        val sour = SearchName("Sauerteig", "Leaven", "aluat nou", listOf("couscous"))
        assertNull(sour.score("ou")); assertNotNull(sour.score("nou")); assertNotNull(sour.score("alu"))
    }
    @Test fun aBlankRomanianNameMatchesNothing() = assertNull(SearchName("Brot", "Bread", "", listOf("", " ")).score("x"))
    @Test fun noMatch() = assertTrue(search("pizza").isEmpty())
    @Test fun blankMatchesNothing() = assertTrue(search("  ").isEmpty())
    @Test fun closerMatchesComeFirst() {
        val byRank = listOf("Reis", "Reis Kleie", "Reismehl", "Gekochter Reis", "Milchreis")
        val ranked = byRank.reversed().map { SearchName(it, "x") }.sortedBy { it.score("reis") }.map { it.de }
        assertEquals(byRank, ranked)
    }
    @Test fun aLongNameStaysInItsRank() =
        assertTrue(SearchName("Reis " + "mit Gemüse ".repeat(20), "x").score("reis")!! < SearchName("Reismehl", "x").score("reis")!!)
}
