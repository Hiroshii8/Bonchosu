package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AiProvider

/** How much the model should think before answering: LOW for quick sorting, MEDIUM for writing insights. */
enum class AiEffort { LOW, MEDIUM }

/** How a call to the AI ended. Only [Ok] carries an answer. */
sealed interface AiReply {
    data class Ok(val json: String) : AiReply
    /** No API key saved yet. */
    data object NoKey : AiReply
    /** The key was rejected (wrong, revoked, or without access). */
    data object BadKey : AiReply
    /** Too many requests or overloaded for now: try again later. */
    data object Busy : AiReply
    /** The account has no credit left (or no billing set up): nothing works until it's topped up. */
    data object NoCredit : AiReply
    /** The key has no quota left for this model (or none on its plan): try a cheaper model, wait, or enable billing. */
    data object NoQuota : AiReply
    /** No connection. */
    data object Offline : AiReply
    /** A secure (HTTPS) connection couldn't be set up: something on the network is intercepting it. */
    data object SecureConnectionFailed : AiReply
    /** The model declined, or the answer was cut off: nothing usable came back. */
    data object NoAnswer : AiReply
    data class Failed(val status: Int?) : AiReply
}

/** A picture sent with a request (a receipt photo), already shrunk and JPEG-encoded. */
class AiImage(val base64: String, val mediaType: String = "image/jpeg")

/** One request, one JSON answer matching [schema]. Claude and Gemini both implement it. */
interface AiClient {
    /**
     * @param schema a JSON schema for the answer, as plain maps and lists.
     * @param apiKey a key to try instead of the saved one (the "Test" button).
     * @param images pictures to read along with [user] (shown before the text).
     */
    suspend fun json(
        model: AiModel,
        system: String,
        user: String,
        schema: Map<String, Any>,
        effort: AiEffort,
        maxTokens: Long,
        apiKey: String? = null,
        images: List<AiImage> = emptyList(),
    ): AiReply
}

/** Sends each request to the provider of the model you picked. */
class AiRouter(private val claude: AiClient, private val gemini: AiClient) : AiClient {
    override suspend fun json(
        model: AiModel, system: String, user: String, schema: Map<String, Any>, effort: AiEffort, maxTokens: Long, apiKey: String?,
        images: List<AiImage>,
    ): AiReply = when (model.provider) {
        AiProvider.CLAUDE -> claude
        AiProvider.GEMINI -> gemini
    }.json(model, system, user, schema, effort, maxTokens, apiKey, images)
}
