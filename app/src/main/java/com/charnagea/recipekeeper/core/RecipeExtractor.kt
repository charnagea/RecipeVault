package com.charnagea.recipekeeper.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/**
 * Pulls just the title, ingredients and steps out of a recipe web page.
 *
 * Tries, in order: schema.org JSON-LD (what most recipe sites publish for Google),
 * schema.org microdata, the HTML of common recipe plugins, and finally a text-layout
 * fallback that looks for "Ingrediente" / "Mod de preparare" style headings.
 */
object RecipeExtractor {

    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun extract(html: String, baseUrl: String = ""): RawRecipe? {
        val doc = Jsoup.parse(html, baseUrl)
        val finders = listOf<(Document) -> RawRecipe?>(
            { fromJsonLd(it) },
            { fromMicrodata(it) },
            { fromKnownPlugins(it) },
            { fromTextLayout(it) },
        )
        val found = finders.mapNotNull { runCatching { it(doc) }.getOrNull() }
        val title = found.firstOrNull { it.title.isNotBlank() }?.title ?: pageTitle(doc)
        val ingredients = tidy(found.firstOrNull { r -> r.ingredients.any { !it.isHeader } }?.ingredients.orEmpty())
        val steps = tidy(bestSteps(found.map { it.steps }))
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        return RawRecipe(title.ifBlank { "Untitled recipe" }, ingredients, steps, imageUrl(doc, found))
    }

    private fun stepScore(lines: List<RawLine>) = lines.filter { !it.isHeader }.sumOf { it.text.length }

    /**
     * Structured data comes first, but some sites put only the page description in it
     * (one short "step"). If another method found clearly more instructions, use that.
     */
    private fun bestSteps(candidates: List<List<RawLine>>): List<RawLine> {
        val usable = candidates.filter { c -> c.any { !it.isHeader } }
        var best = usable.firstOrNull() ?: return emptyList()
        for (c in usable.drop(1)) {
            val bestItems = best.count { !it.isHeader }
            val ratio = stepScore(c).toDouble() / stepScore(best).coerceAtLeast(1)
            if ((bestItems <= 2 && ratio > 2.0) || ratio > 4.0) best = c
        }
        return best
    }

