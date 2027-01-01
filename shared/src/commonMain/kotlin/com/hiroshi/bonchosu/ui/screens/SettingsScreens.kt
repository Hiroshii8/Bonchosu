package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.platform.LocalPlatform
import com.hiroshi.bonchosu.platform.AppLanguageSetting
import org.jetbrains.compose.resources.StringResource
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import com.hiroshi.bonchosu.data.settings.ThemeMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.saveable.rememberSaveable
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.data.settings.AppSettings
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.data.settings.AccentColor
import com.hiroshi.bonchosu.ui.components.Overline
import com.hiroshi.bonchosu.ui.theme.dynamicColorSupported
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val pendingCount = c.transactions.observePendingCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** The feature flag. Also flips the Android listener component so "off" really means off. */
    fun setAutoCapture(enabled: Boolean) = viewModelScope.launch {
        c.settings.setAutoCapture(enabled)
        c.captureController.applyFlag(enabled)
    }

    fun setConfirmMode(mode: ConfirmMode) = viewModelScope.launch {
        c.settings.setAutoConfirm(
            knownMerchants = mode != ConfirmMode.NEVER,
            confident = mode == ConfirmMode.CONFIDENT,
        )
    }
    fun setBaseCurrency(currency: Currency) = viewModelScope.launch { c.settings.setBaseCurrency(currency) }
    fun setBudgetAlerts(enabled: Boolean) = viewModelScope.launch {
        c.settings.setBudgetAlerts(enabled)
        if (enabled) c.budgetNotifier.check()
    }
    fun canNotify() = c.budgetNotifier.canNotify()
    fun accessGranted() = c.captureController.isAccessGranted()
}

enum class ConfirmMode(val title: StringResource, val hint: StringResource) {
    NEVER(Res.string.confirm_never, Res.string.confirm_never_hint),
    MERCHANTS(Res.string.confirm_merchants, Res.string.confirm_merchants_hint),
    CONFIDENT(Res.string.confirm_confident, Res.string.confirm_confident_hint),
}

private enum class AppLanguage(val tag: String?) { SYSTEM(null), ENGLISH("en"), INDONESIAN("in") }

private fun AppLanguageSetting.current(): AppLanguage {
    val lang = tag ?: return AppLanguage.SYSTEM
    return if (lang == "in" || lang == "id") AppLanguage.INDONESIAN else AppLanguage.ENGLISH
}

