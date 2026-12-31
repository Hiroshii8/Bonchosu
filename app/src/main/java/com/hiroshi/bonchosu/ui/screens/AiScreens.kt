package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.core.Currency
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.ui.platform.LocalContext
import com.hiroshi.bonchosu.ai.Insights
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.ai.AiEffort
import com.hiroshi.bonchosu.ai.AiLog
import com.hiroshi.bonchosu.data.settings.AiProvider
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.R
import com.hiroshi.bonchosu.ai.AiOutcome
import com.hiroshi.bonchosu.ai.AiReply
import com.hiroshi.bonchosu.ai.InsightCard
import com.hiroshi.bonchosu.ai.InsightFacts
import com.hiroshi.bonchosu.ai.SavedInsight
import com.hiroshi.bonchosu.core.Money
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.data.settings.AiModel
import com.hiroshi.bonchosu.data.settings.AppSettings
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.components.formatDate
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

/** The message to show for how an AI run ended. */
fun aiOutcomeText(o: AiOutcome): Int = when (o) {
    AiOutcome.DONE -> R.string.ai_outcome_done
    AiOutcome.NOTHING_TO_DO -> R.string.ai_outcome_nothing
    AiOutcome.OFF -> R.string.ai_outcome_off
    AiOutcome.NO_KEY -> R.string.ai_outcome_no_key
    AiOutcome.BAD_KEY -> R.string.ai_outcome_bad_key
    AiOutcome.NO_CREDIT -> R.string.ai_outcome_no_credit
    AiOutcome.NO_QUOTA -> R.string.ai_outcome_no_quota
    AiOutcome.TRY_LATER -> R.string.ai_outcome_busy
    AiOutcome.OFFLINE -> R.string.ai_outcome_offline
    AiOutcome.SECURE_CONNECTION -> R.string.ai_outcome_secure_connection
    AiOutcome.FAILED -> R.string.ai_outcome_failed
}

// ---------- Settings ----------

class AiSettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    /** Last 4 characters of each provider's saved key (null = none). */
    val keyTails = MutableStateFlow(AiProvider.entries.associateWith { c.aiKeys.get(it)?.takeLast(4) })
    val testing = MutableStateFlow(false)
    val message = MutableStateFlow<Int?>(null)

    fun setEnabled(on: Boolean) = viewModelScope.launch { c.settings.setAiEnabled(on) }
    fun setModel(m: AiModel) = viewModelScope.launch { c.settings.setAiModel(m); message.value = null }
    fun setProvider(p: AiProvider) { if (settings.value.aiModel.provider != p) setModel(AiModel.defaultFor(p)) }
    fun setSendText(on: Boolean) = viewModelScope.launch { c.settings.setAiSendText(on) }
    fun setReceipts(on: Boolean) = viewModelScope.launch { c.settings.setAiReceipts(on) }

    /** Tests the key with a tiny request; saves it unless it was rejected. */
    fun saveKey(raw: String) {
        val key = raw.trim()
        if (key.isEmpty()) return
        testing.value = true
        message.value = null
        viewModelScope.launch {
            val provider = settings.value.aiModel.provider
            val reply = c.ai.json(
                model = settings.value.aiModel,
                system = "This is a connection test. Answer with ok set to true.",
                user = "ping",
                schema = mapOf(
                    "type" to "object",
                    "properties" to mapOf("ok" to mapOf("type" to "boolean")),
                    "required" to listOf("ok"),
                    "additionalProperties" to false,
                ),
                effort = AiEffort.LOW,
                maxTokens = 1_000,
                apiKey = key,
            )
            message.value = when (reply) {
                AiReply.BadKey -> R.string.ai_key_bad
                AiReply.NoCredit -> R.string.ai_key_no_credit
                AiReply.NoQuota -> R.string.ai_key_no_quota
                is AiReply.Ok -> R.string.ai_key_ok
                else -> R.string.ai_key_saved_untested
            }
            if (reply != AiReply.BadKey) {
                c.aiKeys.set(provider, key)
                keyTails.value = keyTails.value + (provider to key.takeLast(4))
            }
            testing.value = false
        }
    }

    fun removeKey() {
        val provider = settings.value.aiModel.provider
        c.aiKeys.clear(provider)
        keyTails.value = keyTails.value + (provider to null)
        message.value = null
    }
}

