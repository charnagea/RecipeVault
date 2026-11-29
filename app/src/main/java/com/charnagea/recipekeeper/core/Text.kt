package com.charnagea.recipekeeper.core

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")

/** Lowercase without diacritics: "Făină" -> "faina". */
fun String.folded(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** Collapse all whitespace (including non-breaking spaces) to single spaces. */
fun String.squash(): String =
    replace(' ', ' ').replace(' ', ' ').replace("​", "").replace(SPACES, " ").trim()

data class RawLine(val text: String, val isHeader: Boolean = false)

data class RawRecipe(
    val title: String,
    val ingredients: List<RawLine>,
    val steps: List<RawLine>,
    val imageUrl: String = "",
)

/** A finished line: [text] is the cleaned English version, [original] what the page said. */
data class Line(val text: String, val original: String, val isHeader: Boolean = false)

object Urls {
    private val URL = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val BARE = Regex("^[\\w-]+(\\.[\\w-]+)+(/\\S*)?$")

    /** Finds the first link in shared text ("Look at this: https://…"). */
    fun find(text: String): String? {
        URL.find(text)?.let { return it.value.trimEnd('.', ',', ')', ']', '!', '?', ';') }
        val t = text.trim()
        if (BARE.matches(t)) return "https://$t"
        return null
    }
}

object LanguageHints {
    private val ROMANIAN_LETTERS = Regex("[ăĂșȘțȚşŞţŢ]")
    private val ROMANIAN_WORDS = setOf(
        "si", "cu", "se", "pentru", "sau", "din", "apoi", "pana", "faina", "zahar", "oua",
        "unt", "lapte", "sare", "ulei", "adaugam", "amestecam", "lingura", "lingurita", "cana",
    )

    /** Fallback when on-device language detection is unsure. */
    fun looksRomanian(text: String): Boolean {
        if (ROMANIAN_LETTERS.findAll(text).take(3).count() >= 3) return true
        val words = text.folded().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val hits = words.count { it in ROMANIAN_WORDS }
        return hits >= 3 && hits.toDouble() / words.size > 0.06
    }
}
