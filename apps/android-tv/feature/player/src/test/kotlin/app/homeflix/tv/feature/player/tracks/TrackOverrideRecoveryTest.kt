package app.homeflix.tv.feature.player.tracks

import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.recovery.PlayerErrorDetails
import app.homeflix.tv.feature.player.session.RuntimeFixture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackOverrideRecoveryTest {
    @Test
    fun `should recover queued error after subtitle preparation fails`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            val prepared = CompletableDeferred<Unit>()
            fixture.beforeNegotiation = {
                if (fixture.negotiations.size == 2) {
                    prepared.await()
                    error("subtitle unavailable")
                }
            }
            val switch =
                launch {
                    fixture.runtime.selectSubtitleTrack(
                        fixture.runtime.snapshot.value.tracks.subtitleTracks
                            .single(),
                    )
                }
            runCurrent()
            binding.callbacks.onError(PlayerErrorDetails(reason = "ERROR_CODE_IO_UNSPECIFIED"))
            runCurrent()

            prepared.complete(Unit)
            switch.join()
            runCurrent()

            assertEquals(3, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations.last().excludedSourceIds)
            assertTrue(binding.disposed)
            assertEquals(2, fixture.bindings.size)
        }

    @Test
    fun `should discard old player error after track replacement`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            val prepared = CompletableDeferred<Unit>()
            fixture.beforeNegotiation = { prepared.await() }
            val switch =
                launch {
                    fixture.runtime.selectSubtitleTrack(
                        fixture.runtime.snapshot.value.tracks.subtitleTracks
                            .single(),
                    )
                }
            runCurrent()
            binding.callbacks.onError(PlayerErrorDetails(reason = "ERROR_CODE_IO_UNSPECIFIED"))
            runCurrent()

            prepared.complete(Unit)
            switch.join()
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(2, fixture.bindings.size)
            assertTrue(binding.disposed)
            assertFalse(fixture.bindings.last().disposed)
        }
}
