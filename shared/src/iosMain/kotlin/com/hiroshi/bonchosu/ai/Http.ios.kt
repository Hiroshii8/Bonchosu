package com.hiroshi.bonchosu.ai

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin, config)

// NSURLError codes -1200 (secure connection failed) to -1206 (client certificate required).
internal actual fun isTlsError(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.any { it is DarwinHttpRequestException && it.origin.code in -1206L..-1200L }
