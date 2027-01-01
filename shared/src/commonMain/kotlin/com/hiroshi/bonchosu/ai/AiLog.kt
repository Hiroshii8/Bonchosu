package com.hiroshi.bonchosu.ai

/**
 * Why an AI call failed. Never logs keys, prompts or answers: only the model, the HTTP status and the error
 * message the API sent back. Silent until the app plugs in a [sink] (Android does, in debug builds only).
 */
object AiLog {
    var sink: (message: String, error: Throwable?) -> Unit = { _, _ -> }

    fun w(message: String, e: Throwable? = null) = sink(message, e)
}