    private fun imageUrl(doc: Document, found: List<RawRecipe>): String {
        val candidates = found.map { it.imageUrl } + listOf(
            doc.selectFirst("meta[property=og:image]")?.absUrl("content"),
            doc.selectFirst("meta[name=twitter:image]")?.absUrl("content"),
            doc.selectFirst("[itemprop=image]")?.let { it.absUrl("src").ifBlank { it.absUrl("content") } },
        )
        return candidates.firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }.orEmpty()
    }

    private fun jsonImage(e: JsonElement?): String? = when (e) {
        is JsonArray -> e.firstNotNullOfOrNull { jsonImage(it) }
        is JsonObject -> jsonImage(e["url"] ?: e["contentUrl"])
        is JsonPrimitive -> e.contentOrNull?.takeIf { it.startsWith("http") || it.startsWith("/") }
        else -> null
    }

    // ---------------------------------------------------------------- JSON-LD

    private fun fromJsonLd(doc: Document): RawRecipe? {
        for (script in doc.select("script[type=application/ld+json]")) {
            val raw = script.data().trim().ifEmpty { script.html().trim() }
            if (raw.isEmpty()) continue
            val element = parseJson(raw) ?: continue
            val recipe = findRecipe(element, 0) ?: continue
            val title = (recipe["name"] as? JsonPrimitive)?.contentOrNull?.let(::cleanHtml).orEmpty()
            val ingredients = textList(recipe["recipeIngredient"] ?: recipe["ingredients"]).map { RawLine(it) }
            val steps = mutableListOf<RawLine>()
            recipe["recipeInstructions"]?.let { collectInstructions(it, steps) }
            val image = jsonImage(recipe["image"])?.let { if (it.startsWith("/")) absolute(doc, it) else it }.orEmpty()
            return RawRecipe(title, ingredients, steps, image)
        }
        return null
    }

    private fun parseJson(raw: String): JsonElement? =
        runCatching { json.parseToJsonElement(raw) }.getOrNull()
            ?: runCatching { json.parseToJsonElement(raw.replace(Regex("[\\u0000-\\u001F]"), " ")) }.getOrNull()

    private fun findRecipe(e: JsonElement, depth: Int): JsonObject? {
        if (depth > 8) return null
        return when (e) {
            is JsonObject -> if (isRecipeType(e["@type"])) e else e.values.firstNotNullOfOrNull { findRecipe(it, depth + 1) }
            is JsonArray -> e.firstNotNullOfOrNull { findRecipe(it, depth + 1) }
            else -> null
        }
    }

    private fun isRecipeType(t: JsonElement?): Boolean = when (t) {
        is JsonArray -> t.any { isRecipeType(it) }
        is JsonPrimitive -> t.contentOrNull?.substringAfterLast('/')?.substringAfterLast(':').equals("Recipe", ignoreCase = true)
        else -> false
    }

    private fun textList(e: JsonElement?): List<String> = when (e) {
        is JsonArray -> e.flatMap { textList(it) }
        is JsonObject -> textList(e["text"] ?: e["name"])
        is JsonPrimitive -> e.contentOrNull?.let { htmlLines(it) }.orEmpty()
        else -> emptyList()
    }

    private fun collectInstructions(e: JsonElement, out: MutableList<RawLine>) {
        when (e) {
            is JsonArray -> e.forEach { collectInstructions(it, out) }
            is JsonObject -> {
                val type = (e["@type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val items = e["itemListElement"]
                if (type.endsWith("HowToSection", ignoreCase = true) || (items != null && e["text"] == null)) {
                    val name = (e["name"] as? JsonPrimitive)?.contentOrNull?.let(::cleanHtml)
                    if (!name.isNullOrBlank()) out += RawLine(name, isHeader = true)
                    items?.let { collectInstructions(it, out) }
                } else {
                    textList(e["text"] ?: e["description"] ?: e["name"]).forEach { out += RawLine(stripNumbering(it)) }
                }
            }
            is JsonPrimitive -> e.contentOrNull?.let { s -> splitSteps(s).forEach { out += RawLine(it) } }
        }
    }

    private val STEP_SPLIT = Regex("(?<=[.!?])\\s+(?=(?:\\d{1,2}[.)]|step \\d|pasul \\d))", RegexOption.IGNORE_CASE)

    private fun splitSteps(s: String): List<String> {
        val lines = htmlLines(s)
        val parts = if (lines.size == 1) lines[0].split(STEP_SPLIT) else lines
        return parts.map { stripNumbering(it) }.filter { it.isNotBlank() }
    }

    // ---------------------------------------------------------------- microdata

    private fun fromMicrodata(doc: Document): RawRecipe? {
        val ingredients = doc.select("[itemprop=recipeIngredient], [itemprop=ingredients]")
            .map { RawLine(it.text().squash()) }
            .filter { it.text.isNotEmpty() }
        val steps = mutableListOf<RawLine>()
        for (el in doc.select("[itemprop=recipeInstructions]")) {
            if (el.parents().any { it.attr("itemprop") == "recipeInstructions" }) continue
            toLines(el).map(::plain).filter { it.isNotEmpty() }.forEach { steps += RawLine(stripNumbering(it)) }
        }
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        val name = doc.selectFirst("[itemtype*=\"schema.org/Recipe\"] [itemprop=name]")?.text().orEmpty()
        return RawRecipe(name, ingredients, steps)
    }

    // ---------------------------------------------------------------- recipe plugins

    private val PLUGIN_INGREDIENTS = listOf(
        ".wprm-recipe-ingredient", ".tasty-recipes-ingredients li", ".mv-create-ingredients li",
        ".recipe-ingredients li", ".ingredients-list li", ".ingredient-list li", ".ingredients li",
        "[class*=ingredient] li",
    )
    private val PLUGIN_STEPS = listOf(
        ".wprm-recipe-instruction-text", ".tasty-recipes-instructions li", ".mv-create-instructions li",
        ".recipe-instructions li", ".recipe-directions li", ".instructions li", ".directions li",
        ".method li", ".preparation li", "[class*=instruction] li", "[class*=direction] li",
        "[class*=preparation] li", "[class*=preparare] li",
    )

    private fun fromKnownPlugins(doc: Document): RawRecipe? {
        fun firstMatch(selectors: List<String>): List<String> = selectors.asSequence()
            .map { sel ->
                doc.select(sel)
                    .filter { it.select("li").size <= 1 } // leaf items only
                    .map { it.text().squash() }
                    .filter { it.isNotEmpty() }
            }
            .firstOrNull { it.size >= 2 }
            .orEmpty()

        val ingredients = firstMatch(PLUGIN_INGREDIENTS).map { RawLine(it) }
        val steps = firstMatch(PLUGIN_STEPS).map { RawLine(stripNumbering(it)) }
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        return RawRecipe("", ingredients, steps)
    }

    // ---------------------------------------------------------------- text layout fallback

    private const val H = "\u0001" // line came from a heading tag
    private const val B = "\u0002" // line came from a list item

    private val ING_HEAD = Regex(
        "^(?:ingrediente(?:le)?|ingredients?|ingredient|necesar|ce (?:ne|v[ăa]|i) trebuie|de ce (?:avem|ave[țţt]i|ai) nevoie|what you(?:'ll| will) need|you(?:'ll| will) need)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    private val STEP_HEAD = Regex(
        "^(?:mod(?:ul)? de preparare|prepararea?|preparat|instruc[țţt]iuni|instructions?|method|directions?|preparation|steps|cum (?:se )?(?:face|prepar[ăa]|g[ăa]tim|prepar[ăa]m|facem)|cum preg[ăa]tim|metod[ăa]|how to make)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    private val STOP_HEAD = Regex(
        "^(?:comentarii|comments?|leave a (?:comment|reply)|las[ăa] un (?:comentariu|r[ăa]spuns)|related|you (?:may|might) also like|s-ar putea s[ăa]|re[țţt]ete similare|alte re[țţt]ete|tags|etichete|share|distribuie|nutrition|valori nutri|notes?|sfaturi|tips|poft[ăa] bun[ăa]|bon app[ée]tit|enjoy|re[țţt]ete din|re[țţt]ete recente|articole similare|vezi [șş]i|cite[șş]te [șş]i|more recipes|related (?:posts|recipes)|\\d+ (?:comentarii|comments?)|sper s[ăa] v[ăa] fi pl[ăa]cut|s[ăa] v[ăa] fie de folos|hope you enjoy)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    private val TIME_META = Regex("\\d+\\s*(?:min|minute|ore|or[ăa]|h|hours?|hrs?)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val JUNK = Regex(
        "(?i)(^|\\s)(comments?(?:-[\\w-]+)?|comment-[\\w-]+|sidebar[\\w-]*|related[\\w-]*|share[\\w-]*|sharing[\\w-]*|social[\\w-]*|newsletter[\\w-]*|cookie[\\w-]*|widget[\\w-]*|breadcrumbs?|menu[\\w-]*|advert[\\w-]*|ads?)(\\s|$)",
    )
    private val KEEP_TAGS = setOf("html", "body", "main", "article")

    private fun fromTextLayout(original: Document): RawRecipe? {
        val doc = original.clone()
        doc.select("script, style, noscript, iframe, svg, nav, footer, aside, form, button, select, template").remove()
        val body = doc.body() ?: return null
        body.select("[class], [id]")
            .filter { it.tagName() !in KEEP_TAGS && (JUNK.containsMatchIn(it.className()) || JUNK.containsMatchIn(it.id())) }
            .forEach { if (it.parent() != null) it.remove() }
        val lines = toLines(body)
        val ingredients = blocks(lines, ING_HEAD, ingredients = true)
        val steps = blocks(lines, STEP_HEAD, ingredients = false)
        if (ingredients.isEmpty() && steps.isEmpty()) return null
        return RawRecipe("", ingredients, steps)
    }

    /** Headings written with h1-h6 can be long ("Mod de preparare X – rețeta pas cu pas"); plain lines must be short. */
    private fun isHeading(line: String, head: Regex): Boolean {
        val t = plain(line)
        val limit = if (line.contains(H)) 160 else 70
        return t.length <= limit && head.containsMatchIn(t) && !TIME_META.containsMatchIn(t)
    }

    private fun blocks(lines: List<String>, head: Regex, ingredients: Boolean): List<RawLine> {
        val found = mutableListOf<Pair<String, List<RawLine>>>()
        var i = 0
        var nextAllowed = 0
        while (i < lines.size) {
            if (i >= nextAllowed && isHeading(lines[i], head)) {
                val (items, end) = collect(lines, i, ingredients)
                if (items.any { !it.isHeader }) {
                    found += plain(lines[i]) to items
                    nextAllowed = end
                }
            }
            i++
        }
        if (found.isEmpty()) return emptyList()
        if (found.size == 1) return found[0].second
        // Different titles ("Ingrediente blat", "Ingrediente cremă") = parts of one recipe: keep all.
        // The same title repeated = the same list shown twice: keep the biggest.
        val distinctTitles = found.map { it.first.folded().trimEnd(':', ' ') }.toSet().size
        return if (distinctTitles == found.size) {
            found.flatMap { (title, items) -> listOf(RawLine(cleanHeader(title), true)) + items }
        } else {
            found.maxBy { (_, items) -> items.count { !it.isHeader } }.second
        }
    }

    private class Item(val line: RawLine, val bullet: Boolean, val numbered: Boolean)

    private fun collect(lines: List<String>, start: Int, ingredients: Boolean): Pair<List<RawLine>, Int> {
        val out = mutableListOf<Item>()
        val sameKind = if (ingredients) ING_HEAD else STEP_HEAD
        val otherKind = if (ingredients) STEP_HEAD else ING_HEAD
        var i = start + 1
        while (i < lines.size && out.size < 80) {
            val raw = lines[i]
            val text = plain(raw)
            val short = text.length <= 70
            val heading = raw.contains(H)
            if ((short || heading) && STOP_HEAD.containsMatchIn(text)) break
            if (isHeading(raw, otherKind) || isHeading(raw, sameKind)) break
            when {
                text.length < 2 -> Unit
                looksLikeSubheader(text) -> out += Item(RawLine(cleanHeader(text), true), false, false)
                // Sub-headings inside a section ("Pentru cremă", "Coacerea", "Asamblarea prăjiturii")
                heading && short && text.split(' ').size <= 8 -> out += Item(RawLine(cleanHeader(text), true), false, false)
                heading -> break
                ingredients && text.length > 160 -> if (out.any { !it.line.isHeader }) break
                else -> out += Item(
                    RawLine(if (ingredients) text else stripNumbering(text)),
                    bullet = raw.contains(B),
                    numbered = !ingredients && NUMBERING.containsMatchIn(text),
                )
            }
            i++
        }
        val bulletCount = out.count { it.bullet }
        val keepOnlyBullets = bulletCount >= (if (ingredients) 3 else 2)
        var items = out.filter { it.line.isHeader || it.bullet || !keepOnlyBullets }
        // Authors who number their steps ("1.", "2.") often add un-numbered notes between them:
        // keep those notes with the step they belong to instead of making them separate steps.
        if (!ingredients && items.count { it.numbered } >= 3) items = mergeIntoNumberedSteps(items)
        return items.map { it.line } to i
    }

    private fun mergeIntoNumberedSteps(items: List<Item>): List<Item> {
        val merged = mutableListOf<Item>()
        for (item in items) {
            val last = merged.lastOrNull()
            when {
                item.line.isHeader || item.numbered -> merged += item
                last != null && !last.line.isHeader && last.numbered ->
                    merged[merged.lastIndex] = Item(RawLine(last.line.text + "\n" + item.line.text), last.bullet, true)
                else -> Unit // loose text under a sub-heading ("Sper ca imaginea de mai jos…") is not a step
            }
        }
        return merged
    }

    private fun looksLikeSubheader(text: String): Boolean {
        if (text.length > 50 || text.first().isDigit() || text.split(' ').size > 6) return false
        val f = text.folded()
        return text.endsWith(":") || ((f.startsWith("pentru ") || f.startsWith("for the ")) && ':' !in text)
    }

    private fun cleanHeader(text: String) = text.trimEnd(':', ' ', '-', '–').squash()

    // ---------------------------------------------------------------- helpers

    private val BLOCK_TAGS = setOf(
        "p", "div", "section", "article", "main", "ul", "ol", "li", "h1", "h2", "h3", "h4", "h5", "h6",
        "tr", "table", "tbody", "thead", "dt", "dd", "dl", "blockquote", "figure", "figcaption",
        "header", "footer", "aside", "nav", "pre", "hr", "td", "th",
    )

    /** Flattens an element into visual lines, marking headings and list items. */
    private fun toLines(root: Element): List<String> {
        val sb = StringBuilder()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.text())
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag == "br") {
                        sb.append('\n'); return
                    }
                    val block = tag in BLOCK_TAGS
                    if (block) sb.append('\n')
                    if (tag == "li") sb.append(B)
                    if (tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6') sb.append(H)
                    node.childNodes().forEach { walk(it) }
                    if (block) sb.append('\n')
                }
            }
        }
        walk(root)
        return sb.split('\n').map { it.squash() }.filter { plain(it).isNotEmpty() }
    }

    private fun plain(line: String) = line.replace(H, "").replace(B, "").squash()

    private val HTML_BLOCKS = Regex("<\\s*(li|p|br|div|ol|ul)\\b", RegexOption.IGNORE_CASE)

    private fun htmlLines(s: String): List<String> =
        if (HTML_BLOCKS.containsMatchIn(s)) {
            toLines(Jsoup.parseBodyFragment(s).body()).map(::plain).filter { it.isNotEmpty() }
        } else {
            s.split(Regex("\\r?\\n")).map(::cleanHtml).filter { it.isNotEmpty() }
        }

    private fun cleanHtml(s: String): String =
        if ('<' in s) Jsoup.parseBodyFragment(s).text().squash() else Parser.unescapeEntities(s, false).squash()

    private val NUMBERING = Regex("^(?:(?:step|pasul|etapa|pas)\\s*)?\\d{1,2}\\s*[.):\\-–]\\s+", RegexOption.IGNORE_CASE)

    private fun stripNumbering(s: String) = s.replaceFirst(NUMBERING, "").squash()

    private val NOISE = Regex(
        "^(?:advertisement|ad|publicitate|reclam[aă]|print|imprim[aă]|jump to recipe|sari la re[țţt]et[aă]|pin it|save|share|\\d+x(?:\\s+\\d+x)*)$",
        RegexOption.IGNORE_CASE,
    )

    private fun tidy(lines: List<RawLine>): List<RawLine> {
        val out = mutableListOf<RawLine>()
        for (l in lines) {
            val t = l.text.split('\n').map { it.squash() }.filter { it.isNotEmpty() }.joinToString("\n")
            if (t.isEmpty() || NOISE.matches(t)) continue
            if (out.lastOrNull()?.text == t) continue
            out += RawLine(t, l.isHeader)
        }
        while (out.lastOrNull()?.isHeader == true) out.removeAt(out.lastIndex)
        return out.filterIndexed { i, l -> !(l.isHeader && out.getOrNull(i + 1)?.isHeader == true) }
    }

    private fun absolute(doc: Document, path: String): String =
        runCatching { java.net.URI(doc.location()).resolve(path).toString() }.getOrDefault("")

    private fun pageTitle(doc: Document): String {
        doc.selectFirst("meta[property=og:title]")?.attr("content")?.takeIf { it.isNotBlank() }
            ?.let { return it.split(" | ", " – ", " - ").first().squash() }
        doc.selectFirst("h1")?.text()?.takeIf { it.isNotBlank() }?.let { return it.squash() }
        return doc.title().split(" | ", " – ", " - ").first().squash()
    }
}
