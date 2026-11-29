package com.charnagea.recipekeeper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
    private fun p(s: String) = IngredientParser.parse(s)

    @Test fun gramsLeading() {
        val r = p("500 g făină albă")
        assertEquals(500.0, r.quantity!!, 0.001)
        assertEquals(MeasureUnit.GRAM, r.unit)
        assertEquals("făină albă", r.name)
    }

    @Test fun attachedUnitAndConnector() {
        val r = p("250ml de lapte")
        assertEquals(MeasureUnit.MILLILITER, r.unit)
        assertEquals("lapte", r.name)
    }

    @Test fun trailingAmount() {
        val r = p("Zahăr – 200 g")
        assertEquals(200.0, r.quantity!!, 0.001)
        assertEquals(MeasureUnit.GRAM, r.unit)
        assertEquals("Zahăr", r.name)
    }

    @Test fun trailingWithNote() {
        val r = p("unt 100 g (la temperatura camerei)")
        assertEquals(MeasureUnit.GRAM, r.unit)
        assertEquals("unt (la temperatura camerei)", r.name)
    }

    @Test fun flourTypeIsNotAnAmount() {
        val r = p("făină tip 650 - 500 g")
        assertEquals(500.0, r.quantity!!, 0.001)
        assertEquals("făină tip 650", r.name)
    }

    @Test fun mixedFractions() {
        assertEquals(1.5, p("1 1/2 cups milk").quantity!!, 0.001)
        assertEquals(1.5, p("1½ cups milk").quantity!!, 0.001)
        assertEquals(1.5, p("1,5 kg cartofi").quantity!!, 0.001)
    }

    @Test fun range() {
        val r = p("2-3 ouă")
        assertEquals(2.0, r.quantity!!, 0.001)
        assertEquals(3.0, r.max!!, 0.001)
        assertNull(r.unit)
        assertEquals("ouă", r.name)
    }

    @Test fun romanianSpoons() {
        assertEquals(MeasureUnit.TEASPOON, p("1 linguriță bicarbonat").unit)
        assertEquals(MeasureUnit.TABLESPOON, p("2 linguri ulei").unit)
        val half = p("jumătate de linguriță de sare")
        assertEquals(0.5, half.quantity!!, 0.001)
        assertEquals(MeasureUnit.TEASPOON, half.unit)
        assertEquals("sare", half.name)
    }

    @Test fun pinchVsBakingPowder() {
        val pinch = p("un praf de sare")
        assertEquals(MeasureUnit.PINCH, pinch.unit)
        assertEquals("sare", pinch.name)
        val bp = p("1 plic praf de copt")
        assertEquals(MeasureUnit.SACHET, bp.unit)
        assertEquals("praf de copt", bp.name)
    }

    @Test fun articleWithoutUnitStaysText() {
        val r = p("o ceapă mare")
        assertNull(r.quantity)
        assertEquals("o ceapă mare", r.name)
    }

    @Test fun pinchesWithAdjective() {
        val r = p("2 prafuri bune de sare")
        assertEquals(2.0, r.quantity!!, 0.001)
        assertEquals(MeasureUnit.PINCH, r.unit)
        assertEquals("sare", r.name)
    }

    @Test fun approximateAmount() {
        val r = p("~ 850 grame de cireșe, cântărite gata curățate")
        assertEquals(850.0, r.quantity!!, 0.001)
        assertEquals(MeasureUnit.GRAM, r.unit)
        assertEquals("cireșe, cântărite gata curățate", r.name)
        assertEquals(MeasureUnit.GRAM, p("aprox. 200 g zahăr").unit)
    }

    @Test fun noAmount() {
        val r = p("Sare și piper după gust")
        assertNull(r.quantity)
    }
}

class ConverterTest {
    private fun c(line: String, english: String) = IngredientParser.parse(line).let { Converter.ingredient(it, english, it.name) }

    @Test fun flourToCups() = assertEquals("1 ⅔ cups flour (200 g)", c("200 g flour", "flour"))

    @Test fun romanianNameUsedForDensity() = assertEquals("1 cup sugar (200 g)", c("200 g zahăr", "sugar"))

    @Test fun mlToCups() = assertEquals("1 cup milk (250 ml)", c("250 ml lapte", "milk"))

