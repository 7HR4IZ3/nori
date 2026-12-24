package app.thraize.nori.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Runs one piece of work per key at a time. Callers that ask for the same key while it is running wait for that one
 * answer instead of each making their own request: on Home, two rows that want the same genre from the same source
 * used to both go to the site.
 *
 * If the caller that is doing the work is cancelled (say its screen closed), the others are not failed with it: one of
 * them simply takes over.
 */
class SingleFlight<K : Any, V : Any> {
    private val lock = Mutex()
    private val running = mutableMapOf<K, CompletableDeferred<V>>()

    suspend fun run(key: K, block: suspend () -> V): V {
        while (true) {
            var mine: CompletableDeferred<V>? = null
            var other: CompletableDeferred<V>? = null
            lock.withLock {
                other = running[key]
                if (other == null) {
                    mine = CompletableDeferred<V>().also { running[key] = it }
                }
            }
            val waiting = other
            if (waiting != null) {
                try {
                    return waiting.await()
                } catch (e: CancellationException) {
                    // The one doing the work was cancelled, not us: go round again and take over.
                    if (!currentCoroutineContext().isActive) throw e
                    continue
                }
            }
            val flight = mine!!
            val outcome = runCatching { block() }
            // Forget this run before telling anyone it ended. A waiter can carry on right inside `complete`, and one that found the
            // ended run still listed would ask it again and again, on the main thread for good. Not cancellable, or a cancelled
            // caller could leave its run listed for ever.
            withContext(NonCancellable) { lock.withLock { running.remove(key) } }
            outcome.fold(flight::complete, flight::completeExceptionally)
            return outcome.getOrThrow()
        }
    }
}
