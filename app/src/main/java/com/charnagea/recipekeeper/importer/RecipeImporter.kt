package com.charnagea.recipekeeper.importer

import com.charnagea.recipekeeper.core.Converter
import com.charnagea.recipekeeper.core.IngredientParser
import com.charnagea.recipekeeper.core.LanguageHints
import com.charnagea.recipekeeper.core.Line
import com.charnagea.recipekeeper.core.RecipeExtractor
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import java.io.Closeable
import java.io.IOException
import java.util.Locale

class ImportException(message: String) : Exception(message)

data class ImportedRecipe(
    val title: String,
    val originalTitle: String,
    val url: String,
    val language: String,
    val ingredients: List<Line>,
    val steps: List<Line>,
    val imageUrl: String,
)

/** On-device translation to English with Google ML Kit (no account or API key needed). */
class EnglishTranslator private constructor(private val client: Translator) : Closeable {

    suspend fun translate(text: String): String =
        if (text.isBlank()) text else runCatching { client.translate(text).await() }.getOrDefault(text)

    override fun close() = client.close()

    companion object {
        suspend fun detectLanguage(sample: String): String {
            val identifier = LanguageIdentification.getClient()
            val code = try {
                runCatching { identifier.identifyLanguage(sample).await() }.getOrDefault("und")
            } finally {
                identifier.close()
            }
            return if (code == "und" && LanguageHints.looksRomanian(sample)) "ro" else code
        }

        /** Returns null when the language is English or not supported. Downloads the model (~30 MB) once. */
        suspend fun open(languageTag: String): EnglishTranslator? {
            val source = TranslateLanguage.fromLanguageTag(languageTag) ?: return null
            if (source == TranslateLanguage.ENGLISH) return null
            val client = Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(TranslateLanguage.ENGLISH)
                    .build()
            )
            try {
                client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            } catch (e: Exception) {
                client.close()
                throw e
            }
            return EnglishTranslator(client)
        }
    }
}

object RecipeImporter {
    internal const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; SM-S928B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun languageName(tag: String): String =
        Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH).ifBlank { tag }

    suspend fun import(url: String, progress: (String) -> Unit): ImportedRecipe = withContext(Dispatchers.IO) {
        progress("Downloading the page…")
        val html = try {
            Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9,ro;q=0.8")
                .timeout(30_000)
                .followRedirects(true)
                .maxBodySize(0)
                .execute()
                .body()
        } catch (e: HttpStatusException) {
            throw ImportException("The site answered with error ${e.statusCode}. Try opening it in the browser and sharing it from there.")
        } catch (e: IOException) {
            throw ImportException("Couldn't download the page (${e.message ?: "no connection"}).")
        }

        progress("Finding the ingredients and steps…")
        val raw = RecipeExtractor.extract(html, url)
            ?: throw ImportException("Couldn't find a recipe on that page.")

        val sample = buildString {
            raw.ingredients.forEach { append(it.text).append(". ") }
            raw.steps.forEach { append(it.text).append(' ') }
        }.take(2000)
        val language = EnglishTranslator.detectLanguage(sample)

        val translator = if (language == "en" || language == "und") null else {
            progress("Getting the ${languageName(language)} → English translator (first time only)…")
            try {
                EnglishTranslator.open(language)
            } catch (e: Exception) {
                throw ImportException("Couldn't download the translation model. Check your connection and try again.")
            }
        }

        try {
            progress(if (translator != null) "Translating from ${languageName(language)}…" else "Converting amounts…")
            suspend fun tr(s: String): String = translator?.translate(s) ?: s

            val ingredients = raw.ingredients.map { line ->
                if (line.isHeader) {
                    Line(tr(line.text).trimEnd(':', ' '), line.text, isHeader = true)
                } else {
                    val parsed = IngredientParser.parse(line.text)
                    val name = tidyName(tr(parsed.name))
                    Line(Converter.ingredient(parsed, name, parsed.name), line.text)
                }
            }
            val steps = raw.steps.map { line ->
                if (line.isHeader) Line(tr(line.text).trimEnd(':', ' '), line.text, isHeader = true)
                else Line(Converter.inSteps(tr(line.text)), line.text)
            }
            ImportedRecipe(
                title = tr(raw.title),
                originalTitle = raw.title,
                url = url,
                language = if (translator != null) language else "en",
                ingredients = ingredients,
                steps = steps,
                imageUrl = raw.imageUrl,
            )
        } finally {
            translator?.close()
        }
    }

    /** "Flour." -> "flour", keeps acronyms like "UHT milk". */
    private fun tidyName(s: String): String {
        val t = s.trim().trimEnd('.')
        if (t.length > 1 && t[0].isUpperCase() && !t[1].isUpperCase()) return t.replaceFirstChar { it.lowercase() }
        return t
    }
}
