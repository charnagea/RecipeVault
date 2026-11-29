package com.charnagea.recipekeeper.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

enum class Kind { MASS, VOLUME, COUNT }

/** [factor] converts to grams (MASS) or millilitres (VOLUME). */
enum class MeasureUnit(val kind: Kind, val factor: Double, val singular: String, val plural: String) {
    GRAM(Kind.MASS, 1.0, "g", "g"),
    KILOGRAM(Kind.MASS, 1000.0, "kg", "kg"),
    MILLIGRAM(Kind.MASS, 0.001, "mg", "mg"),
    OUNCE(Kind.MASS, 28.3495, "oz", "oz"),
    POUND(Kind.MASS, 453.592, "lb", "lb"),
    MILLILITER(Kind.VOLUME, 1.0, "ml", "ml"),
    CENTILITER(Kind.VOLUME, 10.0, "cl", "cl"),
    DECILITER(Kind.VOLUME, 100.0, "dl", "dl"),
    LITER(Kind.VOLUME, 1000.0, "l", "l"),
    TEASPOON(Kind.VOLUME, 4.92892, "tsp", "tsp"),
    TABLESPOON(Kind.VOLUME, 14.7868, "tbsp", "tbsp"),
    CUP(Kind.VOLUME, 236.588, "cup", "cups"),
    GLASS(Kind.VOLUME, 250.0, "glass", "glasses"),
    FLUID_OUNCE(Kind.VOLUME, 29.5735, "fl oz", "fl oz"),
    PINCH(Kind.COUNT, 0.0, "pinch", "pinches"),
    PIECE(Kind.COUNT, 0.0, "", ""),
    CLOVE(Kind.COUNT, 0.0, "clove", "cloves"),
    SACHET(Kind.COUNT, 0.0, "sachet", "sachets"),
    PACKAGE(Kind.COUNT, 0.0, "package", "packages"),
    BUNCH(Kind.COUNT, 0.0, "bunch", "bunches"),
    SLICE(Kind.COUNT, 0.0, "slice", "slices"),
    CAN(Kind.COUNT, 0.0, "can", "cans"),
    SPRIG(Kind.COUNT, 0.0, "sprig", "sprigs"),
    HANDFUL(Kind.COUNT, 0.0, "handful", "handfuls");

    fun label(q: Double) = if (q > 1.0) plural else singular
}

/**
 * Grams per US cup for common ingredients, matched against the English name and the
 * original (e.g. Romanian) name. Order matters: specific entries come before generic ones.
 * Sources: King Arthur Baking ingredient weight chart and USDA values, rounded.
 */
object Densities {
    private class Entry(val gramsPerCup: Double, keys: List<String>) {
        val patterns = keys.map { Regex("(?<!\\p{L})" + Regex.escape(it) + "(?:e?s)?(?!\\p{L})") }
    }

    private fun e(g: Double, vararg keys: String) = Entry(g, keys.toList())

