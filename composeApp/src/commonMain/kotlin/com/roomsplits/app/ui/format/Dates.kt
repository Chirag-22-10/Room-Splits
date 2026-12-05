package com.roomsplits.app.ui.format

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.todayIn
import kotlin.time.Clock

private val MONTHS = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

fun LocalDate.monthName(): String = MONTHS[month.number - 1]

fun LocalDate.shortMonth(): String = monthName().take(3)

/** "December 2026" */
fun LocalDate.monthYear(): String = "${monthName()} $year"

/** "Today", "Yesterday", "5 Dec", or "5 Dec 2025" outside the current year. */
fun LocalDate.friendly(today: LocalDate): String = when (daysUntil(today)) {
    0 -> "Today"
    1 -> "Yesterday"
    else -> if (year == today.year) "$day ${shortMonth()}" else "$day ${shortMonth()} $year"
}

/** Material date pickers work in UTC milliseconds at midnight. */
fun LocalDate.toPickerMillis(): Long = toEpochDays() * MILLIS_PER_DAY

fun localDateFromPickerMillis(millis: Long): LocalDate = LocalDate.fromEpochDays(millis.floorDiv(MILLIS_PER_DAY))

private const val MILLIS_PER_DAY = 86_400_000L
