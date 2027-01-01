package com.hiroshi.bonchosu.core

import com.hiroshi.bonchosu.core.dates.*
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A closed range of epoch millis [startMs, endMs]. */
data class DateRange(val startMs: Long, val endMs: Long) {
    operator fun contains(ms: Long) = ms in startMs..endMs
}

enum class PeriodKind { WEEK, MONTH, YEAR }

object Periods {

    fun zone(): TimeZone = TimeZone.currentSystemDefault()

    fun startOfDay(date: LocalDate, zone: TimeZone = zone()): Long =
        date.atStartOfDayIn(zone).toEpochMilliseconds()

    fun endOfDay(date: LocalDate, zone: TimeZone = zone()): Long =
        startOfDay(date.plusDays(1), zone) - 1

    fun toDate(ms: Long, zone: TimeZone = zone()): LocalDate = toDateTime(ms, zone).date

    fun toDateTime(ms: Long, zone: TimeZone = zone()): LocalDateTime =
        Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)

    fun toMs(dateTime: LocalDateTime, zone: TimeZone = zone()): Long =
        dateTime.toInstant(zone).toEpochMilliseconds()

    fun month(ym: YearMonth, zone: TimeZone = zone()) =
        DateRange(startOfDay(ym.atDay(1), zone), endOfDay(ym.atEndOfMonth(), zone))

    /** Weeks start on Monday (the usual convention in Indonesia). */
    fun week(containing: LocalDate, zone: TimeZone = zone()): DateRange {
        val start = containing.minusDays((containing.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber).toLong())
        return DateRange(startOfDay(start, zone), endOfDay(start.plusDays(6), zone))
    }

    fun year(year: Int, zone: TimeZone = zone()) =
        DateRange(startOfDay(LocalDate(year, 1, 1), zone), endOfDay(LocalDate(year, 12, 31), zone))

    /** The period of [kind] that contains [anchor], shifted by [offset] periods. */
    fun of(kind: PeriodKind, anchor: LocalDate, offset: Int = 0, zone: TimeZone = zone()): DateRange = when (kind) {
        PeriodKind.WEEK -> week(anchor.plusWeeks(offset.toLong()), zone)
        PeriodKind.MONTH -> month(YearMonth.from(anchor).plusMonths(offset.toLong()), zone)
        PeriodKind.YEAR -> year(anchor.year + offset, zone)
    }

    /** Days left in the range counting today, at least 1. */
    fun daysLeft(range: DateRange, today: LocalDate, zone: TimeZone = zone()): Int {
        val days = today.daysUntil(toDate(range.endMs, zone)) + 1
        return days.coerceAtLeast(1)
    }
}
