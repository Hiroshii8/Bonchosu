package com.hiroshi.bonchosu.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.BonchosuApplication
import com.hiroshi.bonchosu.R
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.CategoryType
import com.hiroshi.bonchosu.data.db.TransactionRow
import com.hiroshi.bonchosu.data.db.TxStatus
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.categoryLabel
import com.hiroshi.bonchosu.ui.components.EmptyState
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.amountColor
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.components.formatDate
import com.hiroshi.bonchosu.ui.components.signedAmount
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.ai.AiOutcome
import com.hiroshi.bonchosu.ai.Confidence
import com.hiroshi.bonchosu.data.db.AiNoteRow
import com.hiroshi.bonchosu.ui.theme.Brand
import androidx.compose.material3.Checkbox
import com.hiroshi.bonchosu.capture.MerchantKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ReviewViewModel(private val c: AppContainer, private val appScope: CoroutineScope) : ViewModel() {
    /** Ignored items: hidden at once, deleted only when the undo offer ends. */
    private val hidden = MutableStateFlow<Set<Long>>(emptySet())

    /** The ignored item that can still be undone. */
    val undoable = MutableStateFlow<Long?>(null)

    val pending = combine(c.transactions.observePending(), hidden) { rows, gone -> rows.filter { it.id !in gone } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** What the AI check said, by transaction id. */
    val aiNotes = c.db.aiDao().observeNotes().map { notes -> notes.associateBy { it.txId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val unchecked = c.db.aiDao().observeUncheckedCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val aiEnabled = c.settings.settings.map { it.aiEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val checking = MutableStateFlow(false)
    val checkOutcome = MutableStateFlow<AiOutcome?>(null)

    fun checkNow() {
        checking.value = true
        checkOutcome.value = null
        viewModelScope.launch {
            checkOutcome.value = runCatching { c.aiCheck.run() }.getOrElse { com.hiroshi.bonchosu.ai.AiLog.w("check crashed", it); AiOutcome.FAILED }
            checking.value = false
        }
    }

    fun setCategory(txId: Long, categoryId: Long) = viewModelScope.launch {
        c.transactions.get(txId)?.let { c.transactions.save(it.copy(categoryId = categoryId)) }
    }

    /** Merchant keys already set to auto-confirm, and whether "auto-confirm repeat merchants" is on at all. */
    val autoMerchants = c.transactions.observeAutoMerchants().map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val autoKnownOn = c.settings.settings.map { it.autoConfirmKnownMerchants }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** Your "auto-confirm this merchant next time" ticks, by transaction id, until you confirm. */
    val autoTicks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    fun setAutoTick(txId: Long, on: Boolean) = autoTicks.update { it + (txId to on) }

    fun confirm(txId: Long) = viewModelScope.launch {
        c.transactions.get(txId)?.let { c.transactions.confirm(it, autoTicks.value[txId]) }
    }

    fun ignore(txId: Long) {
        // Only the latest can be undone, so the one before is final now.
        undoable.value?.let(::commitIgnore)
        hidden.update { it + txId }
        undoable.value = txId
    }

    fun undoIgnore(txId: Long) {
        if (undoable.compareAndSet(txId, null)) hidden.update { it - txId }
    }

    /** Deletes an ignored item for good. Runs in [appScope] so leaving the screen doesn't cancel it. */
    fun commitIgnore(txId: Long) {
        undoable.compareAndSet(txId, null)
        appScope.launch {
            // It may have been confirmed meanwhile (by the AI check, say): then it stays.
            if (c.transactions.get(txId)?.status == TxStatus.PENDING_REVIEW) c.transactions.delete(txId)
        }
    }

    override fun onCleared() {
        undoable.value?.let(::commitIgnore)
    }

    /** Confirms every capture that already has a category. */
    fun confirmReady() = viewModelScope.launch {
        pending.value.filter { it.categoryId != null && it.type != TxType.TRANSFER }.forEach { row ->
            c.transactions.get(row.id)?.let { c.transactions.confirm(it, autoTicks.value[row.id]) }
        }
    }
}

@Composable
fun ReviewScreen(nav: NavController) {
    val c = appContainer()
    val appScope = (LocalContext.current.applicationContext as BonchosuApplication).appScope
    val vm: ReviewViewModel = viewModel { ReviewViewModel(c, appScope) }
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val ignoredText = stringResource(R.string.review_ignored)
    val undoText = stringResource(R.string.undo)
    LaunchedEffect(undoable) {
        val id = undoable ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(ignoredText, actionLabel = undoText, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) vm.undoIgnore(id) else vm.commitIgnore(id)
    }
    val rows by vm.pending.collectAsStateWithLifecycle()
    val categories by rememberCategories(c)
    val ready = rows.count { it.categoryId != null && it.type != TxType.TRANSFER }
    val notes by vm.aiNotes.collectAsStateWithLifecycle()
    val unchecked by vm.unchecked.collectAsStateWithLifecycle()
    val aiOn by vm.aiEnabled.collectAsStateWithLifecycle()
    val checking by vm.checking.collectAsStateWithLifecycle()
    val outcome by vm.checkOutcome.collectAsStateWithLifecycle()
    val autoMerchants by vm.autoMerchants.collectAsStateWithLifecycle()
    val autoKnownOn by vm.autoKnownOn.collectAsStateWithLifecycle()
    val ticks by vm.autoTicks.collectAsStateWithLifecycle()

    ScreenScaffold(title = stringResource(R.string.review_title), onBack = { nav.popBackStack() }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(stringResource(R.string.review_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                if (aiOn && (unchecked > 0 || checking || outcome != null)) item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (unchecked > 0 || checking) {
                            OutlinedButton(onClick = vm::checkNow, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                                Text(if (checking) stringResource(R.string.ai_checking) else pluralStringResource(R.plurals.ai_check_now, unchecked, unchecked))
                            }
                        }
                        outcome?.let { Text(stringResource(aiOutcomeText(it)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (rows.isEmpty()) item { EmptyState(stringResource(R.string.all_caught_up)) }
                items(rows, key = { it.id }) { row ->
                    ReviewCard(
                        row = row,
                        note = notes[row.id],
                        // Offered only for a named merchant with a category that isn't auto-confirmed yet.
                        autoTick = if (autoKnownOn && row.type != TxType.TRANSFER && row.categoryId != null &&
                            row.merchant != null && MerchantKey.of(row.merchant) !in autoMerchants
                        ) ticks[row.id] ?: false else null,
                        onAutoTick = { vm.setAutoTick(row.id, it) },
                        categories = categories.filter {
                            !it.archived && it.type == (if (row.type == TxType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE)
                        },
                        onCategory = { vm.setCategory(row.id, it.id) },
                        onConfirm = { vm.confirm(row.id) },
                        onIgnore = { vm.ignore(row.id) },
                        onEdit = { nav.navigate(Routes.tx(row.id)) },
                    )
                }
            }
            SnackbarHost(snackbar) { Snackbar(it, containerColor = Brand.Surface2, contentColor = Brand.Text, actionColor = Brand.Accent) }
            if (ready > 0) {
                Button(
                    onClick = { vm.confirmReady() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                ) { Text(pluralStringResource(R.plurals.confirm_ready, ready, ready)) }
            }
        }
    }
}

@Composable
private fun ReviewCard(
    row: TransactionRow,
    note: AiNoteRow?,
    /** Null = don't offer the "auto-confirm next time" tick. */
    autoTick: Boolean?,
    onAutoTick: (Boolean) -> Unit,
    categories: List<CategoryEntity>,
    onCategory: (CategoryEntity) -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
    onEdit: () -> Unit,
) {
    SectionCard(modifier = Modifier.clickable(onClick = onEdit)) {
        Row {
            Text(row.walletName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(formatDate(Periods.toDate(row.occurredAt)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.merchant ?: stringResource(R.string.unknown_merchant),
                fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f),
            )
            Text(signedAmount(row.type, row.amount, Currency.fromCode(row.currency)), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = amountColor(row.type))
        }
        if (note != null) AiNote(note)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryPicker(row, categories, onCategory, Modifier.weight(1f))
            OutlinedIconButton(onClick = onIgnore) { Icon(Icons.Default.Close, stringResource(R.string.ignore)) }
        }
        if (autoTick != null) {
            Row(
                Modifier.fillMaxWidth().clickable { onAutoTick(!autoTick) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = autoTick, onCheckedChange = onAutoTick)
                Text(
                    stringResource(R.string.auto_tick, row.merchant.orEmpty(), categoryLabel(row.categoryName, row.categoryKey)),
                    fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.edit_or_transfer)) }
            Button(onClick = onConfirm, enabled = row.categoryId != null, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.confirm))
            }
        }
    }
}

/** "✨ AI: Food & Drink · sure — Coffee shop chain". */
@Composable
private fun AiNote(note: AiNoteRow) {
    val confidence = stringResource(
        when (note.confidence) {
            Confidence.HIGH.name -> R.string.ai_conf_high
            Confidence.MEDIUM.name -> R.string.ai_conf_medium
            else -> R.string.ai_conf_low
        }
    )
    val head = if (note.categoryId == null) stringResource(R.string.ai_note_none, confidence)
    else stringResource(R.string.ai_note, categoryLabel(note.categoryName, note.categoryKey), confidence)
    Text(
        "✨ " + head + if (note.reason.isNotEmpty()) " — " + note.reason else "",
        fontSize = 12.sp, color = Brand.Accent, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun CategoryPicker(row: TransactionRow, categories: List<CategoryEntity>, onPick: (CategoryEntity) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        AssistChip(
            onClick = { open = true },
            label = {
                Text(
                    if (row.categoryId == null) stringResource(R.string.pick_category)
                    else categoryLabel(row.categoryName, row.categoryKey),
                )
            },
            trailingIcon = { Icon(Icons.Default.ExpandMore, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            categories.forEach { cat ->
                DropdownMenuItem(text = { Text(categoryLabel(cat)) }, onClick = { onPick(cat); open = false })
            }
        }
    }
}
