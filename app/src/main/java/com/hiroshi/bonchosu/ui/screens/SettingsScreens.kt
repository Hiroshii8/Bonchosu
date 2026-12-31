package com.hiroshi.bonchosu.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.ui.res.pluralStringResource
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.BuildConfig
import com.hiroshi.bonchosu.R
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

enum class ConfirmMode(val title: Int, val hint: Int) {
    NEVER(R.string.confirm_never, R.string.confirm_never_hint),
    MERCHANTS(R.string.confirm_merchants, R.string.confirm_merchants_hint),
    CONFIDENT(R.string.confirm_confident, R.string.confirm_confident_hint),
}

private enum class AppLanguage(val tag: String?) { SYSTEM(null), ENGLISH("en"), INDONESIAN("in") }

private fun currentLanguage(): AppLanguage {
    val lang = AppCompatDelegate.getApplicationLocales()[0]?.language ?: return AppLanguage.SYSTEM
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
    val context = LocalContext.current
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        canNotify = vm.canNotify()
        vm.setBudgetAlerts(ok)
    }
    val notificationSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }

    // A bottom-bar tab now, so no back button.
    ScreenScaffold(title = stringResource(R.string.settings)) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(stringResource(R.string.general)) }
            item {
                Group {
                    val languageLabel: @Composable (AppLanguage) -> String = {
                        stringResource(
                            when (it) {
                                AppLanguage.SYSTEM -> R.string.language_system
                                AppLanguage.ENGLISH -> R.string.language_english
                                AppLanguage.INDONESIAN -> R.string.language_indonesian
                            }
                        )
                    }
                    PickRow(stringResource(R.string.language), languageLabel(currentLanguage()), AppLanguage.entries, languageLabel) { lang ->
                        // AppCompat stores the choice and recreates the screen in the new language.
                        AppCompatDelegate.setApplicationLocales(
                            lang.tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList()
                        )
                    }
                    Line()
                    PickRow(
                        stringResource(R.string.totals_currency), s.baseCurrency.code, Currency.entries,
                        { "${it.code} · ${it.displayName}" }, stringResource(R.string.totals_currency_short),
                    ) { vm.setBaseCurrency(it) }
                    Line()
                    val mode = stringResource(
                        when (s.theme) {
                            ThemeMode.SYSTEM -> R.string.theme_system_short
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                        }
                    )
                    val accent = stringResource(
                        when {
                            s.dynamicColor && dynamicColorSupported -> R.string.wallpaper
                            s.accent == AccentColor.BLUE -> R.string.accent_blue
                            s.accent == AccentColor.VIOLET -> R.string.accent_violet
                            s.accent == AccentColor.ORANGE -> R.string.accent_orange
                            else -> R.string.accent_emerald
                        }
                    )
                    NavRow(stringResource(R.string.appearance), value = stringResource(R.string.appearance_summary, mode, accent)) {
                        nav.navigate(Routes.APPEARANCE)
                    }
                    Line()
                    Column(Modifier.padding(vertical = 8.dp)) {
                        SwitchRow(stringResource(R.string.budget_alerts), null, s.budgetAlerts) { on ->
                            when {
                                !on -> vm.setBudgetAlerts(false)
                                vm.canNotify() -> vm.setBudgetAlerts(true)
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else -> { vm.setBudgetAlerts(true); notificationSettings() }
                            }
                        }
                        if (s.budgetAlerts && !canNotify) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.notifications_blocked), fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = notificationSettings) { Text(stringResource(R.string.grant)) }
                            }
                        }
                    }
                }
            }

            item { Header(stringResource(R.string.money_section)) }
            item {
                Group {
                    NavRow(stringResource(R.string.wallets)) { nav.navigate(Routes.WALLETS) }
                    Line()
                    NavRow(stringResource(R.string.categories)) { nav.navigate(Routes.CATEGORIES) }
                    Line()
                    NavRow(stringResource(R.string.budgets)) { nav.navigate(Routes.BUDGETS) }
                    Line()
                    NavRow(stringResource(R.string.recurring)) { nav.navigate(Routes.RECURRING) }
                }
            }

            item { Header(stringResource(R.string.automation)) }
            item {
                Group {
                    val apps = s.captureApps.orEmpty().size
                    val needsAttention = s.autoCaptureEnabled && (!granted || apps == 0)
                    NavRow(
                        stringResource(R.string.capture_title),
                        value = when {
                            !s.autoCaptureEnabled -> stringResource(R.string.state_off)
                            !granted -> stringResource(R.string.state_needs_access)
                            apps == 0 -> stringResource(R.string.capture_apps_choose)
                            else -> pluralStringResource(R.plurals.state_on_apps, apps, apps)
                        },
                        valueColor = if (needsAttention) MaterialTheme.colorScheme.error else Brand.Muted,
                    ) { nav.navigate(Routes.AUTO_CAPTURE) }
                    Line()
                    NavRow(
                        stringResource(R.string.ai_title),
                        value = stringResource(if (s.aiEnabled) R.string.state_on else R.string.state_off),
                    ) { nav.navigate(Routes.AI_SETTINGS) }
                }
            }

            item { Header(stringResource(R.string.more_section)) }
            item {
                Group {
                    NavRow(stringResource(R.string.tools), stringResource(R.string.tools_hint)) { nav.navigate(Routes.TOOLS) }
                    Line()
                    NavRow(stringResource(R.string.backup_title)) { nav.navigate(Routes.BACKUP) }
                }
            }

            item {
                Text(
                    stringResource(R.string.version_n, BuildConfig.VERSION_NAME),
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
    ScreenScaffold(title = stringResource(R.string.tools), onBack = { nav.popBackStack() }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Group {
                NavRow(stringResource(R.string.bill_title)) { nav.navigate(Routes.BILLS) }
                Line()
                NavRow(stringResource(R.string.receipts_title)) { nav.navigate(Routes.RECEIPT_SCAN) }
                Line()
                NavRow(stringResource(R.string.statement_title)) { nav.navigate(Routes.STATEMENT_IMPORT) }
                Line()
                NavRow(stringResource(R.string.xl_title)) { nav.navigate(Routes.EXCEL) }
                Line()
                NavRow(stringResource(R.string.insights_title)) { nav.navigate(Routes.INSIGHTS) }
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

    ScreenScaffold(title = stringResource(R.string.capture_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                SwitchRow(stringResource(R.string.flag_auto_capture), stringResource(R.string.flag_auto_capture_hint), s.autoCaptureEnabled) { on ->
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
                        stringResource(R.string.notification_access),
                        value = stringResource(if (granted) R.string.access_granted else R.string.grant),
                        valueColor = if (granted) Brand.Accent else MaterialTheme.colorScheme.error,
                    ) { nav.navigate(Routes.CAPTURE_SETUP) }
                    Line()
                    val apps = s.captureApps.orEmpty()
                    NavRow(
                        stringResource(R.string.capture_apps_title),
                        subtitle = if (apps.isEmpty()) stringResource(R.string.capture_apps_none_hint) else apps.joinToString(", ") { it.label },
                        value = apps.size.toString(),
                        valueColor = if (apps.isEmpty()) MaterialTheme.colorScheme.error else Brand.Muted,
                    ) { nav.navigate(Routes.CAPTURE_APPS) }
                    Line()
                    NavRow(stringResource(R.string.to_review), value = pending.toString()) { nav.navigate(Routes.REVIEW) }
                }

                Header(stringResource(R.string.confirm_auto))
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
                    ExpandRow(stringResource(R.string.advanced), advanced) { advanced = !advanced }
                    if (advanced) {
                        Line()
                        NavRow(stringResource(R.string.merchants_title), stringResource(R.string.merchants_hint)) { nav.navigate(Routes.MERCHANT_RULES) }
                        Line()
                        NavRow(stringResource(R.string.check_title), stringResource(R.string.check_subtitle)) { nav.navigate(Routes.CAPTURE_CHECK) }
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

/** A card of tappable rows. */
@Composable
internal fun Group(content: @Composable ColumnScope.() -> Unit) {
    SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), content = content)
}

@Composable
internal fun Line() = HorizontalDivider(color = Brand.Border)

@Composable
internal fun NavRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = Brand.Muted,
    icon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Brand.Muted)
        }
        if (value != null) Text(value, fontSize = 14.sp, color = valueColor, modifier = Modifier.padding(start = 8.dp))
        Icon(icon, null, tint = Brand.Muted)
    }
}

