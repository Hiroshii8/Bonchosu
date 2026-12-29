package com.hiroshi.bonchosu.ui.screens

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.hiroshi.bonchosu.R
import com.hiroshi.bonchosu.core.DateRange
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.excel.ImportPreview
import com.hiroshi.bonchosu.excel.NoTransactionsSheetException
import com.hiroshi.bonchosu.excel.RowProblem
import com.hiroshi.bonchosu.excel.XlsxFormatException
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.ui.components.appContainer
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

enum class ExportRange { THIS_MONTH, LAST_MONTH, THIS_YEAR, ALL }

/** What the screen shows after an action: a count with a message, or an error. */
sealed interface ExcelDone {
    data class Imported(val n: Int) : ExcelDone
    data class Exported(val n: Int) : ExcelDone
    data object TemplateSaved : ExcelDone
    data class Failed(val message: Int) : ExcelDone
}

data class ExcelUi(
    val working: Boolean = false,
    val preview: ImportPreview? = null,
    val createCategories: Boolean = true,
    val range: ExportRange = ExportRange.THIS_MONTH,
    val done: ExcelDone? = null,
)

class ExcelViewModel(private val c: AppContainer) : ViewModel() {
    val ui = MutableStateFlow(ExcelUi())

    fun saveTemplate(target: Uri) = run { c.excel.writeTemplate(target); ui.update { it.copy(done = ExcelDone.TemplateSaved) } }

    fun pick(source: Uri) = run { val p = c.excel.preview(source); ui.update { it.copy(preview = p) } }

    fun setCreateCategories(on: Boolean) = ui.update { it.copy(createCategories = on) }
    fun setRange(r: ExportRange) = ui.update { it.copy(range = r) }
    fun cancelImport() = ui.update { it.copy(preview = null) }

    fun confirmImport() {
        val p = ui.value.preview ?: return
        val create = ui.value.createCategories
        run {
            val n = c.excel.import(p, create)
            ui.update { it.copy(preview = null, done = ExcelDone.Imported(n)) }
        }
    }

    fun export(target: Uri) = run {
        val n = c.excel.export(target, rangeOf(ui.value.range))
        ui.update { it.copy(done = ExcelDone.Exported(n)) }
    }

    fun fileName(today: LocalDate = LocalDate.now()): String = when (ui.value.range) {
        ExportRange.THIS_MONTH -> "Bonchosu-${YearMonth.from(today)}.xlsx"
        ExportRange.LAST_MONTH -> "Bonchosu-${YearMonth.from(today).minusMonths(1)}.xlsx"
        ExportRange.THIS_YEAR -> "Bonchosu-${today.year}.xlsx"
        ExportRange.ALL -> "Bonchosu-all-$today.xlsx"
    }

    private fun rangeOf(r: ExportRange, today: LocalDate = LocalDate.now()): DateRange = when (r) {
        ExportRange.THIS_MONTH -> Periods.month(YearMonth.from(today))
        ExportRange.LAST_MONTH -> Periods.month(YearMonth.from(today).minusMonths(1))
        ExportRange.THIS_YEAR -> Periods.year(today.year)
        ExportRange.ALL -> DateRange(0, Periods.endOfDay(today.plusYears(50)))
    }

    private fun run(block: suspend () -> Unit) {
        ui.update { it.copy(working = true, done = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: XlsxFormatException) {
                Log.w(TAG, "unreadable file", e)
                ui.update { it.copy(done = ExcelDone.Failed(R.string.xl_error_file)) }
            } catch (_: NoTransactionsSheetException) {
                ui.update { it.copy(done = ExcelDone.Failed(R.string.xl_error_no_sheet)) }
            } catch (e: Exception) {
                Log.w(TAG, "excel failed", e)
                ui.update { it.copy(done = ExcelDone.Failed(R.string.xl_error_generic)) }
            } finally {
                ui.update { it.copy(working = false) }
            }
        }
    }
}

private const val TAG = "Excel"
private const val XLSX ="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

