package com.hiroshi.bonchosu.excel

import com.hiroshi.bonchosu.core.dates.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToLong

/** One cell. */
sealed interface Cell {
    data class Text(val value: String, val bold: Boolean = false) : Cell
    /** Minor units: 1250000 shows as 1,250,000, or as 12,500.00 with [exponent] 2. */
    data class Money(val value: Long, val bold: Boolean = false, val exponent: Int = 0) : Cell
    /** A plain number; [percent] shows 0.25 as 25%. */
    data class Number(val value: Double, val percent: Boolean = false, val bold: Boolean = false) : Cell
    data class Date(val value: LocalDate) : Cell
    data object Empty : Cell
}

/** A dropdown on a column: [range] like "B2:B1000", [source] like "Lists!\$A\$2:\$A\$4". */
data class Dropdown(val range: String, val source: String)

data class Sheet(
    val name: String,
    val rows: List<List<Cell>>,
    /** Width in characters, per column from A. */
    val widths: List<Int> = emptyList(),
    val freezeHeader: Boolean = false,
    val dropdowns: List<Dropdown> = emptyList(),
)

/** A cell value read back from a file. Numbers stay numbers; [date] is set when the cell is formatted as a date. */
data class ReadCell(val text: String, val number: Double? = null, val date: LocalDateTime? = null)

class XlsxFormatException(message: String) : Exception(message)

/** Excel stores dates as days since 1899-12-30 (the 1900 date system, including its leap-year bug). */
object ExcelSerial {
    private val EPOCH = LocalDate(1899, 12, 30)

    fun serial(d: LocalDate): Long = EPOCH.daysUntil(d).toLong()

    fun fromSerial(v: Double): LocalDateTime {
        var days = kotlin.math.floor(v).toLong()
        var seconds = ((v - days) * 86_400).roundToLong()
        if (seconds >= 86_400) { days += 1; seconds -= 86_400 }
        return EPOCH.plus(days, DateTimeUnit.DAY).atTime(LocalTime.fromSecondOfDay(seconds.toInt()))
    }
}
