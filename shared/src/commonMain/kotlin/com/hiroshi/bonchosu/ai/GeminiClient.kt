package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AiProvider
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Google Gemini over its REST API (generateContent), with an API key from Google AI Studio.
 * Like [ClaudeClient], every call asks for JSON matching a schema.
 */
class GeminiClient(private val keys: ApiKeys, private val http: HttpClient) : AiClient {

    override suspend fun json(
        model: AiModel,
        system: String,
        user: String,
        schema: Map<String, Any>,
        effort: AiEffort,
        maxTokens: Long,
        apiKey: String?,
        images: List<AiImage>,
    ): AiReply = withContext(Dispatchers.Default) {
        val key = apiKey ?: keys.get(AiProvider.GEMINI) ?: return@withContext AiReply.NoKey
        val body = toJson(GeminiFormat.request(system, user, schema, effort, maxTokens, images)).toString()
        // Gemini's "high demand" 503s usually pass within seconds: try up to 3 times before giving up.
        var reply: AiReply = AiReply.Busy
        for (attempt in 0 until ATTEMPTS) {
            if (attempt > 0) delay(RETRY_DELAYS_MS[attempt - 1])
            reply = send(key, body, model)
            if (reply != AiReply.Busy) break
        }
        reply
    }

    private suspend fun send(key: String, body: String, model: AiModel): AiReply =
        try {
            val response = http.post("https://generativelanguage.googleapis.com/v1beta/models/${model.id}:generateContent") {
                // In a header, not the URL, so the key never ends up in logs of URLs.
                header("x-goog-api-key", key)
                setBody(TextContent(body, ContentType.Application.Json))
                timeout { connectTimeoutMillis = 20_000; socketTimeoutMillis = 120_000 }
            }
            val code = response.status.value
            val text = response.bodyAsText()
            when {
                code in 200..299 -> GeminiFormat.answer(parseJson(text))
                code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key not valid")) -> AiReply.BadKey
                code == 401 || code == 403 -> AiReply.BadKey
                code == 402 || (code == 400 && text.contains("billing", ignoreCase = true)) -> AiReply.NoCredit
                // 429 "You exceeded your current quota": the key's quota for this model is used up, or (free tier,
                // strongest models) there is none at all. Retrying soon won't help, unlike a plain rate limit.
                code == 429 && text.contains("quota", ignoreCase = true) -> AiReply.NoQuota
                code == 429 || code == 500 || code == 503 || code == 504 -> AiReply.Busy
                else -> AiReply.Failed(code)
            }.also { r -> if (r !is AiReply.Ok) AiLog.w("gemini ${model.id}: HTTP $code ${r::class.simpleName} ${text.take(1500)}") }
        } catch (e: IOException) {
            (if (isTlsError(e)) AiReply.SecureConnectionFailed else AiReply.Offline).also { AiLog.w("gemini: network", e) }
        }

    private companion object {
        const val ATTEMPTS = 3
        val RETRY_DELAYS_MS = longArrayOf(2_000, 5_000)
    }
}

/** Pure: building a generateContent request and reading its answer. */
object GeminiFormat {

    fun request(
        system: String, user: String, schema: Map<String, Any>, effort: AiEffort, maxTokens: Long,
        images: List<AiImage> = emptyList(),
    ): Map<String, Any> = mapOf(
        "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to system))),
        "contents" to listOf(
            mapOf(
                "role" to "user",
                // Pictures first, then the text, as recommended for image questions.
                "parts" to images.map { mapOf("inlineData" to mapOf("mimeType" to it.mediaType, "data" to it.base64)) } +
                    listOf(mapOf("text" to user)),
            )
        ),
        "generationConfig" to mapOf(
            "responseMimeType" to "application/json",
            "responseSchema" to toGeminiSchema(schema),
            "maxOutputTokens" to maxTokens,
            "thinkingConfig" to mapOf("thinkingLevel" to if (effort == AiEffort.LOW) "LOW" else "MEDIUM"),
        ),
    )

    /**
     * Gemini's responseSchema is an OpenAPI-style subset: type names in capitals and no additionalProperties
     * (extra fields are ignored by our parsers anyway).
     */
    fun toGeminiSchema(node: Any?): Any? = when (node) {
        is Map<*, *> -> node.entries
            .filter { it.key != "additionalProperties" }
            .associate { (k, v) -> k as String to if (k == "type" && v is String) v.uppercase() else toGeminiSchema(v) }
        is List<*> -> node.map { toGeminiSchema(it) }
        else -> node
    }

    /** The JSON text of the first candidate, or why there is none. Thought parts are skipped. */
    fun answer(root: JsonElement?): AiReply {
        if (root !is JsonObject) return AiReply.Failed(null)
        if (root["promptFeedback"]["blockReason"] != null) return AiReply.NoAnswer
        val candidate = root["candidates"].items().firstOrNull() ?: return AiReply.NoAnswer
        if (candidate["finishReason"].text("STOP") != "STOP") return AiReply.NoAnswer // SAFETY, MAX_TOKENS…
        val text = candidate["content"]["parts"].items()
            .filter { !it["thought"].bool() }
            .joinToString("") { it["text"].text() }
        return if (text.isBlank()) AiReply.NoAnswer else AiReply.Ok(text)
    }
}
