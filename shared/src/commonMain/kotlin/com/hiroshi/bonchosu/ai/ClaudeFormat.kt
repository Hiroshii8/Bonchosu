package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiModel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Pure: building a Messages API request and reading what comes back. */
object ClaudeFormat {

    fun request(
        model: AiModel, system: String, user: String, schema: Map<String, Any>, effort: AiEffort, maxTokens: Long,
        images: List<AiImage> = emptyList(),
    ): JsonObject {
        val content: Any = if (images.isEmpty()) user else {
            images.map {
                mapOf("type" to "image", "source" to mapOf("type" to "base64", "media_type" to it.mediaType, "data" to it.base64))
            } + mapOf("type" to "text", "text" to user)
        }
        val body = buildMap<String, Any> {
            put("model", model.id)
            put("max_tokens", maxTokens)
            put("system", system)
            put("messages", listOf(mapOf("role" to "user", "content" to content)))
            put(
                "output_config",
                mapOf(
                    "effort" to if (effort == AiEffort.LOW) "low" else "medium",
                    "format" to mapOf("type" to "json_schema", "schema" to schema),
                ),
            )
            if (model == AiModel.OPUS) put("fallbacks", "default")
        }
        return toJson(body) as JsonObject
    }

    /** A successful response: the joined text blocks, or [AiReply.NoAnswer] when it was declined or cut off. */
    fun answer(root: JsonElement?, model: AiModel): AiReply {
        if (root["content"] !is JsonArray) return AiReply.Failed(null).also { AiLog.w("claude ${model.id}: unreadable answer") }
        val stop = root["stop_reason"].text()
        if (stop == "refusal" || stop == "max_tokens" || stop == "schema_enforcement_failed") {
            AiLog.w("claude ${model.id}: no answer, stop=$stop")
            return AiReply.NoAnswer
        }
        val text = root["content"].items().filter { it["type"].text() == "text" }.joinToString("") { it["text"].text() }
        return if (text.isBlank()) AiReply.NoAnswer.also { AiLog.w("claude ${model.id}: empty text, stop=$stop") } else AiReply.Ok(text)
    }

    /** What an error status means for the person using the app. */
    fun error(status: Int, body: String): AiReply = when {
        status == 401 || status == 403 -> AiReply.BadKey
        status == 429 || status == 529 -> AiReply.Busy // rate limited or overloaded
        // Out of credit comes back as 400 "Your credit balance is too low…" (or 402 billing).
        status == 402 || body.contains("credit balance", ignoreCase = true) -> AiReply.NoCredit
        else -> AiReply.Failed(status)
    }
}
