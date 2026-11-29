package com.charnagea.recipekeeper.core

import com.charnagea.recipekeeper.core.MeasureUnit.*

data class ParsedIngredient(
    val quantity: Double?,
    val max: Double?,          // upper end of a range like "2-3"
    val unit: MeasureUnit?,
    val name: String,          // the rest of the line, in the page's language
)

/** Splits "200 g făină albă", "Zahăr – 200 g", "1 1/2 cups milk" into amount, unit and name. */
object IngredientParser {

    private const val FRACTION_CHARS = "½⅓⅔¼¾⅛⅜⅝⅞⅕"
    private val FRACTIONS = mapOf(
        '½' to 0.5, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0, '¼' to 0.25, '¾' to 0.75,
        '⅛' to 0.125, '⅜' to 0.375, '⅝' to 0.625, '⅞' to 0.875, '⅕' to 0.2,
    )
    private const val NUM =
        "(?:\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+\\s*[$FRACTION_CHARS]|[$FRACTION_CHARS]|\\d+(?:[.,]\\d+)?)"
    private val LEADING = Regex(
        "^($NUM)(?:(?:\\s*[-–—]\\s*|\\s+(?:to|sau|or|la|p[âa]n[ăa] la)\\s+)($NUM))?(?![\\d/])",
        RegexOption.IGNORE_CASE,
    )
    private val ANY_NUM = Regex("(?<![\\p{L}\\d/.,])$NUM(?![\\d/]|[.,]\\d)")
    private val RANGE_BEFORE = Regex("($NUM)\\s*[-–]\\s*$")
    private val TRAILING_NOTE = Regex("\\s*(\\([^()]*\\))\\s*$")
    private val BULLETS = Regex("^[•·*▪►✓✔\\-–—~≈]+\\s*")
    private val APPROX = Regex("^(?:aprox(?:imativ)?\\.?|cca\\.?|circa|about|approx(?:imately)?\\.?|around)\\s+", RegexOption.IGNORE_CASE)

    private val WORD_QTY = mapOf(
        "un" to 1.0, "o" to 1.0, "una" to 1.0, "unu" to 1.0, "doi" to 2.0, "doua" to 2.0, "trei" to 3.0,
        "patru" to 4.0, "cinci" to 5.0, "sase" to 6.0, "jumatate" to 0.5, "sfert" to 0.25,
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0,
        "five" to 5.0, "six" to 6.0, "half" to 0.5,
    )
    /** Words that only count as "1" when a unit follows ("o lingură" yes, "o ceapă" stays as text). */
    private val ARTICLES = setOf("a", "an", "un", "o", "una")
    private val CONNECTORS = setOf("de", "of")
    private val QUALIFIERS = setOf(
        "rasa", "rase", "varfuita", "varfuite", "plina", "pline", "bun", "bune", "buni", "zdravan", "generos", "generoasa",
        "level", "heaped", "heaping", "good", "generous",
    )

    private val ALIASES: List<Pair<List<String>, MeasureUnit>> = buildList<Pair<List<String>, MeasureUnit>> {
        fun unit(u: MeasureUnit, vararg words: String) = words.forEach { add(it.split(' ') to u) }
        unit(GRAM, "g", "gr", "grame", "gram", "grams", "gramme", "grammes")
        unit(KILOGRAM, "kg", "kilogram", "kilograme", "kilograms", "kilo", "kilograme")
        unit(MILLIGRAM, "mg")
        unit(OUNCE, "oz", "ounce", "ounces")
        unit(POUND, "lb", "lbs", "pound", "pounds")
        unit(FLUID_OUNCE, "fl oz", "fluid ounce", "fluid ounces")
        unit(MILLILITER, "ml", "mililitri", "mililitru", "milliliter", "milliliters", "millilitre", "millilitres")
        unit(CENTILITER, "cl")
        unit(DECILITER, "dl")
        unit(LITER, "l", "litru", "litri", "liter", "liters", "litre", "litres")
        unit(TEASPOON, "tsp", "teaspoon", "teaspoons", "lingurita", "lingurite", "lgt", "lingurita rasa")
        unit(TABLESPOON, "tbsp", "tbs", "tablespoon", "tablespoons", "lingura", "linguri")
        unit(CUP, "cup", "cups", "cana", "cani", "canuta", "canute")
        unit(GLASS, "pahar", "pahare", "glass", "glasses")
        unit(PINCH, "varf de cutit", "varfuri de cutit", "pinch", "pinches", "praf", "prafuri")
        unit(PIECE, "buc", "bucata", "bucati", "bucatele", "piece", "pieces", "pc", "pcs")
        unit(CLOVE, "catel", "catei", "clove", "cloves")
        unit(SACHET, "plic", "plicuri", "plicul", "sachet", "sachets", "packet", "packets", "envelope")
        unit(PACKAGE, "pachet", "pachete", "package", "packages", "pack", "packs")
        unit(BUNCH, "legatura", "legaturi", "manunchi", "bunch", "bunches")
        unit(SLICE, "felie", "felii", "slice", "slices")
        unit(CAN, "conserva", "conserve", "cutie", "cutii", "can", "cans", "tin", "tins")
        unit(SPRIG, "fir", "fire", "sprig", "sprigs", "crenguta", "crengute")
        unit(HANDFUL, "pumn", "pumni", "mana", "handful", "handfuls")
    }.sortedByDescending { it.first.size }

