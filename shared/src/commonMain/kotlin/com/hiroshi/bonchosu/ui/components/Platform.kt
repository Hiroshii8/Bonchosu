package com.hiroshi.bonchosu.ui.components

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** A medium-length date in the app's language, e.g. "Oct 3, 2026". */
@Composable
expect fun formatDate(date: LocalDate): String

/** Month and year, e.g. "October 2026". */
@Composable
expect fun formatMonth(date: LocalDate): String

/** A short time, following the language. */
@Composable
expect fun formatTime(time: LocalTime): String

/** Whether the phone is set to a 24-hour clock. */
@Composable
expect fun is24HourClock(): Boolean

/** "Sat 3 Oct", with the year when [withYear]. */
@Composable
expect fun formatWeekday(date: LocalDate, withYear: Boolean): String

/** "3 Oct", with the year when [withYear]. */
@Composable
expect fun formatDayMonth(date: LocalDate, withYear: Boolean): String

/** The short month names, January first, e.g. "Oct". */
@Composable
expect fun shortMonthNames(): List<String>
