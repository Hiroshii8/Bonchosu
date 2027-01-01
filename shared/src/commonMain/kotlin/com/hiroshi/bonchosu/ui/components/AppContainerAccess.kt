package com.hiroshi.bonchosu.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.hiroshi.bonchosu.AppContainer

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }

@Composable
fun appContainer(): AppContainer = LocalAppContainer.current
