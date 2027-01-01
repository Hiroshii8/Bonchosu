package com.hiroshi.bonchosu.core.dates

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

// The few java.time-style calls the app uses, on top of kotlinx-datetime, so shared and Android code read the same.

private fun nowHere(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

fun LocalDate.Companion.now(): LocalDate = nowHere().date
fun LocalDate.Companion.of(year: Int, month: Int, day: Int): LocalDate = LocalDate(year, month, day)
fun LocalTime.Companion.now(): LocalTime = nowHere().time
fun LocalTime.Companion.of(hour: Int, minute: Int): LocalTime = LocalTime(hour, minute)
val LocalTime.Companion.NOON: LocalTime get() = LocalTime(12, 0)
val LocalTime.Companion.MIDNIGHT: LocalTime get() = LocalTime(0, 0)

fun LocalDateTime.toLocalDate(): LocalDate = date
fun LocalDateTime.toLocalTime(): LocalTime = time

val LocalDate.monthValue: Int get() = month.number
fun LocalDate.lengthOfMonth(): Int = YearMonth(year, month).numberOfDays
fun LocalDate.plusDays(n: Long): LocalDate = plus(n, DateTimeUnit.DAY)
fun LocalDate.minusDays(n: Long): LocalDate = minus(n, DateTimeUnit.DAY)
fun LocalDate.plusWeeks(n: Long): LocalDate = plus(n, DateTimeUnit.WEEK)
fun LocalDate.plusMonths(n: Long): LocalDate = plus(n, DateTimeUnit.MONTH)
fun LocalDate.plusYears(n: Long): LocalDate = plus(DatePeriod(years = n.toInt()))
fun LocalDate.withDayOfMonth(day: Int): LocalDate = LocalDate(year, month.number, day)
/** Like java.time, a day past the end of the new month is pulled back to its last day. */
fun LocalDate.withMonth(month: Int): LocalDate = LocalDate(year, month, minOf(day, YearMonth(year, month).numberOfDays))
fun LocalDate.isBefore(other: LocalDate): Boolean = this < other
fun LocalDate.isAfter(other: LocalDate): Boolean = this > other

fun YearMonth.Companion.from(date: LocalDate): YearMonth = YearMonth(date.year, date.month)
fun YearMonth.Companion.from(dateTime: LocalDateTime): YearMonth = from(dateTime.date)
fun YearMonth.Companion.now(): YearMonth = from(LocalDate.now())
fun YearMonth.atDay(day: Int): LocalDate = LocalDate(year, month.number, day)
fun YearMonth.atEndOfMonth(): LocalDate = atDay(numberOfDays)
fun YearMonth.lengthOfMonth(): Int = numberOfDays
fun YearMonth.plusMonths(n: Long): YearMonth = YearMonth.from(atDay(1).plusMonths(n))
fun YearMonth.minusMonths(n: Long): YearMonth = plusMonths(-n)
fun YearMonth.isBefore(other: YearMonth): Boolean = this < other
fun YearMonth.Companion.of(year: Int, month: Int): YearMonth = YearMonth(year, month)
fun LocalDateTime.Companion.of(year: Int, month: Int, day: Int, hour: Int, minute: Int): LocalDateTime =
    LocalDateTime(year, month, day, hour, minute)

/** Epoch millis now. */
fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
