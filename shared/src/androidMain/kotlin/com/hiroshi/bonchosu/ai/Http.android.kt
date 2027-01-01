package com.hiroshi.bonchosu.ai

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import javax.net.ssl.SSLException

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp, config)

// With several addresses to try, OkHttp keeps the later failures as "suppressed", so look there too.
internal actual fun isTlsError(e: Throwable): Boolean =
    e is SSLException || (e.suppressedExceptions + listOfNotNull(e.cause)).any(::isTlsError)
