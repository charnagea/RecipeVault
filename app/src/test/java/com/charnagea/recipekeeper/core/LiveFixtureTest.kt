package com.charnagea.recipekeeper.core

import org.junit.Test
import java.io.File

class LiveFixtureTest {
    @Test fun printFixtures() {
        val dir = File("src/test/resources/fixtures")
        dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
            val r = RecipeExtractor.extract(f.readText(), "https://www.lauralaurentiu.ro/x.html")
            println("===== ${f.name}")
            if (r == null) { println("NULL"); return@forEach }
            println("TITLE: ${r.title}\nIMAGE: ${r.imageUrl}")
            r.ingredients.forEach { l ->
                val p = IngredientParser.parse(l.text)
                println((if (l.isHeader) "  ## " else "  - ") + l.text + "   =>  " + Converter.ingredient(p, p.name, p.name))
            }
            r.steps.forEach { println((if (it.isHeader) "  ## " else "  * ") + it.text.replace("\n", " ⏎ ")) }
        }
    }
}
