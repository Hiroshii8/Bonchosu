package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiProvider

/** Where the saved API keys come from (the Keystore on Android). */
fun interface ApiKeys {
    fun get(p: AiProvider): String?
}
