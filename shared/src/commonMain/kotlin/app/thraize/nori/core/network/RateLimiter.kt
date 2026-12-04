package app.thraize.nori.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

/**
 * Spaces requests at least [minIntervalMs] apart so we stay well under MangaDex's
 * ~5 req/s per-IP limit. Callers simply `acquire()` before each request.
 */
class RateLimiter(private val minIntervalMs: Long) {
    private val mutex = Mutex()
    private val clock = TimeSource.Monotonic.markNow()
    private var nextSlotMs = 0L

    private fun nowMs(): Long = clock.elapsedNow().inWholeMilliseconds

    suspend fun acquire() {
        mutex.withLock {
            val now = nowMs()
            val slot = maxOf(now, nextSlotMs)
            nextSlotMs = slot + minIntervalMs
            val wait = slot - now
            if (wait > 0) delay(wait)
        }
    }

    /** After a 429 / 5xx, push every subsequent request back by [ms]. */
    suspend fun penalize(ms: Long) {
        mutex.withLock {
            nextSlotMs = maxOf(nextSlotMs, nowMs() + ms)
        }
    }
}
