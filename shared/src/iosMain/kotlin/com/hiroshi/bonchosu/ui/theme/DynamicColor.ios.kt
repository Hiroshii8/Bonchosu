package com.hiroshi.bonchosu.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

actual val dynamicColorSupported: Boolean get() = false

@Composable
internal actual fun dynamicScheme(dark: Boolean): ColorScheme? = null
