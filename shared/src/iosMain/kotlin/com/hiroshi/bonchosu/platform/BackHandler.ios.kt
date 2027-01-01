package com.hiroshi.bonchosu.platform

import androidx.compose.runtime.Composable

@Composable
actual fun BackHandler(onBack: () -> Unit) = Unit

actual fun logWarning(tag: String, message: String, error: Throwable) {
    println("$tag: $message: $error")
}
