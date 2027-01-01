package com.hiroshi.bonchosu

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.hiroshi.bonchosu.platform.LocalPlatform
import com.hiroshi.bonchosu.ui.AppRoot
import com.hiroshi.bonchosu.ui.components.LocalAppContainer
import com.hiroshi.bonchosu.ui.theme.BonchosuTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.UIKit.UIViewController

private val container by lazy { IosAppContainer().also(::startUp) }

/** What BonchosuApplication does on Android, minus the background jobs: iOS catches up when opened. */
@OptIn(FlowPreview::class)
private fun startUp(c: IosAppContainer) {
    c.appScope.launch {
        c.recurring.runDue()
        if (!c.settings.merchantRulesRebuilt()) {
            runCatching { c.transactions.rebuildMerchantRules() }.onSuccess { c.settings.setMerchantRulesRebuilt() }
        }
    }
    c.appScope.launch {
        combine(c.settings.settings.map { it.aiEnabled }.distinctUntilChanged(), c.db.aiDao().observeUncheckedCount()) { on, n -> on && n > 0 }
            .debounce(2_000)
            .collect { due -> if (due && c.aiKeys.hasKey(c.settings.current().aiModel.provider)) runCatching { c.aiCheck.run() } }
    }
}

/** The whole app, for the Swift shell to show. */
fun MainViewController(): UIViewController {
    val platform = iosPlatform()
    val initial = runBlocking { container.settings.current() }.themeSpec()
    return ComposeUIViewController {
        val spec by remember { container.settings.settings.map { it.themeSpec() } }.collectAsState(initial)
        BonchosuTheme(spec) {
            CompositionLocalProvider(LocalAppContainer provides container, LocalPlatform provides platform) {
                AppRoot()
            }
        }
    }
}
