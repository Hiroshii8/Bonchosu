package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.data.settings.AppSettings
import com.hiroshi.bonchosu.ui.theme.ThemeSpec

fun AppSettings.themeSpec() = ThemeSpec(mode = theme, amoled = amoled, accent = accent, dynamic = dynamicColor, scale = uiSize.scale)