    private val ENTRIES = listOf(
        e(96.0, "almond flour", "ground almonds", "faina de migdale", "migdale macinate"),
        e(112.0, "coconut flour", "faina de cocos"),
        e(158.0, "rice flour", "faina de orez"),
        e(128.0, "cornstarch", "corn starch", "cornflour", "potato starch", "starch", "amidon", "maizena"),
        e(150.0, "cornmeal", "corn flour", "malai", "faina de porumb", "polenta"),
        e(120.0, "whole wheat flour", "wholemeal flour", "faina integrala"),
        e(125.0, "flour", "faina"),
        e(120.0, "powdered sugar", "icing sugar", "confectioners sugar", "confectioners' sugar", "zahar pudra"),
        e(213.0, "brown sugar", "zahar brun"),
        e(240.0, "coconut milk", "lapte de cocos"),
        e(240.0, "almond milk", "oat milk", "soy milk", "lapte vegetal"),
        e(245.0, "buttermilk", "lapte batut", "sana", "kefir", "chefir"),
        e(306.0, "condensed milk", "lapte condensat"),
        e(128.0, "milk powder", "powdered milk", "lapte praf"),
        e(170.0, "chocolate chips", "chocolate", "ciocolata"),
        e(240.0, "milk", "lapte"),
        e(258.0, "peanut butter", "unt de arahide"),
        e(232.0, "cream cheese", "crema de branza", "mascarpone", "philadelphia"),
        e(246.0, "ricotta", "cottage cheese", "branza de vaci", "urda"),
        e(227.0, "butter", "unt", "margarine", "margarina"),
        e(205.0, "lard", "untura"),
        e(200.0, "sugar", "zahar"),
        e(218.0, "oil", "ulei"),
        e(340.0, "honey", "miere"),
        e(315.0, "maple syrup"),
        e(328.0, "syrup", "sirop"),
        e(237.0, "water", "apa"),
        e(238.0, "heavy cream", "whipping cream", "double cream", "cooking cream", "smantana lichida", "frisca"),
        e(230.0, "sour cream", "smantana"),
        e(238.0, "cream"),
        e(245.0, "greek yogurt", "yogurt", "yoghurt", "iaurt"),
        e(110.0, "parmesan", "grated cheese", "shredded cheese", "cascaval", "mozzarella", "cheddar", "emmentaler"),
        e(150.0, "feta", "telemea", "branza"),
        e(110.0, "cheese"),
        e(85.0, "cocoa", "cacao"),
        e(108.0, "breadcrumbs", "bread crumbs", "pesmet"),
        e(90.0, "rolled oats", "oat flakes", "oats", "fulgi de ovaz", "ovaz"),
        e(167.0, "semolina", "gris"),
        e(185.0, "rice", "orez"),
        e(170.0, "quinoa"),
        e(192.0, "lentil", "linte"),
        e(200.0, "chickpea", "naut"),
        e(180.0, "beans", "fasole"),
        e(85.0, "shredded coconut", "desiccated coconut", "coconut flakes", "nuca de cocos", "fulgi de cocos", "cocos", "coconut"),
        e(100.0, "ground walnuts", "nuca macinata", "nuci macinate"),
        e(120.0, "walnut", "nuci", "nuca"),
        e(135.0, "hazelnut", "alune de padure", "alune"),
        e(143.0, "almond", "migdale"),
        e(146.0, "peanut", "arahide"),
        e(123.0, "pistachio", "fistic"),
        e(120.0, "nuts"),
        e(150.0, "raisin", "stafide"),
        e(155.0, "sour cherries", "cherries", "cherry", "visine", "cirese"),
        e(148.0, "blueberries", "blueberry", "afine"),
        e(123.0, "raspberries", "raspberry", "zmeura"),
        e(144.0, "blackberries", "blackberry", "mure"),
        e(166.0, "strawberries", "strawberry", "capsuni"),
        e(140.0, "poppy seed", "mac"),
        e(144.0, "sesame", "susan"),
        e(192.0, "baking powder", "praf de copt"),
        e(288.0, "baking soda", "bicarbonate of soda", "bicarbonat"),
        e(144.0, "dry yeast", "instant yeast", "active dry yeast", "drojdie uscata", "drojdie instant"),
        e(288.0, "salt", "sare"),
        e(125.0, "cinnamon", "scortisoara"),
        e(110.0, "paprika", "boia"),
        e(110.0, "black pepper", "ground pepper", "piper"),
        e(150.0, "gelatin", "gelatine", "gelatina"),
        e(202.0, "vanilla extract", "esenta de vanilie", "extract de vanilie"),
        e(262.0, "tomato paste", "tomato puree", "pasta de tomate", "concentrat de tomate"),
        e(245.0, "tomato sauce", "passata", "sos de rosii", "bulion", "suc de rosii"),
        e(320.0, "jam", "gem", "dulceata", "magiun"),
        e(220.0, "mayonnaise", "maioneza"),
        e(239.0, "vinegar", "otet"),
        e(236.0, "wine", "vin"),
        e(240.0, "juice", "suc"),
        e(240.0, "stock", "broth", "supa", "zeama"),
        e(240.0, "beer", "bere"),
    )

    fun gramsPerCup(vararg names: String): Double? {
        val folded = names.map { it.folded() }
        return ENTRIES.firstOrNull { entry -> entry.patterns.any { p -> folded.any { p.containsMatchIn(it) } } }?.gramsPerCup
    }
}

internal object Num {
    private val SYMBOLS = listOf(
        1 / 8.0 to "⅛", 1 / 4.0 to "¼", 1 / 3.0 to "⅓", 1 / 2.0 to "½", 2 / 3.0 to "⅔", 3 / 4.0 to "¾",
    )

    private fun symbol(f: Double): String? = SYMBOLS.firstOrNull { abs(it.first - f) < 0.01 }?.second

    /** Faithful display of a quantity from the page: 2, 1 ½, ¼, 0.6. */
    fun plain(q: Double): String {
        val whole = floor(q).toLong()
        val rem = q - whole
        if (rem < 0.01) return whole.toString()
        if (rem > 0.99) return (whole + 1).toString()
        symbol(rem)?.let { return if (whole > 0) "$whole $it" else it }
        return String.format(Locale.US, "%.2f", q).trimEnd('0').trimEnd('.')
    }

    /** Rounds to the nearest kitchen-friendly fraction in [steps]. */
    fun nice(x: Double, steps: List<Double>): Pair<Double, String> {
        var whole = floor(x).toLong()
        val rem = x - whole
        var best = (steps + 1.0).minBy { abs(it - rem) }
        if (best == 1.0) {
            whole += 1; best = 0.0
        }
        if (whole == 0L && best == 0.0) best = steps.first { it > 0 }
        val text = when {
            best == 0.0 -> "$whole"
            whole == 0L -> symbol(best)!!
            else -> "$whole ${symbol(best)}"
        }
        return (whole + best) to text
    }
}

