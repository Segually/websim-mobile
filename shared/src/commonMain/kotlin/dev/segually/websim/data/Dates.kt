package dev.segually.websim.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.floor
import kotlin.time.Clock

private val months = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

fun parseInstant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** "March 18, 2026" (`Intl` en-US long date). */
fun longDate(at: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val d = at.toLocalDateTime(zone)
    return "${months[d.monthNumber - 1]} ${d.dayOfMonth}, ${d.year}"
}

/** The group headings of the projects / likes panels: Today, Yesterday, 2 days ago, 3 days ago, then the date. */
fun dayGroup(at: Instant, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val days = at.toLocalDateTime(zone).date.daysUntil(now.toLocalDateTime(zone).date)
    return when (days) {
        0 -> "Today"
        1 -> "Yesterday"
        2 -> "2 days ago"
        3 -> "3 days ago"
        else -> longDate(at, zone)
    }
}

/** The site's `timeago` wording: "just now" under 10 s, then "5 minutes ago", "8 months ago". */
fun timeAgo(at: Instant, now: Instant = Clock.System.now()): String {
    val steps = doubleArrayOf(60.0, 60.0, 24.0, 7.0, 365.0 / 7 / 12, 12.0)
    val units = listOf("second", "minute", "hour", "day", "week", "month", "year")
    var diff = abs((now - at).inWholeMilliseconds / 1000.0)
    var i = 0
    while (i < steps.size && diff >= steps[i]) { diff /= steps[i]; i++ }
    val n = floor(diff).toLong()
    if (i == 0 && n <= 9) return "just now"
    return "$n ${units[i]}${if (n > 1) "s" else ""} ago"
}

/**
 * The post header on a profile's Posts tab: whole minutes/hours/days, no weeks, months from 30 days.
 * Inferred from 20+ live samples (47.7h → "1 day ago", 26d → "26 days ago", 32d and 49d → "1 month ago"); the 27-31 day edge wasn't seen.
 */
fun profileAge(at: Instant, now: Instant = Clock.System.now()): String {
    val minutes = abs((now - at).inWholeMinutes)
    val (n, unit) = when {
        minutes < 1 -> return "just now"
        minutes < 60 -> minutes to "minute"
        minutes < 60 * 24 -> minutes / 60 to "hour"
        minutes < 60 * 24 * 30 -> minutes / (60 * 24) to "day"
        minutes < 60L * 24 * 365 -> minutes / (60 * 24 * 30) to "month"
        else -> minutes / (60L * 24 * 365) to "year"
    }
    return "$n $unit${if (n > 1) "s" else ""} ago"
}

/** `new Date(seconds * 1000).toLocaleDateString()` in en-US: M/D/YYYY. */
fun usDate(epochSeconds: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val d = Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(zone)
    return "${d.monthNumber}/${d.dayOfMonth}/${d.year}"
}
