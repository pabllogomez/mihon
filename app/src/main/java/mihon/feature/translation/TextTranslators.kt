package mihon.feature.translation

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale

/** Translates the texts of a page, given in reading order, into as many translations. */
fun interface TextTranslator {

    /**
     * @param from the language tag of the texts, or null when it isn't known.
     * @param to the language tag to translate into.
     */
    suspend fun translate(texts: List<String>, from: String?, to: String): List<String>
}

class TranslationException(message: String) : Exception(message)

private fun String.baseLanguage() = substringBefore('-')

/**
 * Google Translate's web endpoint, which needs no key. It isn't an official API, so it may stop working.
 */
class GoogleTextTranslator(
    private val network: NetworkHelper,
    private val json: Json,
) : TextTranslator {

    override suspend fun translate(texts: List<String>, from: String?, to: String): List<String> {
        // One request takes the whole page, a text per line, as the translations keep the line breaks
        val joined = request(texts.joinToString("\n"), from, to).split("\n")
        if (joined.size == texts.size) return joined.map { it.trim() }
        return texts.map { request(it, from, to).trim() }
    }

    private suspend fun request(text: String, from: String?, to: String): String {
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t" +
            "&sl=${from?.baseLanguage() ?: "auto"}&tl=${to.baseLanguage()}"
        val body = FormBody.Builder().add("q", text).build()
        val response = with(json) {
            network.client.newCall(POST(url, body = body)).awaitSuccess().parseAs<JsonArray>()
        }
        return response[0].jsonArray.joinToString("") { segment ->
            segment.jsonArray[0].jsonPrimitive.contentOrNull.orEmpty()
        }
    }
}

/** Google's on-device translation, which downloads each language's model once and then works offline. */
class MlKitTextTranslator : TextTranslator {

    override suspend fun translate(texts: List<String>, from: String?, to: String): List<String> {
        val source = from?.let { TranslateLanguage.fromLanguageTag(it.baseLanguage()) }
            ?: throw TranslationException("ML Kit can't translate from ${from ?: "an unknown language"}")
        val target = TranslateLanguage.fromLanguageTag(to.baseLanguage())
            ?: throw TranslationException("ML Kit can't translate to $to")
        val options = TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
        return Translation.getClient(options).use { translator ->
            Tasks.await(translator.downloadModelIfNeeded())
            texts.map { Tasks.await(translator.translate(it)) }
        }
    }
}

/** Google's Gemini, with the user's own API key from Google AI Studio. */
class GeminiTextTranslator(
    private val network: NetworkHelper,
    private val json: Json,
    private val apiKey: String,
) : TextTranslator {

    override suspend fun translate(texts: List<String>, from: String?, to: String): List<String> {
        if (apiKey.isBlank()) throw TranslationException("No Gemini API key in the translation settings")
        val fromName = from?.let { Locale.forLanguageTag(it).getDisplayName(Locale.ENGLISH) } ?: "their language"
        val toName = Locale.forLanguageTag(to).getDisplayName(Locale.ENGLISH)
        val prompt = "Translate these texts from a comic page from $fromName to $toName. They are speech bubbles " +
            "and captions in reading order, read by OCR, so fix obvious recognition mistakes. Keep the tone and " +
            "keep them short. Answer with only a JSON array of strings, one translation for each text, in the " +
            "same order.\n" + buildJsonArray { texts.forEach { add(it) } }
        val request = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) }
                    },
                )
            }
            putJsonObject("generationConfig") { put("responseMimeType", "application/json") }
        }
        val body = request.toString().toRequestBody("application/json".toMediaType())
        val response = with(json) {
            network.client.newCall(POST(GEMINI_URL, headersOf("x-goog-api-key", apiKey), body))
                .awaitSuccess()
                .parseAs<JsonObject>()
        }
        val answer = response["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull
            ?: throw TranslationException("Gemini gave no translation")
        val translations = json.parseToJsonElement(answer).jsonArray.map { it.jsonPrimitive.contentOrNull.orEmpty() }
        if (translations.size != texts.size) throw TranslationException("Gemini gave a translation of another length")
        return translations
    }

    private companion object {
        // The alias follows Google's current Flash model, which has a free tier
        const val GEMINI_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent"
    }
}
