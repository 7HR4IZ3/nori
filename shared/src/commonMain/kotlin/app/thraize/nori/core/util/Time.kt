package app.thraize.nori.core.util

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** "now", "12m", "5h", "3d", "2w", "4mo", "1y" for an ISO-8601 timestamp. */
@OptIn(ExperimentalTime::class)
fun timeAgo(iso: String?): String? {
    val then = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val seconds = (Clock.System.now() - then).inWholeSeconds.coerceAtLeast(0)
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        seconds < 60 -> "now"
        minutes < 60 -> "${minutes}m"
        hours < 24 -> "${hours}h"
        days < 7 -> "${days}d"
        days < 30 -> "${days / 7}w"
        days < 365 -> "${days / 30}mo"
        else -> "${days / 365}y"
    }
}