@Composable
fun AiSettingsScreen(nav: NavController) {
    val c = appContainer()
    val vm: AiSettingsViewModel = viewModel { AiSettingsViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val tails by vm.keyTails.collectAsStateWithLifecycle()
    val provider = s.aiModel.provider
    val tail = tails[provider]
    val testing by vm.testing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var keyOpen by remember(provider) { mutableStateOf(false) }
    var sentOpen by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = stringResource(R.string.ai_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                SwitchRow(stringResource(R.string.ai_enable), stringResource(R.string.ai_enable_hint), s.aiEnabled) { vm.setEnabled(it) }
            }
            if (!s.aiEnabled) return@Column

            SectionCard {
                Text(stringResource(R.string.ai_provider), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = provider == AiProvider.CLAUDE, onClick = { vm.setProvider(AiProvider.CLAUDE) }, label = { Text(stringResource(R.string.ai_provider_claude)) })
                    FilterChip(selected = provider == AiProvider.GEMINI, onClick = { vm.setProvider(AiProvider.GEMINI) }, label = { Text(stringResource(R.string.ai_provider_gemini)) })
                }
                if (provider == AiProvider.GEMINI) {
                    Text(stringResource(R.string.ai_gemini_privacy), fontSize = 12.sp, color = Brand.AmberInk, fontWeight = FontWeight.SemiBold)
                }
            }

            Group {
                val saved = tail?.let { stringResource(R.string.ai_key_saved_short, it) } ?: stringResource(R.string.ai_key_add)
                // With no key yet, the field is what the user came for.
                val showKey = keyOpen || tail == null
                ExpandRow(stringResource(R.string.ai_key), showKey, saved) { keyOpen = !keyOpen }
                if (showKey) {
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it }, singleLine = true,
                        placeholder = { Text(if (provider == AiProvider.CLAUDE) "sk-ant-…" else "AIza…") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { vm.saveKey(draft); draft = "" }, enabled = !testing && draft.isNotBlank(), modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ai_key_save))
                        }
                        if (tail != null) TextButton(onClick = vm::removeKey, enabled = !testing) { Text(stringResource(R.string.ai_key_remove)) }
                    }
                    Text(stringResource(if (provider == AiProvider.CLAUDE) R.string.ai_key_hint else R.string.ai_key_hint_gemini), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (testing) CircularProgressIndicator(Modifier.padding(4.dp))
                message?.let {
                    Text(stringResource(it), fontSize = 13.sp, color = if (it == R.string.ai_key_bad) MaterialTheme.colorScheme.error else Brand.Accent)
                }
                Line()
                ExpandRow(stringResource(R.string.ai_what_is_sent_title), sentOpen) { sentOpen = !sentOpen }
                if (sentOpen) {
                    Text(stringResource(R.string.ai_what_is_sent), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Group {
                ExpandRow(stringResource(R.string.advanced), advanced) { advanced = !advanced }
                if (advanced) {
                    Text(stringResource(R.string.ai_model), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiModel.entries.filter { it.provider == provider }.forEach { m ->
                            FilterChip(selected = s.aiModel == m, onClick = { vm.setModel(m) }, label = { Text(stringResource(modelLabel(m))) })
                        }
                    }
                    Text(stringResource(if (provider == AiProvider.CLAUDE) R.string.ai_model_hint else R.string.ai_model_hint_gemini), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Line()
                    SwitchRow(stringResource(R.string.ai_send_text), stringResource(R.string.ai_send_text_hint), s.aiSendText) { vm.setSendText(it) }
                    SwitchRow(stringResource(R.string.ai_receipts), stringResource(R.string.ai_receipts_hint), s.aiReceipts) { vm.setReceipts(it) }
                    Box(Modifier.height(4.dp))
                }
            }
            Box(Modifier.height(20.dp))
        }
    }
}

// ---------- Insights ----------

class InsightsViewModel(private val c: AppContainer) : ViewModel() {
    val month = MutableStateFlow(YearMonth.now())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    @OptIn(ExperimentalCoroutinesApi::class)
    val saved = month.flatMapLatest { c.insights.observe(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val facts = MutableStateFlow<InsightFacts?>(null)
    val working = MutableStateFlow(false)
    val outcome = MutableStateFlow<AiOutcome?>(null)

    fun currentLanguage() = c.insights.language().name

    /** What goes to the Claude or Gemini app: a short message plus the brief and the numbers as files. */
    fun chatShare(): Insights.ChatShare? = facts.value?.takeIf { it.entries > 0 }?.let { Insights.chatShare(it, c.insights.language()) }

    fun load() = viewModelScope.launch { facts.value = c.insights.facts(month.value) }

    fun setMonth(m: YearMonth) {
        month.value = m
        outcome.value = null
        load()
    }

    fun generate() {
        working.value = true
        outcome.value = null
        viewModelScope.launch {
            val o = runCatching { c.insights.generate(month.value) }.getOrElse { AiLog.w("insights crashed", it); AiOutcome.FAILED }
            outcome.value = o.takeIf { it != AiOutcome.DONE }
            working.value = false
        }
    }
}

@Composable
fun InsightsScreen(nav: NavController) {
    val c = appContainer()
    val vm: InsightsViewModel = viewModel { InsightsViewModel(c) }
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val facts by vm.facts.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    val outcome by vm.outcome.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val thisMonth = YearMonth.now()
    val context = LocalContext.current

    ScreenScaffold(title = stringResource(R.string.insights_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = month == thisMonth, onClick = { vm.setMonth(thisMonth) }, label = { Text(stringResource(R.string.insights_this_month)) })
                FilterChip(selected = month == thisMonth.minusMonths(1), onClick = { vm.setMonth(thisMonth.minusMonths(1)) }, label = { Text(stringResource(R.string.insights_last_month)) })
            }

            facts?.let { Numbers(it, s.hideBalances) }
            if ((facts?.entries ?: 0) > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ChatApp.entries.forEach { app ->
                        OutlinedButton(onClick = { vm.chatShare()?.let { askInChatApp(context, app, it) } }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(app.label), maxLines = 1)
                        }
                    }
                }
                Text(stringResource(R.string.insights_ask_claude_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            when {
                !s.aiEnabled -> SectionCard {
                    Text(stringResource(R.string.insights_off_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.insights_off_body), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { nav.navigate(Routes.AI_SETTINGS) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.insights_open_settings)) }
                }
                facts?.entries == 0 && saved == null -> SectionCard {
                    Text(stringResource(R.string.insights_empty), fontSize = 14.sp)
                }
                else -> {
                    saved?.let { InsightBody(it, vm.currentLanguage()) }
                    if (working) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.height(24.dp))
                            Text(stringResource(R.string.ai_checking), fontSize = 14.sp)
                        }
                    }
                    if (saved == null) {
                        Button(
                            onClick = vm::generate, enabled = !working && facts != null,
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text(stringResource(R.string.insights_get)) }
                    } else {
                        OutlinedButton(onClick = vm::generate, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.insights_refresh))
                        }
                    }
                }
            }
            outcome?.let { Text(stringResource(aiOutcomeText(it)), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
            Text(stringResource(R.string.insights_disclaimer), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Numbers(f: InsightFacts, hide: Boolean) {
    fun money(v: Long) = if (hide) f.currency.prefix + "•••" else Money.format(v, f.currency)
    SectionCard {
        Row(Modifier.fillMaxWidth()) {
            // Short form ("Rp 8,7 jt"): a full "Rp 17.351.289" doesn't fit a third of the width and got cut to "Rp".
            Stat(stringResource(R.string.insights_income), short(f.income, hide, f.currency), Modifier.weight(1f))
            Stat(stringResource(R.string.insights_spent), short(f.spent, hide, f.currency), Modifier.weight(1f))
            Stat(stringResource(R.string.insights_savings_rate), f.savingsRate?.let { "${Math.round(it * 100)}%" } ?: "–", Modifier.weight(1f))
        }
        if (f.daysCounted in 1 until f.daysInMonth && f.spent > 0) {
            Text(stringResource(R.string.insights_pace, money(f.projectedSpent)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun short(v: Long, hide: Boolean, currency: Currency) = currency.prefix + if (hide) "•••" else Money.formatShort(v, currency)

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = Brand.Muted)
        // softWrap off: never break "Rp 8,7 jt" at a space and hide the number.
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun InsightBody(saved: SavedInsight, language: String) {
    val i = saved.insight
    Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (i.vibe.isNotEmpty()) Text(i.vibe.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Brand.OnAccentSoft, letterSpacing = 0.5.sp)
            Text(i.headline, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.OnAccentSoft, lineHeight = 26.sp)
        }
    }
    i.cards.forEach { card -> InsightCardView(card) }
    if (i.challengeTitle.isNotEmpty()) {
        SectionCard {
            Text(stringResource(R.string.insights_challenge).uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Accent, letterSpacing = 0.5.sp)
            Text("🎯 " + i.challengeTitle, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (i.challengeBody.isNotEmpty()) Text(i.challengeBody, fontSize = 14.sp)
        }
    }
    Text(
        stringResource(R.string.insights_generated, formatDate(Periods.toDate(saved.createdAt))) +
            if (saved.language != language) " · " + stringResource(R.string.insights_other_language) else "",
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun InsightCardView(card: InsightCard) {
    val (label, tint) = when (card.kind) {
        InsightCard.Kind.WIN -> R.string.insights_kind_win to Brand.Accent
        InsightCard.Kind.WATCH -> R.string.insights_kind_watch to Brand.AmberInk
        InsightCard.Kind.TIP -> R.string.insights_kind_tip to Brand.Muted
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.emoji.ifEmpty { "•" }, fontSize = 22.sp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(label).uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = tint, letterSpacing = 0.5.sp)
                Text(card.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        Text(card.body, fontSize = 14.sp)
    }
}

private fun modelLabel(m: AiModel) = when (m) {
    AiModel.OPUS -> R.string.ai_model_opus
    AiModel.HAIKU -> R.string.ai_model_haiku
    AiModel.GEMINI_PRO -> R.string.ai_model_gemini_pro
    AiModel.GEMINI_LITE -> R.string.ai_model_gemini_lite
}

/**
 * Chat apps the insights can be handed to, using your own plan there (no API key).
 * [fillsText]: whether the app puts a shared message in its chat box (Gemini takes the files but drops the text).
 */
enum class ChatApp(val packageName: String, val label: Int, val fillsText: Boolean) {
    CLAUDE("com.anthropic.claude", R.string.insights_ask_claude, fillsText = true),
    GEMINI("com.google.android.apps.bard", R.string.insights_ask_gemini, fillsText = false),
}

/**
 * Hands the month to a chat app with a normal Android share: a one-line message in the chat box plus two attached files
 * (the advisor brief and the numbers as CSV). Nothing is sent until you press send there. Falls back to the share sheet
 * when that app isn't installed.
 */
private fun askInChatApp(context: Context, app: ChatApp, share: Insights.ChatShare) {
    val dir = File(context.cacheDir, "ai-share").apply { deleteRecursively(); mkdirs() } // only the latest share is kept
    val uris = listOf(share.briefName to share.brief, share.csvName to share.csv).map { (name, text) ->
        val file = File(dir, name).apply { writeText(text) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "text/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        putExtra(Intent.EXTRA_TEXT, share.message)
        // Read access for the receiving app, for both files (ClipData carries the grant on multiple URIs).
        clipData = ClipData.newUri(context.contentResolver, share.briefName, uris[0]).apply { addItem(ClipData.Item(uris[1])) }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent(send).setPackage(app.packageName))
        if (!app.fillsText) {
            // Only the one-line message goes to the clipboard (the long brief stays in its file), ready to paste.
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("Bonchosu", share.message))
            Toast.makeText(context, R.string.insights_paste_message, Toast.LENGTH_LONG).show()
        }
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(send, context.getString(app.label)))
    }
}
