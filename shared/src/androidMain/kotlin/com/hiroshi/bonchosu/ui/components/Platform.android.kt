package com.hiroshi.bonchosu.ui.components

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import java.time.format.DateTimeFormatter
import java.time.Month
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()

@Composable
actual fun formatDate(date: LocalDate): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(currentLocale()).format(date.toJavaLocalDate())

@Composable
actual fun formatMonth(date: LocalDate): String =
    DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale()).format(date.toJavaLocalDate())

@Composable
actual fun formatTime(time: LocalTime): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(currentLocale()).format(time.toJavaLocalTime())

@Composable
actual fun is24HourClock(): Boolean = DateFormat.is24HourFormat(LocalContext.current)

@Composable
private fun pattern(pattern: String, date: LocalDate): String =
    DateTimeFormatter.ofPattern(pattern, currentLocale()).format(date.toJavaLocalDate())

@Composable
actual fun formatWeekday(date: LocalDate, withYear: Boolean): String = pattern(if (withYear) "EEE d MMM yyyy" else "EEE d MMM", date)

@Composable
actual fun formatDayMonth(date: LocalDate, withYear: Boolean): String = pattern(if (withYear) "d MMM yyyy" else "d MMM", date)

@Composable
actual fun shortMonthNames(): List<String> {
    val locale = currentLocale()
    return Month.entries.map { it.getDisplayName(TextStyle.SHORT, locale) }
}