/** A row that shows or hides what follows it. */
@Composable
internal fun ExpandRow(title: String, open: Boolean, value: String? = null, onToggle: () -> Unit) {
    NavRow(title, value = value, icon = if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, onClick = onToggle)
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

// ---------- Auto-capture setup (shown when the flag is turned on) ----------

@Composable
fun CaptureSetupScreen(nav: NavController) {
    val c = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(c.captureController.isAccessGranted()) }
    LifecycleResumeEffect(Unit) {
        granted = c.captureController.isAccessGranted()
        onPauseOrDispose { }
    }
    // Turning the feature on enables the listener: until then Android doesn't even list the app under notification access.
    val turnOnAndAsk: () -> Unit = {
        scope.launch {
            c.settings.setAutoCapture(true)
            c.captureController.applyFlag(true)
            context.startActivity(c.captureController.accessSettingsIntent())
        }
    }
    // Nothing is read until apps are picked, so finishing set-up leads there when none are.
    val finish: () -> Unit = {
        scope.launch {
            c.settings.setAutoCapture(true)
            c.captureController.applyFlag(true)
            if (c.settings.current().captureApps.isNullOrEmpty()) {
                nav.navigate(Routes.CAPTURE_APPS) { popUpTo(Routes.CAPTURE_SETUP) { inclusive = true } }
            } else {
                nav.popBackStack()
            }
        }
    }

    ScreenScaffold(title = "", onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Before/after illustration: a bank notification becomes a categorised transaction.
            Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(color = Brand.Surface, shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(stringResource(R.string.setup_sample_source), fontSize = 11.sp, color = Brand.Muted, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.setup_sample_text), fontSize = 13.sp)
                        }
                    }
                    Surface(color = Brand.Surface, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.setup_sample_result), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("−Rp 35.000", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.setup_body), color = MaterialTheme.colorScheme.onSurfaceVariant)

            Point(Icons.Default.Bolt, stringResource(R.string.setup_point1_title), stringResource(R.string.setup_point1_body))
            Point(Icons.Default.Lock, stringResource(R.string.setup_point2_title), stringResource(R.string.setup_point2_body))
            Point(Icons.Default.Check, stringResource(R.string.setup_point3_title), stringResource(R.string.setup_point3_body))

            if (granted) {
                Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setup_done), color = Brand.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                }
                Button(onClick = finish, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.done))
                }
            } else {
                Button(
                    onClick = turnOnAndAsk,
                    modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
                ) { Text(stringResource(R.string.allow_access)) }
                // Phones only let apps installed from a store read notifications straight away.
                Text(stringResource(R.string.setup_restricted_hint), fontSize = 13.sp, color = Brand.Muted)
                OutlinedButton(onClick = { nav.popBackStack() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.not_now)) }
            }
            Box(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Point(icon: ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = Brand.AccentSoft, modifier = Modifier.size(32.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = Brand.Accent, modifier = Modifier.size(16.dp)) }
        }
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(body, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
