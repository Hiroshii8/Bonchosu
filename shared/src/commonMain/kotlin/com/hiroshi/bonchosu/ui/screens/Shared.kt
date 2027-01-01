package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiroshi.bonchosu.AppContainer
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.ui.categoryLabel
import com.hiroshi.bonchosu.ui.components.appContainer

/** All categories (archived included, for names); filter `!archived` for pickers. */
@Composable
fun rememberCategories(c: AppContainer = appContainer()): State<List<CategoryEntity>> {
    val flow = remember(c) { c.categories.observeAll() }
    return flow.collectAsStateWithLifecycle(emptyList())
}

@Composable
fun rememberWallets(c: AppContainer = appContainer()): State<List<WalletEntity>> {
    val flow = remember(c) { c.wallets.observeActive() }
    return flow.collectAsStateWithLifecycle(emptyList())
}

/** Category name for an id; null id = budget/filter over all categories. */
@Composable
fun rememberCategoryName(c: AppContainer, categoryId: Long?): String {
    if (categoryId == null) return stringResource(Res.string.all_expenses)
    val categories by rememberCategories(c)
    val cat = categories.firstOrNull { it.id == categoryId }
    return if (cat == null) stringResource(Res.string.uncategorized) else categoryLabel(cat)
}
