package com.hiroshi.bonchosu.ui.components

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toNSDateComponents
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale

private fun format(parts: NSDateComponents, setUp: NSDateFormatter.() -> Unit): String {
    val date = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian).dateFromComponents(parts) ?: return ""
    return NSDateFormatter().apply { locale = NSLocale.currentLocale; setUp() }.stringFromDate(date)
}

@Composable
actual fun formatDate(date: LocalDate): String =
    format(date.toNSDateComponents()) { dateStyle = NSDateFormatterMediumStyle; timeStyle = NSDateFormatterNoStyle }

@Composable
actual fun formatMonth(date: LocalDate): String =
    format(date.toNSDateComponents()) { setLocalizedDateFormatFromTemplate("MMMMyyyy") }

@Composable
actual fun formatTime(time: LocalTime): String {
    // A date is needed to build one; only the time is shown.
    val parts = NSDateComponents().apply {
        year = 2000
        month = 1
        day = 1
        hour = time.hour.toLong()
        minute = time.minute.toLong()
    }
    return format(parts) { dateStyle = NSDateFormatterNoStyle; timeStyle = NSDateFormatterShortStyle }
}

@Composable
actual fun is24HourClock(): Boolean =
    NSDateFormatter.dateFormatFromTemplate("j", options = 0u, locale = NSLocale.currentLocale)?.contains("a") == false

@Composable
actual fun formatWeekday(date: LocalDate, withYear: Boolean): String =
    format(date.toNSDateComponents()) { setLocalizedDateFormatFromTemplate(if (withYear) "EEEdMMMyyyy" else "EEEdMMM") }

@Composable
actual fun formatDayMonth(date: LocalDate, withYear: Boolean): String =
    format(date.toNSDateComponents()) { setLocalizedDateFormatFromTemplate(if (withYear) "dMMMyyyy" else "dMMM") }

@Composable
actual fun shortMonthNames(): List<String> =
    NSDateFormatter().apply { locale = NSLocale.currentLocale }.shortMonthSymbols.map { it.toString() }
