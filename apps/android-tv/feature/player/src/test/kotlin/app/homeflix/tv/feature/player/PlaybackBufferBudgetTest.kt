package app.homeflix.tv.feature.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlaybackBufferBudgetTest {
    private val mebibyte = 1_024L * 1_024

    @Test
    fun `should give the fire stick heap a 32 MiB target`() {
        val budget = playbackBufferBudget(heapMaxBytes = 192 * mebibyte)

        assertEquals(32 * mebibyte, budget.targetBufferBytes.toLong())
    }

    @Test
    fun `should floor tiny heaps at 16 MiB`() {
        val budget = playbackBufferBudget(heapMaxBytes = 64 * mebibyte)

        assertEquals(16 * mebibyte, budget.targetBufferBytes.toLong())
    }

    @Test
    fun `should cap huge heaps at 128 MiB`() {
        val budget = playbackBufferBudget(heapMaxBytes = 1_024 * mebibyte)

        assertEquals(128 * mebibyte, budget.targetBufferBytes.toLong())
    }
}
