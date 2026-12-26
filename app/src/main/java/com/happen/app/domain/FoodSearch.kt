package com.happen.app.domain

import java.text.Normalizer

private val marks = Regex("\\p{Mn}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

fun fold(text: String): String =
    Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(marks, "")

/** What was typed, prepared once and then compared with every name. */
class SearchQuery(text: String) {
    internal val words = fold(text).split(separators).filter { it.isNotEmpty() }
    internal val whole = words.joinToString("")
    internal val start = words.joinToString(" ") + " "
}

/**
 * A Food's names, prepared for search. German joins words together, so German and English names also match inside a word.
 * Romanian names and Search Names match from the start of a word only, or short ones like "ou" would find half the list.
 */
class SearchName(val de: String, val en: String, val ro: String = "", more: List<String> = emptyList()) {
    private val names = (listOf(de, en) + listOf(ro).plus(more).filter { it.isNotBlank() }).map { fold(it).replace(separators, " ").trim() }
    private val joined = names.map { it.replace(" ", "") }

    fun score(query: String): Int? = score(SearchQuery(query))

    /** Lower is better. Null means no match. */
    fun score(query: SearchQuery): Int? {
        if (query.words.isEmpty()) return null
        return names.indices.mapNotNull { i ->
            val base = when {
                joined[i] == query.whole -> 0
                names[i].startsWith(query.start) -> 100
                joined[i].startsWith(query.whole) -> 200
                query.words.all { w -> names[i].startsWith(w) || " $w" in names[i] } -> 300
                i < 2 && query.words.all { it in joined[i] } -> 400
                else -> return@mapNotNull null
            }
            base + names[i].length.coerceAtMost(99)
        }.minOrNull()
    }
}
