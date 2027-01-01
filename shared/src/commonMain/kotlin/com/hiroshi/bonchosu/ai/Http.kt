package com.hiroshi.bonchosu.ai

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout

/** OkHttp on Android, URLSession on iOS. */
internal expect fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient

/** Whether a secure (HTTPS) connection couldn't be set up, as opposed to there being no connection. */
internal expect fun isTlsError(e: Throwable): Boolean

internal fun HttpClientConfig<*>.aiSetup() {
    expectSuccess = false // error statuses are read, not thrown
    install(HttpTimeout)
}

/** One client for every AI call. */
fun aiHttpClient(): HttpClient = platformHttpClient { aiSetup() }
