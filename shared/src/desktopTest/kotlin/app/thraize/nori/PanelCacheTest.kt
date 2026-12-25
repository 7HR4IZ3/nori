package app.thraize.nori

import app.thraize.nori.core.image.Panel
import app.thraize.nori.feature.reader.PanelCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

class PanelCacheTest {
    @Test
    fun aPageTurnedPastWhileBeingLookedAtIsNotLookedAtAgain() = runBlocking {
        val looks = AtomicInteger()
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val look = { _: String, _: Boolean ->
            looks.incrementAndGet()
            started.countDown()
            finish.await(5, TimeUnit.SECONDS)
            emptyList<Panel>()
        }
        val first = launch(Dispatchers.Default) { PanelCache.panels("turned-past", true, look) }
        started.await(5, TimeUnit.SECONDS)
        first.cancel()
        val again = async(Dispatchers.Default) { PanelCache.panels("turned-past", true, look) }
        finish.countDown()
        withTimeout(10_000) { again.await() }
        assertEquals(1, looks.get())
    }
}
