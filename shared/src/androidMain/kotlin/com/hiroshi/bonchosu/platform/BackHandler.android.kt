package com.hiroshi.bonchosu.platform

import androidx.compose.runtime.Composable

@Composable
actual fun BackHandler(onBack: () -> Unit) = androidx.activity.compose.BackHandler(onBack = onBack)

actual fun logWarning(tag: String, message: String, error: Throwable) {
    android.util.Log.w(tag, message, error)
}
