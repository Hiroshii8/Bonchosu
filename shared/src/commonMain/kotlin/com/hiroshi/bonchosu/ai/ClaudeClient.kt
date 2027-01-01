package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AiProvider
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.random.Random

/**
 * The one place the app talks to the Claude API (POST /v1/messages; there is no multiplatform SDK). Every call asks
 * for JSON matching a schema (structured outputs), so the answer is always parseable.
 */
class ClaudeClient(private val keys: ApiKeys, private val http: HttpClient) : AiClient {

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
        val key = apiKey ?: keys.get(AiProvider.CLAUDE) ?: return@withContext AiReply.NoKey
        val body = ClaudeFormat.request(model, system, user, schema, effort, maxTokens, images).toString()
        try {
            val response = send(key, model, body)
            val status = response.status.value
            val text = response.bodyAsText()
            if (status in 200..299) ClaudeFormat.answer(parseJson(text), model)
            else ClaudeFormat.error(status, text).also { AiLog.w("claude ${model.id}: HTTP $status ${text.take(1500)}") }
        } catch (e: IOException) {
            (if (isTlsError(e)) AiReply.SecureConnectionFailed else AiReply.Offline).also { AiLog.w("claude: network", e) }
        }
    }

    /** Sends, retrying up to [MAX_RETRIES] times what Anthropic's SDKs retry: no connection, 408, 409, 429 and 5xx. */
    private suspend fun send(key: String, model: AiModel, body: String): HttpResponse {
        var retries = 0
        while (true) {
            var wait: Long? = null
            try {
                val response = http.post(URL) {
                    header("x-api-key", key)
                    header("anthropic-version", "2023-06-01")
                    // If Claude Opus declines a request, the API retries it on a fallback model it picks.
                    // (Claude Haiku has no server-side fallback; a refusal there just comes back as NoAnswer.)
                    if (model == AiModel.OPUS) header("anthropic-beta", "server-side-fallback-2026-07-01")
                    setBody(TextContent(body, ContentType.Application.Json))
                    timeout { requestTimeoutMillis = TIMEOUT_MS }
                }
                if (retries == MAX_RETRIES || !retryable(response)) return response
                wait = retryAfterMs(response)
            } catch (e: IOException) {
                if (retries == MAX_RETRIES || isTlsError(e)) throw e
            }
            delay(wait ?: backoffMs(retries))
            retries++
        }
    }

    private fun retryable(r: HttpResponse): Boolean = when (r.headers["x-should-retry"]) {
        "true" -> true
        "false" -> false
        else -> r.status.value.let { it == 408 || it == 409 || it == 429 || it >= 500 }
    }

    private fun retryAfterMs(r: HttpResponse): Long? {
        val ms = r.headers["retry-after-ms"]?.toLongOrNull() ?: r.headers["retry-after"]?.toLongOrNull()?.times(1000)
        return ms?.takeIf { it in 1..60_000 }
    }

    private fun backoffMs(retries: Int): Long = (minOf(500L shl retries, 8_000L) * (1 - 0.25 * Random.nextDouble())).toLong()

    private companion object {
        const val URL = "https://api.anthropic.com/v1/messages"
        const val TIMEOUT_MS = 90_000L
        const val MAX_RETRIES = 2
    }
}
