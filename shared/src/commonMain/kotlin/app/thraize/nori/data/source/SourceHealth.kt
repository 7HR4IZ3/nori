package app.thraize.nori.data.source

import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.domain.SourceKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

enum class SourceState { Unknown, Online, Offline }

data class SourceStatus(
    val state: SourceState = SourceState.Unknown,
    val detail: String? = null,
    /** Epoch millis of the last call that worked, kept through later failures so "last worked 2h ago" can be said. */
    val lastOkAt: Long? = null,
    /** Epoch millis of the last failure while offline. */
    val failedAt: Long? = null,
)

/**
 * Whether each source is answering, learned from the calls the app already makes (a success marks
 * it online, a failure offline with a readable reason), so it costs no extra requests. The Home
 * strip and the You list read it; "Check now" refreshes it on demand.
 */
@OptIn(ExperimentalTime::class)
class SourceHealth(private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private val _status = MutableStateFlow<Map<SourceKind, SourceStatus>>(emptyMap())
    val status: StateFlow<Map<SourceKind, SourceStatus>> = _status.asStateFlow()

    fun ok(kind: SourceKind) = _status.update { it + (kind to SourceStatus(SourceState.Online, lastOkAt = now())) }

    fun failed(kind: SourceKind, error: Throwable) = _status.update { map ->
        map + (kind to SourceStatus(SourceState.Offline, describe(error), lastOkAt = map[kind]?.lastOkAt, failedAt = now()))
    }

    /**
     * True while a source that just failed is still being given a rest. Browsing skips it for a short while instead of
     * making every row wait out another timeout; opening a title or a chapter always tries, and "Retry" clears this.
     */
    fun shouldSkip(kind: SourceKind): Boolean {
        val s = _status.value[kind] ?: return false
        val at = s.failedAt ?: return false
        return s.state == SourceState.Offline && now() - at < SKIP_MS
    }

    /** Forget recent failures so the next browse asks every source again. */
    fun forgetFailures() = _status.update { map -> map.mapValues { (_, s) -> s.copy(failedAt = null) } }

    private companion object {
        const val SKIP_MS = 45_000L
    }
}

/** "Last worked 3h ago", or null when it never has this session. */
@OptIn(ExperimentalTime::class)
fun SourceStatus.lastWorkedText(nowMs: Long = Clock.System.now().toEpochMilliseconds()): String? {
    val at = lastOkAt ?: return null
    val minutes = ((nowMs - at) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "worked a moment ago"
        minutes < 60 -> "last worked ${minutes}m ago"
        minutes < 24 * 60 -> "last worked ${minutes / 60}h ago"
        else -> "last worked ${minutes / (24 * 60)}d ago"
    }
}

/** A short reason a person can read, never a stack trace. */
internal fun describe(error: Throwable): String = when (error) {
    is ApiException.Http -> when (error.status) {
        403, 503 -> "Blocking requests (HTTP ${error.status})"
        404 -> "Not found (HTTP 404)"
        429 -> "Rate limited, try again later"
        else -> "Not answering (HTTP ${error.status})"
    }
    is ApiException.Network -> "Can't connect"
    is ApiException.Source -> error.message ?: "Not working"
    else -> "Not working"
}