    @Test fun litreToCups() = assertEquals("4 ¼ cups water (1 l)", c("1 l apă", "water"))

    @Test fun smallMassToTeaspoons() = assertEquals("2 ¼ tsp dry yeast (7 g)", c("7 g drojdie uscată", "dry yeast"))

    @Test fun saltToTeaspoon() = assertEquals("¾ tsp salt (5 g)", c("5 g sare", "salt"))

    @Test fun butterToCups() = assertEquals("½ cup butter (113 g)", c("113 g unt", "butter"))

    @Test fun unknownDensityKeepsWeight() = assertEquals("500 g chicken breast", c("500 g piept de pui", "chicken breast"))

    @Test fun spoonsStay() = assertEquals("2 tbsp oil", c("2 linguri ulei", "oil"))

    @Test fun count() = assertEquals("3 eggs", c("3 ouă", "eggs"))

    @Test fun pinch() = assertEquals("a pinch of salt", c("un praf de sare", "salt"))

    @Test fun pinches() = assertEquals("2 pinches of salt", c("2 prafuri bune de sare", "salt"))

    @Test fun cherries() = assertEquals("5 ½ cups cherries (850 g)", c("~ 850 grame de cireșe", "cherries"))

    @Test fun cloves() = assertEquals("2 cloves garlic", c("2 căței de usturoi", "garlic"))

    @Test fun rangeInCups() = assertEquals("1–1 ½ cups milk (250–350 ml)", c("250-350 ml lapte", "milk"))

    @Test fun stepsInline() {
        assertEquals("Add 1 cup (200 g) sugar and mix.", Converter.inSteps("Add 200 g sugar and mix."))
        assertEquals("Pour 1 cup (250 ml) of milk.", Converter.inSteps("Pour 250 ml of milk."))
        assertEquals("Bake 40 minutes at 180 degrees.", Converter.inSteps("Bake 40 minutes at 180 degrees."))
        assertEquals("Add 300 g chicken.", Converter.inSteps("Add 300 g chicken."))
    }
}

class ExtractorTest {

    @Test fun jsonLdGraphWithSections() {
        val html = """
            <html><head><title>Site</title>
            <script type="application/ld+json">
            {"@context":"https://schema.org","@graph":[
              {"@type":"WebPage","name":"Page"},
              {"@type":["Recipe"],"name":"Clătite &amp; dulceață",
               "recipeIngredient":["500 g făină","3 ouă","500 ml lapte"],
               "recipeInstructions":[
                 {"@type":"HowToSection","name":"Aluat","itemListElement":[
                    {"@type":"HowToStep","text":"Amestecă făina cu ouăle."},
                    {"@type":"HowToStep","text":"Adaugă laptele treptat."}]},
                 {"@type":"HowToStep","text":"2. Coace clătitele."}
               ]}
            ]}
            </script></head><body><p>Lots of blog text</p></body></html>
        """.trimIndent()
        val r = RecipeExtractor.extract(html)!!
        assertEquals("Clătite & dulceață", r.title)
        assertEquals(listOf("500 g făină", "3 ouă", "500 ml lapte"), r.ingredients.map { it.text })
        assertEquals(RawLine("Aluat", true), r.steps[0])
        assertEquals("Coace clătitele.", r.steps.last().text)
        assertEquals(4, r.steps.size)
    }

    @Test fun jsonLdInstructionsAsOneString() {
        val html = """
            <script type="application/ld+json">
            {"@type":"Recipe","name":"X","recipeIngredient":["1 cup flour"],
             "recipeInstructions":"Mix everything.\nBake for 20 minutes."}
            </script>
        """.trimIndent()
        val r = RecipeExtractor.extract(html)!!
        assertEquals(listOf("Mix everything.", "Bake for 20 minutes."), r.steps.map { it.text })
    }

