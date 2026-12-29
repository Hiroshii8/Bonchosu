package com.hiroshi.bonchosu.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration

/**
 * The one place the app talks to the Claude API. Every call asks for JSON matching a schema
 * (structured outputs), so the answer is always parseable.
 */
class ClaudeClient(private val keys: AiKeyStore) : AiClient {
    private var cached: Pair<String, AnthropicClient>? = null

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
        val key = apiKey ?: keys.get(AiProvider.CLAUDE) ?: return@withContext AiReply.NoKey
        val level = if (effort == AiEffort.LOW) OutputConfig.Effort.LOW else OutputConfig.Effort.MEDIUM
        val format = JsonOutputFormat.builder()
            .schema(JsonOutputFormat.Schema.builder().putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) }).build())
            .build()
        val params = MessageCreateParams.builder()
            .model(model.id)
            .maxTokens(maxTokens)
            .system(system)
            .apply {
                if (images.isEmpty()) addUserMessage(user)
                else addUserMessageOfContentBlockParams(
                    images.map { img ->
                        ContentBlockParam.ofImage(
                            Base64ImageSource.builder().data(img.base64).mediaType(Base64ImageSource.MediaType.of(img.mediaType)).build()
                        )
                    } + ContentBlockParam.ofText(user)
                )
            }
            .outputConfig(OutputConfig.builder().effort(level).format(format).build())
            .apply {
                // If Claude Opus declines a request, the API retries it on a fallback model it picks.
                // (Claude Haiku has no server-side fallback; a refusal there just comes back as NoAnswer.)
                if (model == AiModel.OPUS) {
                    putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                    putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                }
            }
            .build()
        try {
            val message = client(key).messages().create(params)
            when (val stop = message.stopReason().orElse(null)) {
                StopReason.REFUSAL, StopReason.MAX_TOKENS, StopReason.SCHEMA_ENFORCEMENT_FAILED -> {
                    AiLog.w("claude ${model.id}: no answer, stop=$stop")
                    AiReply.NoAnswer
                }
                else -> {
                    val text = message.content().flatMap { block -> block.text().map { listOf(it.text()) }.orElse(emptyList()) }.joinToString("")
                    if (text.isBlank()) AiReply.NoAnswer.also { AiLog.w("claude ${model.id}: empty text, stop=$stop") } else AiReply.Ok(text)
                }
            }
        } catch (e: UnauthorizedException) {
            AiReply.BadKey.also { AiLog.w("claude: key rejected", e) }
        } catch (e: PermissionDeniedException) {
            AiReply.BadKey.also { AiLog.w("claude: permission denied", e) }
        } catch (e: RateLimitException) {
            AiReply.Busy.also { AiLog.w("claude: rate limited", e) }
        } catch (e: AnthropicServiceException) {
            AiLog.w("claude ${model.id}: HTTP ${e.statusCode()}", e)
            when {
                // Out of credit comes back as 400 "Your credit balance is too low…" (or 402 billing).
                e.statusCode() == 402 || e.message.orEmpty().contains("credit balance", ignoreCase = true) -> AiReply.NoCredit
                e.statusCode() == 529 -> AiReply.Busy // overloaded
                else -> AiReply.Failed(e.statusCode())
            }
        } catch (e: AnthropicIoException) {
            val tls = generateSequence(e as Throwable) { it.cause }.any { it is javax.net.ssl.SSLException }
            (if (tls) AiReply.SecureConnectionFailed else AiReply.Offline).also { AiLog.w("claude: network", e) }
        }
    }

    @Synchronized
    private fun client(key: String): AnthropicClient {
        cached?.let { (k, c) -> if (k == key) return c else c.close() }
        val c = AnthropicOkHttpClient.builder()
            .apiKey(key)
            .timeout(Duration.ofSeconds(90))
            .maxRetries(2)
            .build()
        cached = key to c
        return c
    }
}
