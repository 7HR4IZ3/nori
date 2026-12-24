package app.thraize.nori.feature.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class CollectMovesTest {
    @Test
    fun grabbingThePageEndsThatMoveButTheNextCommandStillWorks() = runTest {
        val done = mutableListOf<Int>()
        flowOf(1, 2, 3).collectMoves { if (it == 2) throw CancellationException("the page was grabbed") else done += it }
        assertEquals(listOf(1, 3), done)
    }

    @Test
    fun closingTheReaderStopsTheListening() = runTest {
        val started = mutableListOf<Int>()
        val reader = launch { flowOf(1, 2).collectMoves { started += it; awaitCancellation() } }
        advanceUntilIdle()
        reader.cancel()
        advanceUntilIdle()
        assertEquals(listOf(1), started)
    }
}