@Composable
fun ExcelScreen(nav: NavController) {
    val c = appContainer()
    val vm: ExcelViewModel = viewModel { ExcelViewModel(c) }
    val s by vm.ui.collectAsStateWithLifecycle()
    val saveTemplate = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri -> uri?.let(vm::saveTemplate) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::pick) }
    val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri -> uri?.let(vm::export) }

    ScreenScaffold(title = stringResource(R.string.xl_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.xl_intro), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionCard {
                Text(stringResource(R.string.xl_template_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.xl_template_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { saveTemplate.launch("Bonchosu-template.xlsx") }, enabled = !s.working, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.xl_template_button))
                }
            }

            SectionCard {
                Text(stringResource(R.string.xl_import_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.xl_import_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val p = s.preview
                if (p == null) {
                    OutlinedButton(
                        onClick = { open.launch(arrayOf(XLSX, "application/octet-stream", "application/zip")) },
                        enabled = !s.working, modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.xl_import_button)) }
                } else {
                    Preview(p, s.createCategories, s.working, vm::setCreateCategories, vm::confirmImport, vm::cancelImport)
                }
            }

            SectionCard {
                Text(stringResource(R.string.xl_export_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.xl_export_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportRange.entries.forEach { r ->
                        FilterChip(selected = s.range == r, onClick = { vm.setRange(r) }, label = { Text(stringResource(rangeLabel(r))) })
                    }
                }
                Button(
                    onClick = { saveExport.launch(vm.fileName()) }, enabled = !s.working,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(stringResource(R.string.xl_export_button)) }
            }

            if (s.working) CircularProgressIndicator()
            when (val d = s.done) {
                is ExcelDone.Imported -> Notice(pluralStringResource(R.plurals.xl_import_done, d.n, d.n), Brand.AccentSoft, Brand.Accent)
                is ExcelDone.Exported -> Notice(pluralStringResource(R.plurals.xl_export_done, d.n, d.n), Brand.AccentSoft, Brand.Accent)
                ExcelDone.TemplateSaved -> Notice(stringResource(R.string.xl_template_saved), Brand.AccentSoft, Brand.Accent)
                is ExcelDone.Failed -> Notice(stringResource(d.message), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                null -> Unit
            }
        }
    }
}

@Composable
private fun Preview(
    p: ImportPreview,
    createCategories: Boolean,
    working: Boolean,
    onCreateCategories: (Boolean) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
) {
    val ready = p.ready.size
    if (ready == 0 && p.problems.isEmpty()) {
        Text(stringResource(R.string.xl_nothing_to_import), fontWeight = FontWeight.SemiBold)
    } else {
        Text(pluralStringResource(R.plurals.xl_preview_ready, ready, ready), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
    if (p.duplicates.isNotEmpty()) {
        Text(pluralStringResource(R.plurals.xl_preview_dupes, p.duplicates.size, p.duplicates.size), fontSize = 13.sp, color = Brand.Muted)
    }
    if (p.problems.isNotEmpty()) {
        Text(
            pluralStringResource(R.plurals.xl_preview_problems, p.problems.size, p.problems.size),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
        )
        p.problems.take(MAX_SHOWN).forEach { row ->
            val reasons = row.problems.map { stringResource(problemLabel(it)) }.joinToString("; ")
            Text(stringResource(R.string.xl_problem_line, row.line, reasons), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        }
        if (p.problems.size > MAX_SHOWN) {
            Text(stringResource(R.string.xl_more_problems, p.problems.size - MAX_SHOWN), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        }
    }
    val newCats = p.newCategories
    if (newCats.isNotEmpty()) {
        SwitchRow(
            stringResource(R.string.xl_new_categories),
            stringResource(R.string.xl_new_categories_hint, newCats.joinToString(", ") { it.first }),
            createCategories,
        ) { onCreateCategories(it) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onCancel, enabled = !working) { Text(stringResource(R.string.cancel)) }
        Button(onClick = onImport, enabled = !working && ready > 0, modifier = Modifier.weight(1f)) {
            Text(pluralStringResource(R.plurals.xl_import_confirm, ready, ready))
        }
    }
}

private const val MAX_SHOWN = 8

private fun problemLabel(p: RowProblem) = when (p) {
    RowProblem.BAD_DATE -> R.string.xl_problem_bad_date
    RowProblem.BAD_AMOUNT -> R.string.xl_problem_bad_amount
    RowProblem.UNKNOWN_TYPE -> R.string.xl_problem_unknown_type
    RowProblem.NO_WALLET -> R.string.xl_problem_no_wallet
    RowProblem.UNKNOWN_WALLET -> R.string.xl_problem_unknown_wallet
    RowProblem.NO_TO_WALLET -> R.string.xl_problem_no_to_wallet
    RowProblem.SAME_WALLET -> R.string.xl_problem_same_wallet
}

private fun rangeLabel(r: ExportRange) = when (r) {
    ExportRange.THIS_MONTH -> R.string.xl_range_this_month
    ExportRange.LAST_MONTH -> R.string.xl_range_last_month
    ExportRange.THIS_YEAR -> R.string.xl_range_this_year
    ExportRange.ALL -> R.string.xl_range_all
}

@Composable
private fun Notice(text: String, background: Color, ink: Color) {
    Surface(color = background, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(text, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
    }
}
