package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AndroidAppContainer
import com.hiroshi.bonchosu.capture.CaptureApp
import com.hiroshi.bonchosu.capture.CaptureEntry
import com.hiroshi.bonchosu.capture.CaptureOutcome
import com.hiroshi.bonchosu.capture.KeywordParser
import com.hiroshi.bonchosu.capture.ParsedCapture
import com.hiroshi.bonchosu.capture.ParserRegistry
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.db.WalletType
import com.hiroshi.bonchosu.data.settings.AppSettings
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.components.DropdownField
import com.hiroshi.bonchosu.ui.components.Overline
import com.hiroshi.bonchosu.ui.components.PrimaryButton
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.platform.androidContainer
import com.hiroshi.bonchosu.ui.components.signedAmount
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The result of the "test a notification" box. */
sealed interface TestResult {
    data class Found(val capture: ParsedCapture) : TestResult
    data object NotFound : TestResult
}

class CaptureCheckViewModel(private val c: AndroidAppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val log = c.captureLog.flow

    fun accessGranted() = c.captureController.isAccessGranted()

    fun turnOn() = viewModelScope.launch {
        c.settings.setAutoCapture(true)
        c.captureController.applyFlag(true)
    }

    /** Asks Android to connect the listener again (it re-binds when access is granted). */
    fun reconnect() = c.captureController.applyFlag(true)

    fun openAccessSettings(context: Context) = context.startActivity(c.captureController.accessSettingsIntent())

    fun addApp(packageName: String, label: String) = viewModelScope.launch {
        val apps = c.settings.current().captureApps.orEmpty()
        if (apps.none { it.packageName == packageName }) c.settings.setCaptureApps(apps + CaptureApp(packageName, label, null))
    }

    fun clearLog() = c.captureLog.clear()

    /** Runs the same rules a real notification from [app] would go through. Null app = the general bank rules. */
    fun test(app: CaptureApp?, title: String, text: String): TestResult {
        val parser = app?.let { ParserRegistry.resolve(it.packageName, listOf(it), null) }
            ?: KeywordParser("Test", WalletType.BANK)
        return parser.parse(title, text, System.currentTimeMillis())?.let { TestResult.Found(it) } ?: TestResult.NotFound
    }
}

@Composable
fun CaptureCheckScreen(nav: NavController) {
    val c = androidContainer()
    val context = LocalContext.current
    val vm: CaptureCheckViewModel = viewModel { CaptureCheckViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val log by vm.log.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(vm.accessGranted()) }
    LifecycleResumeEffect(Unit) {
        granted = vm.accessGranted() // re-check after returning from Android's settings
        onPauseOrDispose { }
    }
    val picked = s.captureApps.orEmpty()

    ScreenScaffold(title = stringResource(Res.string.check_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text(stringResource(Res.string.check_intro), color = Brand.Muted, fontSize = 14.sp) }

            // ---------- Status checklist ----------
            item {
                SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    StatusRow(
                        ok = s.autoCaptureEnabled,
                        title = stringResource(if (s.autoCaptureEnabled) Res.string.check_on else Res.string.check_off),
                        detail = null,
                        action = if (s.autoCaptureEnabled) null else stringResource(Res.string.check_turn_on) to { vm.turnOn() },
                    )
                    HorizontalDivider(color = Brand.Border)
                    StatusRow(
                        ok = granted,
                        title = stringResource(if (granted) Res.string.check_access_ok else Res.string.check_access_missing),
                        detail = if (granted) null else stringResource(Res.string.setup_restricted_hint),
                        action = if (granted) null else stringResource(Res.string.grant) to {
                            if (!s.autoCaptureEnabled) vm.turnOn()
                            vm.openAccessSettings(context)
                        },
                    )
                    HorizontalDivider(color = Brand.Border)
                    val connectedAt = log.connectedAt
                    StatusRow(
                        ok = connectedAt != null,
                        title = stringResource(if (connectedAt != null) Res.string.check_listening else Res.string.check_not_listening),
                        detail = connectedAt?.let { stringResource(Res.string.check_listening_since, whenLabel(it)) }
                            ?: stringResource(Res.string.check_not_listening_hint),
                        action = if (granted) stringResource(Res.string.check_reconnect) to { vm.reconnect() } else null,
                    )
                    HorizontalDivider(color = Brand.Border)
                    StatusRow(
                        ok = picked.isNotEmpty(),
                        title = if (picked.isEmpty()) stringResource(Res.string.check_no_apps)
                        else stringResource(Res.string.capture_apps_n, picked.size),
                        detail = picked.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.label },
                        action = stringResource(Res.string.capture_apps_choose) to { nav.navigate(Routes.CAPTURE_APPS) },
                    )
                }
            }

            // ---------- What came in ----------
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Overline(stringResource(Res.string.check_recent), Modifier.weight(1f))
                    if (log.entries.isNotEmpty()) TextButton(onClick = vm::clearLog) { Text(stringResource(Res.string.check_clear)) }
                }
            }
            if (log.entries.isEmpty()) {
                item { SectionCard { Text(stringResource(Res.string.check_recent_empty), color = Brand.Muted, fontSize = 14.sp) } }
            } else {
                item {
                    SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        log.entries.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(color = Brand.Border)
                            EntryRow(e, picked.firstOrNull { it.packageName == e.packageName }?.label ?: appLabel(context, e.packageName))
                        }
                    }
                }
            }

            // ---------- Other apps (to spot a bank app that isn't picked) ----------
            val others = log.otherApps.filter { pkg -> picked.none { it.packageName == pkg } }
            if (others.isNotEmpty()) {
                item { Overline(stringResource(Res.string.check_others), Modifier.padding(top = 8.dp)) }
                item { Text(stringResource(Res.string.check_others_hint), color = Brand.Muted, fontSize = 13.sp) }
                item {
                    SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                        others.forEachIndexed { i, pkg ->
                            if (i > 0) HorizontalDivider(color = Brand.Border)
                            val label = appLabel(context, pkg)
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    Text(pkg, color = Brand.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = { vm.addApp(pkg, label) }) { Text(stringResource(Res.string.check_add)) }
                            }
                        }
                    }
                }
            }

            // ---------- Try a message ----------
            item { Overline(stringResource(Res.string.check_test), Modifier.padding(top = 8.dp)) }
            item { TestBox(picked, vm) }
        }
    }
}

