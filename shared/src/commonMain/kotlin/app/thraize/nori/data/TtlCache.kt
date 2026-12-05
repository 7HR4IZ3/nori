package app.thraize.nori.data

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Tiny in-memory cache so revisiting a screen doesn't re-spend MangaDex's rate limit. */
class TtlCache<K : Any, V : Any>(private val ttl: Duration = 5.minutes) {
    private class Entry<V>(val value: V, val storedAt: TimeMark)

    private val entries = mutableMapOf<K, Entry<V>>()

    fun peek(key: K): V? = entries[key]?.takeIf { it.storedAt.elapsedNow() < ttl }?.value

    fun clear() = entries.clear()

    fun put(key: K, value: V) {
        entries[key] = Entry(value, TimeSource.Monotonic.markNow())
    }

    suspend fun getOrLoad(key: K, loader: suspend () -> V): V {
        entries[key]?.let { if (it.storedAt.elapsedNow() < ttl) return it.value }
        val value = loader()
        entries[key] = Entry(value, TimeSource.Monotonic.markNow())
        return value
    }
}
