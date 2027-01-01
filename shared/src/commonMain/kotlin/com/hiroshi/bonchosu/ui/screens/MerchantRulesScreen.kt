package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.hiroshi.bonchosu.capture.MerchantKey
import com.hiroshi.bonchosu.data.db.MerchantRuleRow
import com.hiroshi.bonchosu.ui.categoryLabel
import com.hiroshi.bonchosu.ui.components.EmptyState
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MerchantRulesViewModel(private val c: AppContainer) : ViewModel() {
    val rules = c.transactions.observeMerchantRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun setAuto(key: String, on: Boolean) = viewModelScope.launch { c.transactions.setMerchantAutoConfirm(key, on) }
    fun forget(key: String) = viewModelScope.launch { c.transactions.forgetMerchant(key) }
}

/** Every merchant the app remembers, with its category and whether its payments skip review. */
@Composable
fun MerchantRulesScreen(nav: NavController) {
    val c = appContainer()
    val vm: MerchantRulesViewModel = viewModel { MerchantRulesViewModel(c) }
    val rules by vm.rules.collectAsStateWithLifecycle()

    ScreenScaffold(title = stringResource(Res.string.merchants_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(stringResource(Res.string.merchants_intro), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (rules.isEmpty()) item { EmptyState(stringResource(Res.string.merchants_empty)) }
            items(rules, key = { it.merchantKey }) { r -> RuleRow(r, { vm.setAuto(r.merchantKey, it) }, { vm.forget(r.merchantKey) }) }
        }
    }
}

@Composable
private fun RuleRow(r: MerchantRuleRow, onAuto: (Boolean) -> Unit, onForget: () -> Unit) {
    SectionCard(contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(MerchantKey.pretty(r.merchantKey.uppercase()), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    categoryLabel(r.categoryName, r.categoryKey) + " · " +
                        stringResource(if (r.autoConfirm) Res.string.merchants_auto else Res.string.merchants_ask),
                    fontSize = 12.sp, color = if (r.autoConfirm) Brand.Accent else Brand.Muted,
                )
            }
            Switch(checked = r.autoConfirm, onCheckedChange = onAuto)
            IconButton(onClick = onForget) { Icon(Icons.Outlined.Delete, stringResource(Res.string.merchants_forget), tint = Brand.Muted) }
        }
    }
}
