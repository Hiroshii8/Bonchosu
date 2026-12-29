package com.hiroshi.bonchosu.ai

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Google Gemini over its REST API (generateContent), with an API key from Google AI Studio.
 * Like [ClaudeClient], every call asks for JSON matching a schema.
 */
class GeminiClient(private val keys: AiKeyStore) : AiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private val mapper = ObjectMapper()

    override suspend fun json(
        model: AiModel,
        system: String,
        user: String,
        schema: Map<String, Any>,
        effort: AiEffort,
        maxTokens: Long,
        apiKey: String?,
        images: List<AiImage>,
    ): AiReply = withContext(Dispatchers.IO) {
        val key = apiKey ?: keys.get(AiProvider.GEMINI) ?: return@withContext AiReply.NoKey
        val body = GeminiFormat.request(system, user, schema, effort, maxTokens, images)
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${model.id}:generateContent")
            // In a header, not the URL, so the key never ends up in logs of URLs.
            .header("x-goog-api-key", key)
            .post(mapper.writeValueAsString(body).toRequestBody("application/json".toMediaType()))
            .build()
        // Gemini's "high demand" 503s usually pass within seconds: try up to 3 times before giving up.
        var reply: AiReply = AiReply.Busy
        for (attempt in 0 until ATTEMPTS) {
            if (attempt > 0) delay(RETRY_DELAYS_MS[attempt - 1])
            reply = send(request, model)
            if (reply != AiReply.Busy) break
        }
        reply
    }

    private fun send(request: Request, model: AiModel): AiReply =
        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> GeminiFormat.answer(runCatching { mapper.readTree(text) }.getOrNull())
                    response.code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key not valid")) -> AiReply.BadKey
                    response.code == 401 || response.code == 403 -> AiReply.BadKey
                    response.code == 402 || (response.code == 400 && text.contains("billing", ignoreCase = true)) -> AiReply.NoCredit
                    // 429 "You exceeded your current quota": the key's quota for this model is used up, or (free tier,
                    // strongest models) there is none at all. Retrying soon won't help, unlike a plain rate limit.
                    response.code == 429 && text.contains("quota", ignoreCase = true) -> AiReply.NoQuota
                    response.code == 429 || response.code == 500 || response.code == 503 || response.code == 504 -> AiReply.Busy
                    else -> AiReply.Failed(response.code)
                }.also { r -> if (r !is AiReply.Ok) AiLog.w("gemini ${model.id}: HTTP ${response.code} ${r::class.simpleName} ${text.take(1500)}") }
            }
        } catch (e: javax.net.ssl.SSLException) {
            AiReply.SecureConnectionFailed.also { AiLog.w("gemini: secure connection failed", e) }
        } catch (e: IOException) {
            AiReply.Offline.also { AiLog.w("gemini: network", e) }
        }

    private companion object {
        const val ATTEMPTS = 3
        val RETRY_DELAYS_MS = longArrayOf(2_000, 5_000)
    }
}

/** Pure: building a generateContent request and reading its answer. Unit-tested on the JVM. */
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
    @Suppress("UNCHECKED_CAST")
    fun toGeminiSchema(node: Any?): Any? = when (node) {
        is Map<*, *> -> node.entries
            .filter { it.key != "additionalProperties" }
            .associate { (k, v) -> k as String to if (k == "type" && v is String) v.uppercase() else toGeminiSchema(v) }
        is List<*> -> node.map { toGeminiSchema(it) }
        else -> node
    }

    /** The JSON text of the first candidate, or why there is none. Thought parts are skipped. */
    fun answer(root: JsonNode?): AiReply {
        root ?: return AiReply.Failed(null)
        if (root.path("promptFeedback").has("blockReason")) return AiReply.NoAnswer
        val candidate = root.path("candidates").path(0)
        if (candidate.isMissingNode) return AiReply.NoAnswer
        if (candidate.path("finishReason").asText("STOP") != "STOP") return AiReply.NoAnswer // SAFETY, MAX_TOKENS…
        val text = candidate.path("content").path("parts")
            .filter { !it.path("thought").asBoolean(false) }
            .joinToString("") { it.path("text").asText("") }
        return if (text.isBlank()) AiReply.NoAnswer else AiReply.Ok(text)
    }
}
