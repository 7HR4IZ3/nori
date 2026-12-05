package app.thraize.nori.data

import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Tiny in-memory cache so revisiting a screen doesn't re-spend a site's rate limit. Safe to use from several threads at
 * once (source work runs off the main thread): every touch of the map is a few instructions, guarded by a spin lock.
 */
@OptIn(ExperimentalAtomicApi::class)
class TtlCache<K : Any, V : Any>(private val ttl: Duration = 5.minutes) {
    private class Entry<V>(val value: V, val storedAt: TimeMark)

    private val entries = mutableMapOf<K, Entry<V>>()
    private val gate = AtomicInt(0)

    private inline fun <R> locked(block: () -> R): R {
        while (!gate.compareAndSet(0, 1)) { /* another thread is in the map for an instant */ }
        try {
            return block()
        } finally {
            gate.store(0)
        }
    }

    fun peek(key: K): V? = locked { entries[key]?.takeIf { it.storedAt.elapsedNow() < ttl }?.value }

    fun clear() = locked { entries.clear() }

    fun put(key: K, value: V) {
        locked { entries[key] = Entry(value, TimeSource.Monotonic.markNow()) }
    }

    private val flights = SingleFlight<K, V>()

    /**
     * The cached value, or [loader]'s answer (cached). Callers that miss on the same key at the same moment share one
     * [loader] run instead of each going to the network.
     */
    suspend fun getOrLoad(key: K, loader: suspend () -> V): V {
        peek(key)?.let { return it }
        return flights.run(key) {
            // Someone else may have just filled it while we were queued.
            peek(key) ?: loader().also { put(key, it) }
        }
    }
}