    @Test fun romanianBlogWithoutStructuredData() {
        val html = """
            <html><head><meta property="og:title" content="Cozonac pufos | Blogul meu"></head><body>
            <nav><a>Ingrediente</a><a>Mod de preparare</a></nav>
            <article>
              <h1>Cozonac pufos</h1>
              <p>O poveste lungă despre bunica și sărbători, care nu ne interesează deloc în aplicație, dar apare pe toate blogurile de rețete din România.</p>
              <h2>Ingrediente</h2>
              <h3>Pentru aluat:</h3>
              <ul><li>1 kg făină</li><li>300 ml lapte</li><li>3 ouă</li></ul>
              <h3>Pentru umplutură:</h3>
              <ul><li>200 g nucă măcinată</li><li>100 g zahăr</li></ul>
              <div class="share-buttons">Distribuie pe Facebook</div>
              <h2>Mod de preparare</h2>
              <ol><li>Se amestecă făina cu laptele.</li><li>Se adaugă ouăle.</li></ol>
              <p>Poftă bună!</p>
              <div class="comments-area"><h3>Comentarii</h3><p>Super rețetă</p></div>
            </article></body></html>
        """.trimIndent()
        val r = RecipeExtractor.extract(html)!!
        assertEquals("Cozonac pufos", r.title)
        assertEquals(
            listOf("Pentru aluat", "1 kg făină", "300 ml lapte", "3 ouă", "Pentru umplutură", "200 g nucă măcinată", "100 g zahăr"),
            r.ingredients.map { it.text },
        )
        assertTrue(r.ingredients[0].isHeader)
        assertEquals(listOf("Se amestecă făina cu laptele.", "Se adaugă ouăle."), r.steps.map { it.text })
    }

    @Test fun brSeparatedBlogspot() {
        val html = """
            <div class="post-body">
            <b>Ingrediente:</b><br>- 500 g făină<br>- 2 ouă<br>- 1 plic drojdie<br><br>
            <b>Mod de preparare:</b><br>1. Frământăm aluatul.<br>2. Lăsăm la dospit 1 oră.<br>
            </div>
        """.trimIndent()
        val r = RecipeExtractor.extract(html)!!
        assertEquals(listOf("- 500 g făină", "- 2 ouă", "- 1 plic drojdie"), r.ingredients.map { it.text })
        assertEquals(listOf("Frământăm aluatul.", "Lăsăm la dospit 1 oră."), r.steps.map { it.text })
    }

    @Test fun descriptionOnlyStructuredStepsAreReplaced() {
        // Some SEO plugins publish the page description as the only "instruction".
        val html = """
            <html><head>
            <meta property="og:image" content="https://example.ro/poze/pandispan.jpg">
            <script type="application/ld+json">
            {"@type":"Recipe","name":"Pandișpan cu cireșe","image":{"@type":"ImageObject","url":"https://example.ro/poze/pandispan-mare.jpg"},
             "recipeIngredient":["5 ouă","200 g zahăr","250 g făină"],
             "recipeInstructions":[{"@type":"HowToStep","text":"Pandișpan cu cireșe - video - rețetă pufoasă, fără praf de copt. Prăjitură ..."}]}
            </script></head><body>
            <h2>Mod de preparare</h2>
            <p>Separăm ouăle și batem albușurile cu sarea până obținem o bezea tare și lucioasă.</p>
            <p><img src="pas1.jpg"></p>
            <p>Adăugăm zahărul treptat și continuăm să batem până se topește complet.</p>
            <p>Încorporăm gălbenușurile, apoi făina cernută, amestecând ușor cu o spatulă de jos în sus.</p>
            <p>Turnăm compoziția în tavă, presărăm cireșele și coacem 35-40 de minute la 175 de grade.</p>
            <h2>Comentarii</h2><p>Bravo!</p>
            </body></html>
        """.trimIndent()
        val r = RecipeExtractor.extract(html, "https://example.ro/pandispan")!!
        assertEquals(4, r.steps.size)
        assertTrue(r.steps[0].text.startsWith("Separăm ouăle"))
        assertEquals(listOf("5 ouă", "200 g zahăr", "250 g făină"), r.ingredients.map { it.text })
        assertEquals("https://example.ro/poze/pandispan-mare.jpg", r.imageUrl)
    }

