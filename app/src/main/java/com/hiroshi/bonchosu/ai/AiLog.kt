package com.hiroshi.bonchosu.ai

import android.util.Log
import com.hiroshi.bonchosu.BuildConfig

/**
 * Why an AI call failed, in debug builds only (logcat tag "AI"). Never logs keys, prompts or answers:
 * only the model, the HTTP status and the error message the API sent back.
 */
object AiLog {
    fun w(message: String, e: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.w("AI", message, e)
    }
}