/** Turns parsed amounts into US cups (or tbsp/tsp for small amounts), keeping the original in brackets. */
object Converter {
    private const val ML_PER_CUP = 236.588
    private const val ML_PER_TBSP = 14.7868
    private const val ML_PER_TSP = 4.92892

    private val CUP_STEPS = listOf(0.0, 1 / 8.0, 1 / 4.0, 1 / 3.0, 1 / 2.0, 2 / 3.0, 3 / 4.0)
    private val QUARTERS = listOf(0.0, 1 / 4.0, 1 / 2.0, 3 / 4.0)
    private val HALVES = listOf(0.0, 1 / 2.0)
    private val TSP_STEPS = listOf(0.0, 1 / 8.0, 1 / 4.0, 1 / 2.0, 3 / 4.0)

    /** Returns amount text + unit label, e.g. ("1 ⅔", "cups"), ("2", "tbsp"). */
    fun volume(ml: Double): Pair<String, String> {
        val cups = ml / ML_PER_CUP
        if (cups >= 0.22) {
            val (v, t) = Num.nice(cups, if (cups >= 4) QUARTERS else CUP_STEPS)
            return t to if (v > 1.0) "cups" else "cup"
        }
        val tbsp = ml / ML_PER_TBSP
        if (tbsp >= 0.95) return Num.nice(tbsp, HALVES).second to "tbsp"
        val tsp = ml / ML_PER_TSP
        if (tsp < 0.09) return "1" to "pinch"
        return Num.nice(tsp, TSP_STEPS).second to "tsp"
    }

    private fun volumeRange(lo: Double, hi: Double?, toMl: (Double) -> Double): String {
        val a = volume(toMl(lo))
        if (hi == null) return "${a.first} ${a.second}"
        val b = volume(toMl(hi))
        val sameUnit = a.second == b.second || (a.second == "cup" && b.second == "cups")
        return if (sameUnit) "${a.first}–${b.first} ${b.second}" else "${a.first} ${a.second}–${b.first} ${b.second}"
    }

    private fun plainRange(lo: Double, hi: Double?) = if (hi == null) Num.plain(lo) else "${Num.plain(lo)}–${Num.plain(hi)}"

    /**
     * [name] is the English name shown to the user, [originalName] the name as written on the page;
     * both are used to look up the ingredient's density.
     */
    fun ingredient(p: ParsedIngredient, name: String, originalName: String = p.name): String {
        val q = p.quantity ?: return name
        val u = p.unit
        val qty = plainRange(q, p.max)
        val biggest = p.max ?: q
        val text = when {
            u == null -> "$qty $name"
            u.kind == Kind.MASS -> {
                val original = "$qty ${u.singular}"
                val density = Densities.gramsPerCup(name, originalName)
                if (density == null) "$original $name"
                else "${volumeRange(q, p.max) { it * u.factor / density * ML_PER_CUP }} $name ($original)"
            }
            u == MeasureUnit.TEASPOON || u == MeasureUnit.TABLESPOON || u == MeasureUnit.CUP -> "$qty ${u.label(biggest)} $name"
            u.kind == Kind.VOLUME -> "${volumeRange(q, p.max) { it * u.factor }} $name ($qty ${u.label(biggest)})"
            u == MeasureUnit.PINCH && q == 1.0 && p.max == null -> "a pinch of $name"
            u == MeasureUnit.PINCH -> "$qty pinches of $name"
            u == MeasureUnit.PIECE -> "$qty $name"
            else -> "$qty ${u.label(biggest)} $name"
        }
        return text.squash()
    }

    private val INLINE = Regex(
        "(?<![\\w.,/])(\\d+(?:[.,]\\d+)?)\\s?(kg|g|gr|grams?|ml|l|liters?|litres?)(?![\\w(])\\.?",
        RegexOption.IGNORE_CASE,
    )
    private val WORD_SPLIT = Regex("[,.;:()]| and | și | si ")

    /** Converts metric amounts written inside a step ("add 200 g sugar") to cups. */
    fun inSteps(text: String): String = INLINE.replace(text) { m ->
        val q = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@replace m.value
        val u = m.groupValues[2].lowercase()
        val original = m.value.trim().trimEnd('.')
        val trailingDot = if (m.value.endsWith(".")) "." else ""
        if (u.startsWith("k") || u.startsWith("g")) {
            val grams = if (u == "kg") q * 1000 else q
            val following = text.substring(m.range.last + 1).trimStart()
                .removePrefix("of ").removePrefix("de ")
                .split(WORD_SPLIT).first().split(' ').take(4).joinToString(" ")
            val density = Densities.gramsPerCup(following) ?: return@replace m.value
            val (n, label) = volume(grams / density * ML_PER_CUP)
            "$n $label ($original)$trailingDot"
        } else {
            val ml = if (u.startsWith("l")) q * 1000 else q
            val (n, label) = volume(ml)
            "$n $label ($original)$trailingDot"
        }
    }
}