    @Test fun longMethodHeadingWithSubheadingsAndNumberedParagraphs() {
        // Layout used by lauralaurentiu.ro: description-only JSON-LD, a long h3 for the method,
        // h3 sub-sections, numbered paragraphs with un-numbered notes, ads, then related recipes.
        val html = """
            <html><head><script type="application/ld+json">
            {"@type":"Recipe","name":"Pandișpan cu vișine","recipeIngredient":["5 ouă","200 de grame de zahăr"],
             "recipeInstructions":[{"@type":"HowToStep","text":"Pandișpan cu vișine &#8211; rețetă video. Prăjitură pufoasă &hellip;"}]}
            </script></head><body><article>
            <h2>Ingrediente Pandișpan cu vișine</h2>
            <ul class="Ingredients"><li>5 ouă</li><li>200 de grame de zahăr</li><li>2 prafuri bune de sare</li></ul>
            <p>Imediat mai jos, puteți urmări rețeta în format video. Aceeași rețetă o regăsiți și pe canalul de Youtube. Este o rețetă explicată pas cu pas, în stilul detaliat, care a devenit brandul casei.</p>
            <h3>Pandișpan cu vișine pufos și crescut – rețeta VIDEO</h3>
            <h3>Mod de preparare Pandișpan cu vișine – pufos și crescut, fără praf de copt – rețeta în format text, pas cu pas</h3>
            <p>1. Pentru început, m-am ocupat de vișine și le-am curățat de sâmburi.</p>
            <div class="code-block"><div data-fuse="ad"></div></div>
            <p>Precizez că se pot folosi și fructe congelate.</p>
            <p>2. Am pregătit o tavă de 35 x 21 de centimetri.</p>
            <h3>Pregătirea compoziției de pandișpan</h3>
            <p>3. Am separat albușurile de gălbenușuri.</p>
            <p>4. Am bătut gălbenușurile cu uleiul.</p>
            <h3>Coacerea</h3>
            <p>5. Am copt prăjitura 35 de minute.</p>
            <h3>Pandișpan cu vișine – servirea</h3>
            <p>Sper ca imaginea de mai jos să vă arate cât de pufos e.</p>
            <p>Sper să vă fi plăcut rețeta și să o încercați și voi.</p>
            <div class="shareIcons">fb</div>
            <h2>Rețete din aceeași categorie:</h2><h3>Prajitura cu spuma de capsuni</h3>
            <h3>4 comentarii la Pandișpan cu vișine</h3><p>buna ziua, a iesit minunat</p>
            </article></body></html>
        """.trimIndent()
        val r = RecipeExtractor.extract(html, "https://www.lauralaurentiu.ro/x.html")!!
        assertEquals(
            listOf(
                "Pentru început, m-am ocupat de vișine și le-am curățat de sâmburi.\nPrecizez că se pot folosi și fructe congelate.",
                "Am pregătit o tavă de 35 x 21 de centimetri.",
                "Pregătirea compoziției de pandișpan",
                "Am separat albușurile de gălbenușuri.",
                "Am bătut gălbenușurile cu uleiul.",
                "Coacerea",
                "Am copt prăjitura 35 de minute.",
            ),
            r.steps.map { it.text },
        )
        assertTrue(r.steps[2].isHeader)
        assertEquals(listOf("5 ouă", "200 de grame de zahăr"), r.ingredients.map { it.text })
    }

    @Test fun ogImageFallback() {
        val html = """
            <html><head><meta property="og:image" content="/img/a.jpg"></head><body>
            <h2>Ingrediente</h2><ul><li>1 ou</li><li>2 linguri zahăr</li></ul>
            <h2>Mod de preparare</h2><ol><li>Amestecăm tot.</li><li>Coacem.</li></ol>
            </body></html>
        """.trimIndent()
        assertEquals("https://example.ro/img/a.jpg", RecipeExtractor.extract(html, "https://example.ro/r/1")!!.imageUrl)
    }

    @Test fun nothingFound() = assertNull(RecipeExtractor.extract("<html><body><p>Hello</p></body></html>"))
}

class HelpersTest {
    @Test fun urls() {
        assertEquals("https://www.jamilacuisine.ro/cozonac/", Urls.find("Uite: https://www.jamilacuisine.ro/cozonac/ "))
        assertEquals("https://example.com/r", Urls.find("example.com/r"))
        assertNull(Urls.find("just some words"))
    }

    @Test fun romanianHint() {
        assertTrue(LanguageHints.looksRomanian("Se amestecă făina cu ouăle și laptele"))
        assertFalse(LanguageHints.looksRomanian("Mix the flour with the eggs and milk"))
        assertNotNull(Densities.gramsPerCup("făină"))
    }
}