@Composable
fun SettingsScreen(nav: NavController) {
    val c = appContainer()
    val vm: SettingsViewModel = viewModel { SettingsViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(vm.accessGranted()) }
    var canNotify by remember { mutableStateOf(vm.canNotify()) }
    LifecycleResumeEffect(Unit) {
        granted = vm.accessGranted() // re-check after returning from Android's settings
        canNotify = vm.canNotify()
        onPauseOrDispose { }
    }
    val platform = LocalPlatform.current
    val askNotify = platform.notifications.permissionRequest { ok ->
        canNotify = vm.canNotify()
        vm.setBudgetAlerts(ok)
    }

    // A bottom-bar tab now, so no back button.
    ScreenScaffold(title = stringResource(Res.string.settings)) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(stringResource(Res.string.general)) }
            item {
                Group {
                    val languageLabel: @Composable (AppLanguage) -> String = {
                        stringResource(
                            when (it) {
                                AppLanguage.SYSTEM -> Res.string.language_system
                                AppLanguage.ENGLISH -> Res.string.language_english
                                AppLanguage.INDONESIAN -> Res.string.language_indonesian
                            }
                        )
                    }
                    PickRow(stringResource(Res.string.language), languageLabel(platform.language.current()), AppLanguage.entries, languageLabel) { lang ->
                        platform.language.set(lang.tag)
                    }
                    Line()
                    PickRow(
                        stringResource(Res.string.totals_currency), s.baseCurrency.code, Currency.entries,
                        { "${it.code} · ${it.displayName}" }, stringResource(Res.string.totals_currency_short),
                    ) { vm.setBaseCurrency(it) }
                    Line()
                    val mode = stringResource(
                        when (s.theme) {
                            ThemeMode.SYSTEM -> Res.string.theme_system_short
                            ThemeMode.LIGHT -> Res.string.theme_light
                            ThemeMode.DARK -> Res.string.theme_dark
                        }
                    )
                    val accent = stringResource(
                        when {
                            s.dynamicColor && dynamicColorSupported -> Res.string.wallpaper
                            s.accent == AccentColor.BLUE -> Res.string.accent_blue
                            s.accent == AccentColor.VIOLET -> Res.string.accent_violet
                            s.accent == AccentColor.ORANGE -> Res.string.accent_orange
                            else -> Res.string.accent_emerald
                        }
                    )
                    NavRow(stringResource(Res.string.appearance), value = stringResource(Res.string.appearance_summary, mode, accent)) {
                        nav.navigate(Routes.APPEARANCE)
                    }
                    Line()
                    Column(Modifier.padding(vertical = 8.dp)) {
                        SwitchRow(stringResource(Res.string.budget_alerts), null, s.budgetAlerts) { on ->
                            when {
                                !on -> vm.setBudgetAlerts(false)
                                vm.canNotify() -> vm.setBudgetAlerts(true)
                                else -> askNotify()
                            }
                        }
                        if (s.budgetAlerts && !canNotify) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(Res.string.notifications_blocked), fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = platform.notifications::openSettings) { Text(stringResource(Res.string.grant)) }
                            }
                        }
                    }
                }
            }

            item { Header(stringResource(Res.string.money_section)) }
            item {
                Group {
                    NavRow(stringResource(Res.string.wallets)) { nav.navigate(Routes.WALLETS) }
                    Line()
                    NavRow(stringResource(Res.string.categories)) { nav.navigate(Routes.CATEGORIES) }
                    Line()
                    NavRow(stringResource(Res.string.budgets)) { nav.navigate(Routes.BUDGETS) }
                    Line()
                    NavRow(stringResource(Res.string.recurring)) { nav.navigate(Routes.RECURRING) }
                }
            }

            item { Header(stringResource(Res.string.automation)) }
            item {
                Group {
                    if (platform.hasNotificationCapture) {
                        val apps = s.captureApps.orEmpty().size
                        val needsAttention = s.autoCaptureEnabled && (!granted || apps == 0)
                        NavRow(
                            stringResource(Res.string.capture_title),
                            value = when {
                                !s.autoCaptureEnabled -> stringResource(Res.string.state_off)
                                !granted -> stringResource(Res.string.state_needs_access)
                                apps == 0 -> stringResource(Res.string.capture_apps_choose)
                                else -> pluralStringResource(Res.plurals.state_on_apps, apps, apps)
                            },
                            valueColor = if (needsAttention) MaterialTheme.colorScheme.error else Brand.Muted,
                        ) { nav.navigate(Routes.AUTO_CAPTURE) }
                        Line()
                    }
                    NavRow(
                        stringResource(Res.string.ai_title),
                        value = stringResource(if (s.aiEnabled) Res.string.state_on else Res.string.state_off),
                    ) { nav.navigate(Routes.AI_SETTINGS) }
                }
            }

            item { Header(stringResource(Res.string.more_section)) }
            item {
                Group {
                    NavRow(stringResource(Res.string.tools), stringResource(Res.string.tools_hint)) { nav.navigate(Routes.TOOLS) }
                    Line()
                    NavRow(stringResource(Res.string.backup_title)) { nav.navigate(Routes.BACKUP) }
                }
            }

            item {
                Text(
                    stringResource(Res.string.version_n, platform.appVersion),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

// ---------- Tools ----------

@Composable
fun ToolsScreen(nav: NavController) {
    ScreenScaffold(title = stringResource(Res.string.tools), onBack = { nav.popBackStack() }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Group {
                NavRow(stringResource(Res.string.bill_title)) { nav.navigate(Routes.BILLS) }
                Line()
                NavRow(stringResource(Res.string.receipts_title)) { nav.navigate(Routes.RECEIPT_SCAN) }
                Line()
                NavRow(stringResource(Res.string.statement_title)) { nav.navigate(Routes.STATEMENT_IMPORT) }
                Line()
                NavRow(stringResource(Res.string.xl_title)) { nav.navigate(Routes.EXCEL) }
                Line()
                NavRow(stringResource(Res.string.insights_title)) { nav.navigate(Routes.INSIGHTS) }
            }
        }
    }
}

// ---------- Auto-capture ----------

@Composable
fun AutoCaptureScreen(nav: NavController) {
    val c = appContainer()
    val vm: SettingsViewModel = viewModel { SettingsViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pendingCount.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(vm.accessGranted()) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        granted = vm.accessGranted()
        onPauseOrDispose { }
    }

    ScreenScaffold(title = stringResource(Res.string.capture_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                SwitchRow(stringResource(Res.string.flag_auto_capture), stringResource(Res.string.flag_auto_capture_hint), s.autoCaptureEnabled) { on ->
                    vm.setAutoCapture(on)
                    when {
                        !on -> Unit
                        !vm.accessGranted() -> nav.navigate(Routes.CAPTURE_SETUP)
                        // Nothing is read until apps are picked, so go straight there.
                        s.captureApps.isNullOrEmpty() -> nav.navigate(Routes.CAPTURE_APPS)
                    }
                }
            }
            if (s.autoCaptureEnabled) {
                Group {
                    NavRow(
                        stringResource(Res.string.notification_access),
                        value = stringResource(if (granted) Res.string.access_granted else Res.string.grant),
                        valueColor = if (granted) Brand.Accent else MaterialTheme.colorScheme.error,
                    ) { nav.navigate(Routes.CAPTURE_SETUP) }
                    Line()
                    val apps = s.captureApps.orEmpty()
                    NavRow(
                        stringResource(Res.string.capture_apps_title),
                        subtitle = if (apps.isEmpty()) stringResource(Res.string.capture_apps_none_hint) else apps.joinToString(", ") { it.label },
                        value = apps.size.toString(),
                        valueColor = if (apps.isEmpty()) MaterialTheme.colorScheme.error else Brand.Muted,
                    ) { nav.navigate(Routes.CAPTURE_APPS) }
                    Line()
                    NavRow(stringResource(Res.string.to_review), value = pending.toString()) { nav.navigate(Routes.REVIEW) }
                }

                Header(stringResource(Res.string.confirm_auto))
                // The older three switches can be in any combination; show the most permissive one that is on.
                val mode = when {
                    s.autoSaveConfident || s.aiAutoConfirm -> ConfirmMode.CONFIDENT
                    s.autoConfirmKnownMerchants -> ConfirmMode.MERCHANTS
                    else -> ConfirmMode.NEVER
                }
                Group {
                    Column(Modifier.selectableGroup()) {
                        ConfirmMode.entries.forEachIndexed { i, m ->
                            if (i > 0) Line()
                            Row(
                                Modifier.fillMaxWidth()
                                    // Tapping the current choice changes nothing.
                                    .selectable(selected = m == mode, role = Role.RadioButton) { if (m != mode) vm.setConfirmMode(m) }
                                    .padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RadioButton(selected = m == mode, onClick = null)
                                Column {
                                    Text(stringResource(m.title), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    Text(stringResource(m.hint), fontSize = 13.sp, color = Brand.Muted)
                                }
                            }
                        }
                    }
                }

                Group {
                    ExpandRow(stringResource(Res.string.advanced), advanced) { advanced = !advanced }
                    if (advanced) {
                        Line()
                        NavRow(stringResource(Res.string.merchants_title), stringResource(Res.string.merchants_hint)) { nav.navigate(Routes.MERCHANT_RULES) }
                        Line()
                        NavRow(stringResource(Res.string.check_title), stringResource(Res.string.check_subtitle)) { nav.navigate(Routes.CAPTURE_CHECK) }
                    }
                }
                Box(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Overline(text, Modifier.padding(start = 4.dp, top = 10.dp))
}

/** A row showing the current choice; tapping it opens the list. */
@Composable
private fun <T> PickRow(
    title: String,
    value: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    subtitle: String? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        NavRow(title, subtitle, value) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(optionLabel(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}
