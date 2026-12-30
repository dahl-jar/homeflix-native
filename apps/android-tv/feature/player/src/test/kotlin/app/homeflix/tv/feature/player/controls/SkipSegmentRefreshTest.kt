package app.homeflix.tv.feature.player.controls

import app.homeflix.tv.feature.player.SegmentDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SkipSegmentRefreshTest {
    @Test
    fun `should publish markers arriving after startup`() =
        runTest {
            var calls = 0
            val updates = mutableListOf<List<SkipSegment>>()

            refreshSkipSegments(
                fetch = {
                    calls += 1
                    if (calls == 1) listOf(INTRO) else listOf(INTRO, OUTRO)
                },
                onSegments = updates::add,
            )

            assertEquals(2, calls)
            assertEquals(listOf(listOf("intro"), listOf("intro", "outro")), updates.map { it.map(SkipSegment::id) })
            assertEquals(SEGMENT_REFRESH_DELAY_MS, testScheduler.currentTime)
        }

    @Test
    fun `should stop retries at the limit`() =
        runTest {
            var calls = 0

            refreshSkipSegments(fetch = {
                calls += 1
                emptyList()
            }, onSegments = {})

            assertEquals(SEGMENT_REFRESH_ATTEMPTS, calls)
            assertEquals((SEGMENT_REFRESH_ATTEMPTS - 1) * SEGMENT_REFRESH_DELAY_MS, testScheduler.currentTime)
        }

    @Test
    fun `should retain markers across failed refresh`() =
        runTest {
            var calls = 0
            val updates = mutableListOf<List<SkipSegment>>()

            refreshSkipSegments(
                fetch = {
                    calls += 1
                    when (calls) {
                        1 -> listOf(INTRO)
                        2 -> error("unavailable")
                        else -> listOf(INTRO, OUTRO)
                    }
                },
                onSegments = updates::add,
            )

            assertEquals(3, calls)
            assertEquals(listOf(listOf("intro"), listOf("intro", "outro")), updates.map { it.map(SkipSegment::id) })
        }

    @Test
    fun `should stop refreshing when cancelled`() =
        runTest {
            var calls = 0
            val refresh =
                launch {
                    refreshSkipSegments(fetch = {
                        calls += 1
                        emptyList()
                    }, onSegments = {})
                }
            runCurrent()

            refresh.cancel()
            advanceTimeBy(SEGMENT_REFRESH_DELAY_MS)
            runCurrent()

            assertEquals(1, calls)
            assertTrue(refresh.isCancelled)
        }

    @Test
    fun `should propagate request cancellation`() =
        runTest {
            var published = false
            val refresh =
                launch {
                    refreshSkipSegments(fetch = { throw CancellationException() }, onSegments = { published = true })
                }

            runCurrent()

            assertTrue(refresh.isCancelled)
            assertFalse(published)
        }

    @Test
    fun `should autoplay only final outro`() {
        val outro = SkipSegment("outro", SegmentType.OUTRO, 900_000_000, 1_000_000_000)

        assertTrue(isFinalOutro(outro, durationSeconds = 100.0))
        assertFalse(isFinalOutro(outro, durationSeconds = 101.0))
        assertFalse(isFinalOutro(outro, durationSeconds = 0.0))
        assertFalse(isFinalOutro(outro, durationSeconds = Double.POSITIVE_INFINITY))
        assertFalse(isFinalOutro(outro, durationSeconds = 90.0))
        assertFalse(isFinalOutro(outro.copy(type = SegmentType.INTRO), durationSeconds = 100.0))
        assertFalse(isFinalOutro(null, durationSeconds = 100.0))
    }

    private companion object {
        val INTRO = SegmentDto("intro", "Intro", 0, 600_000_000)
        val OUTRO = SegmentDto("outro", "Outro", 900_000_000, 1_000_000_000)
    }
}
