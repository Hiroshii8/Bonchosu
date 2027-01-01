@file:OptIn(ExperimentalLayoutApi::class)

package com.hiroshi.bonchosu.ui.screens

import org.jetbrains.compose.resources.StringResource
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import com.hiroshi.bonchosu.data.money
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import com.hiroshi.bonchosu.core.BudgetAlerts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.core.BudgetProgress
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.core.Money
import com.hiroshi.bonchosu.data.db.BudgetEntity
import com.hiroshi.bonchosu.data.db.BudgetPeriod
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.CategoryType
import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.db.WalletType
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.budgetPeriodLabel
import com.hiroshi.bonchosu.ui.categoryLabel
import com.hiroshi.bonchosu.ui.components.AmountField
import com.hiroshi.bonchosu.ui.components.BudgetBar
import com.hiroshi.bonchosu.ui.components.CategoryBadge
import com.hiroshi.bonchosu.ui.components.ConfirmDialog
import com.hiroshi.bonchosu.ui.components.DropdownField
import com.hiroshi.bonchosu.ui.components.EmptyState
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.SegmentedChoice
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------- List ----------

class BudgetsViewModel(c: AppContainer) : ViewModel() {
    val items = c.budgets.observeProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun BudgetsScreen(nav: NavController) {
    val c = appContainer()
    val vm: BudgetsViewModel = viewModel { BudgetsViewModel(c) }
    val items by vm.items.collectAsStateWithLifecycle()
    val categories by rememberCategories(c)
    val wallets by rememberWallets(c)

    ScreenScaffold(
        title = stringResource(Res.string.budgets),
        onBack = { nav.popBackStack() },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.budget()) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(Res.string.new_budget)) },
                containerColor = Brand.Hero,
                contentColor = Brand.OnHero,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (items.isEmpty()) item { EmptyState(stringResource(Res.string.no_budgets_hint)) }
            items(items, key = { it.first.id }) { (budget, progress) ->
                val cat = categories.firstOrNull { it.id == budget.categoryId }
                val wallet = wallets.firstOrNull { it.id == budget.walletId }
                BudgetCard(budget, progress, cat, wallet, Currency.fromCode(budget.currency)) { nav.navigate(Routes.budget(budget.id)) }
            }
        }
    }
}