@Composable
private fun StatusRow(ok: Boolean, title: String, detail: String?, action: Pair<String, () -> Unit>?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline, null,
            tint = if (ok) Brand.Accent else Brand.Expense, modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (detail != null) Text(detail, color = Brand.Muted, fontSize = 13.sp)
        }
        if (action != null) TextButton(onClick = action.second) { Text(action.first) }
    }
}

@Composable
private fun EntryRow(e: CaptureEntry, appName: String) {
    val (label, good) = when (e.outcome) {
        CaptureOutcome.REVIEW -> stringResource(Res.string.outcome_review) to true
        CaptureOutcome.SAVED -> stringResource(Res.string.outcome_saved) to true
        CaptureOutcome.DUPLICATE -> stringResource(Res.string.outcome_duplicate) to true
        CaptureOutcome.NOT_A_PAYMENT -> stringResource(Res.string.outcome_not_payment) to false
        CaptureOutcome.OFF -> stringResource(Res.string.outcome_off) to false
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(appName, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text(whenLabel(e.at), color = Brand.Muted, fontSize = 12.sp)
        }
        OutcomeChip(label, good)
        Text(
            listOf(e.title, e.text).filter { it.isNotBlank() }.joinToString(" · "),
            color = Brand.Muted, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OutcomeChip(label: String, good: Boolean) {
    Surface(shape = RoundedCornerShape(8.dp), color = if (good) Brand.AccentSoft else Brand.AmberSoft) {
        Text(
            label, color = if (good) Brand.OnAccentSoft else Brand.AmberInk, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun TestBox(picked: List<CaptureApp>, vm: CaptureCheckViewModel) {
    var app by remember { mutableStateOf(picked.firstOrNull()) }
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<TestResult?>(null) }
    val anyBank = stringResource(Res.string.check_test_any)

    SectionCard {
        Text(stringResource(Res.string.check_test_hint), color = Brand.Muted, fontSize = 13.sp)
        DropdownField<CaptureApp?>(
            label = stringResource(Res.string.check_test_app),
            options = listOf(null) + picked,
            selected = app,
            optionLabel = { it?.label ?: anyBank },
            onSelect = { app = it; result = null },
            placeholder = anyBank,
        )
        OutlinedTextField(
            value = title, onValueChange = { title = it; result = null }, singleLine = true,
            label = { Text(stringResource(Res.string.check_test_title)) }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = text, onValueChange = { text = it; result = null }, minLines = 2,
            label = { Text(stringResource(Res.string.check_test_text)) }, modifier = Modifier.fillMaxWidth(),
        )
        PrimaryButton(stringResource(Res.string.check_test_run), onClick = { result = vm.test(app, title, text) }, enabled = (title + text).isNotBlank())
        when (val r = result) {
            is TestResult.Found -> {
                val p = r.capture
                Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(Res.string.check_test_found), color = Brand.OnAccentSoft, fontWeight = FontWeight.Bold)
                        Text(
                            signedAmount(p.type, p.amount) + " · " +
                                stringResource(if (p.type == TxType.INCOME) Res.string.type_income else Res.string.type_expense) +
                                (p.merchant?.let { " · $it" } ?: ""),
                            color = Brand.OnAccentSoft,
                        )
                    }
                }
            }
            TestResult.NotFound -> Surface(color = Brand.AmberSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.check_test_not_found), color = Brand.AmberInk, modifier = Modifier.padding(14.dp))
            }
            null -> Unit
        }
    }
}

private fun appLabel(context: Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
}.getOrDefault(packageName)