    fun parse(line: String): ParsedIngredient {
        val text = line.squash().replace(BULLETS, "").replace(APPROX, "")
        return leading(text) ?: trailing(text) ?: ParsedIngredient(null, null, null, text)
    }

    private fun leading(text: String): ParsedIngredient? {
        LEADING.find(text)?.let { m ->
            val q = parseNum(m.groupValues[1]) ?: return null
            val max = m.groupValues[2].takeIf { it.isNotEmpty() }?.let(::parseNum)
            val rest = text.substring(m.range.last + 1).trim()
            val (unit, after) = matchUnit(rest)
            val name = (if (unit != null) after else stripConnector(rest)).ifBlank { rest }
            return ParsedIngredient(q, max, unit, cleanName(name))
        }
        val space = text.indexOf(' ')
        if (space <= 0) return null
        val word = text.substring(0, space).folded()
        val q = WORD_QTY[word] ?: return null
        val rest = stripConnector(text.substring(space + 1).trim())
        val (unit, after) = matchUnit(rest)
        if (unit == null && word in ARTICLES) return null
        return ParsedIngredient(q, null, unit, cleanName(if (unit != null) after else rest))
    }

    private fun trailing(text: String): ParsedIngredient? {
        var core = text
        var note = ""
        TRAILING_NOTE.find(core)?.let {
            if (it.range.first > 0) {
                note = it.groupValues[1]; core = core.substring(0, it.range.first)
            }
        }
        for (m in ANY_NUM.findAll(core).toList().asReversed()) {
            val after = core.substring(m.range.last + 1).trim()
            val (unit, rem) = matchUnit(after)
            if (after.isNotEmpty() && (unit == null || rem.isNotBlank())) continue
            val q = parseNum(m.value) ?: continue
            if (q == 0.0) continue
            var prefix = core.substring(0, m.range.first)
            var lo = q
            var hi: Double? = null
            RANGE_BEFORE.find(prefix)?.let { r ->
                val a = parseNum(r.groupValues[1])
                if (a != null && a < q) {
                    lo = a; hi = q; prefix = prefix.substring(0, r.range.first)
                }
            }
            val name = prefix.trimEnd(' ', ':', '-', '–', '—', ',', '=').trim()
            if (name.isBlank()) continue
            val f = name.folded()
            if (f == "tip" || f.endsWith(" tip") || f.endsWith(" type")) continue // "făină tip 650"
            return ParsedIngredient(lo, hi, unit, cleanName("$name $note"))
        }
        return null
    }

    /** Returns the unit at the start of [rest] (if any) and what follows it. */
    internal fun matchUnit(rest: String): Pair<MeasureUnit?, String> {
        val tokens = rest.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null to rest
        val norm = tokens.map { it.folded().trim('.', ',', ':', ';') }
        val start = if (norm[0] in CONNECTORS && tokens.size > 1) 1 else 0
        for ((alias, unit) in ALIASES) {
            if (start + alias.size > tokens.size) continue
            if (!alias.indices.all { norm[start + it] == alias[it] }) continue
            var after = start + alias.size
            // "praf de copt" is baking powder, not a pinch
            if (alias == listOf("praf") && norm.getOrNull(after) == "de" && norm.getOrNull(after + 1) == "copt") continue
            while (after < tokens.size && norm[after] in QUALIFIERS) after++
            return unit to stripConnector(tokens.drop(after).joinToString(" "))
        }
        return null to rest
    }

    private fun stripConnector(s: String): String {
        val t = s.trim().trimStart('-', '–', ':', ' ')
        val first = t.substringBefore(' ')
        return if (first.folded() in CONNECTORS && t.length > first.length) t.substring(first.length).trim() else t
    }

    private fun cleanName(s: String) = s.squash().trimEnd(',', ';', ':', '-', '–').trim()

    internal fun parseNum(raw: String): Double? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        FRACTIONS[s.last()]?.let { f ->
            val whole = s.dropLast(1).trim()
            return (if (whole.isEmpty()) 0.0 else whole.toDoubleOrNull() ?: return null) + f
        }
        if ('/' in s) {
            val parts = s.split(Regex("\\s+"))
            val frac = parts.last().split('/')
            val a = frac[0].toDoubleOrNull() ?: return null
            val b = frac.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (b == 0.0) return null
            val whole = if (parts.size > 1) parts[0].toDoubleOrNull() ?: return null else 0.0
            return whole + a / b
        }
        return s.replace(',', '.').toDoubleOrNull()
    }
}