@Composable
private fun BudgetCard(b: BudgetEntity, p: BudgetProgress, cat: CategoryEntity?, wallet: WalletEntity?, currency: Currency, onClick: () -> Unit) {
    val name = if (b.categoryId == null) stringResource(Res.string.all_expenses) else cat?.let { categoryLabel(it) } ?: stringResource(Res.string.uncategorized)
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryBadge(name, cat?.colorIndex ?: 1, size = 38.dp)
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    budgetPeriodLabel(b.period) + " · " + (wallet?.name ?: stringResource(Res.string.all_wallets)),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(Money.format(p.limit, currency), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BudgetBar(p.fraction, p.nearLimit, p.overBudget)
        Row {
            Text(stringResource(Res.string.spent_amount, Money.format(p.spent, currency)), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            val (text, color) = when {
                p.overBudget -> stringResource(Res.string.over_by, Money.format(-p.remaining, currency)) to MaterialTheme.colorScheme.error
                p.nearLimit -> stringResource(Res.string.only_left, Money.format(p.remaining, currency)) to Brand.Amber
                else -> stringResource(Res.string.left_amount, Money.format(p.remaining, currency)) to Brand.Text
            }
            Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        }
        if (!p.overBudget) {
            Text(stringResource(Res.string.per_day_left, Money.format(p.perDayLeft, currency)), fontSize = 12.sp, color = Brand.Accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------- Edit ----------

data class BudgetForm(
    val loaded: Boolean = false,
    val id: Long = 0,
    val categoryId: Long? = null,
    val walletId: Long? = null,
    val digits: String = "",
    /** Currency of the limit; only expenses in it count. */
    val currency: Currency = Currency.DEFAULT,
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val alertLevels: List<Int> = BudgetAlerts.DEFAULT_LEVELS,
    val error: StringResource? = null,
)

class BudgetEditViewModel(private val c: AppContainer) : ViewModel() {
    private val _form = MutableStateFlow(BudgetForm())
    val form = _form.asStateFlow()

    fun load(id: Long) {
        if (_form.value.loaded) return
        viewModelScope.launch {
            val b = if (id > 0) c.budgets.get(id) else null
            _form.value = if (b == null) BudgetForm(loaded = true, currency = c.settings.current().baseCurrency)
            else BudgetForm(true, b.id, b.categoryId, b.walletId, b.amount.toString(), Currency.fromCode(b.currency), b.period, BudgetAlerts.parseLevels(b.alertLevels))
        }
    }

    fun edit(change: (BudgetForm) -> BudgetForm) = _form.update { change(it).copy(error = null) }

    fun save(onDone: () -> Unit) {
        val f = _form.value
        val amount = f.digits.toLongOrNull() ?: 0
        if (amount <= 0) { _form.update { it.copy(error = Res.string.error_amount) }; return }
        viewModelScope.launch {
            c.budgets.save(
                BudgetEntity(
                    id = f.id, categoryId = f.categoryId, walletId = f.walletId, amount = amount, period = f.period,
                    alertLevels = BudgetAlerts.formatLevels(f.alertLevels), currency = f.currency.code,
                )
            )
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        if (_form.value.id > 0) c.budgets.delete(_form.value.id)
        onDone()
    }
}

@Composable
fun BudgetEditScreen(nav: NavController, id: Long) {
    val c = appContainer()
    val vm: BudgetEditViewModel = viewModel { BudgetEditViewModel(c) }
    LaunchedEffect(id) { vm.load(id) }
    val f by vm.form.collectAsStateWithLifecycle()
    val categories by rememberCategories(c)
    val wallets by rememberWallets(c)
    var confirmDelete by remember { mutableStateOf(false) }
    val settingsFlow = remember(c) { c.settings.settings }
    val alertsOn = settingsFlow.collectAsStateWithLifecycle(null).value?.budgetAlerts == true
    // Picking a wallet sets the budget's currency, so once a limit is entered only wallets in that currency fit.
    val fitting = if (f.digits.isEmpty()) wallets else wallets.filter { it.money == f.currency }

    // Sentinel entries meaning "all".
    val allCats = CategoryEntity(id = -1, name = stringResource(Res.string.all_expenses), type = CategoryType.EXPENSE, colorIndex = 1)
    val allWallets = WalletEntity(id = -1, name = stringResource(Res.string.all_wallets), type = WalletType.OTHER)

    ScreenScaffold(
        title = stringResource(if (id > 0) Res.string.edit_budget else Res.string.new_budget),
        onBack = { nav.popBackStack() },
        actions = { if (id > 0) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(Res.string.delete)) } },
    ) { padding ->
        if (!f.loaded) return@ScreenScaffold
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DropdownField(
                label = stringResource(Res.string.category),
                options = listOf(allCats) + categories.filter { it.type == CategoryType.EXPENSE && !it.archived },
                selected = categories.firstOrNull { it.id == f.categoryId } ?: allCats,
                optionLabel = { if (it.id == -1L) it.name else categoryLabel(it) },
                onSelect = { cat -> vm.edit { it.copy(categoryId = cat.id.takeIf { id -> id > 0 }) } },
            )
            AmountField(f.digits, { d -> vm.edit { it.copy(digits = d) } }, label = stringResource(Res.string.budget_limit), currency = f.currency)
            SegmentedChoice(BudgetPeriod.entries.reversed(), f.period, { budgetPeriodLabel(it) }, { p -> vm.edit { it.copy(period = p) } })
            DropdownField(
                label = stringResource(Res.string.wallet),
                options = listOf(allWallets) + fitting,
                selected = wallets.firstOrNull { it.id == f.walletId } ?: allWallets,
                optionLabel = { it.name },
                onSelect = { w -> vm.edit { if (w.id > 0) it.copy(walletId = w.id, currency = w.money) else it.copy(walletId = null) } },
            )
            if (fitting.size < wallets.size) {
                Text(stringResource(Res.string.wallets_hidden_currency), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(Res.string.budget_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text(stringResource(Res.string.budget_alerts), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BudgetAlerts.LEVEL_CHOICES.forEach { level ->
                    FilterChip(
                        selected = level in f.alertLevels,
                        onClick = { vm.edit { it.copy(alertLevels = if (level in it.alertLevels) it.alertLevels - level else it.alertLevels + level) } },
                        label = { Text("$level%") },
                    )
                }
            }
            Text(
                stringResource(if (alertsOn) Res.string.budget_alerts_hint else Res.string.budget_alerts_off_hint),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            f.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            Button(
                onClick = { vm.save { nav.popBackStack() } },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text(stringResource(Res.string.save)) }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(Res.string.delete_budget_q),
            text = stringResource(Res.string.delete_budget_body),
            confirmLabel = stringResource(Res.string.delete),
            onConfirm = { vm.delete { nav.popBackStack() } },
            onDismiss = { confirmDelete = false },
        )
    }
}
