package app.homeflix.tv.feature.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStuckRecoveryTest {
    @Test
    fun `should retry stuck source once`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlayingChange(true)
            runCurrent()

            binding.callbacks.onError(stuckPlaybackError())
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(emptySet<String>(), fixture.negotiations[1].excludedSourceIds)
            assertEquals("source-1", fixture.negotiations[1].preferredMediaSourceId)
            assertEquals(2, fixture.bindings.size)
            val failureEvent =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "player_failed"
                }
            assertEquals("retry_same_source", failureEvent.getValue("recoveryAction").jsonPrimitive.content)
        }

    @Test
    fun `should reject the source when playback stalls twice`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val first = fixture.bindings.single()
            first.callbacks.onError(stuckPlaybackError())
            runCurrent()

            val retried = fixture.bindings.last()
            retried.callbacks.onError(stuckPlaybackError())
            runCurrent()

            assertEquals(3, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations[2].excludedSourceIds)
            assertNull(fixture.negotiations[2].preferredMediaSourceId)
        }

    @Test
    fun `should reject source after non-timeout error`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            val ioError =
                PlayerErrorDetails(reason = "ERROR_CODE_IO_UNSPECIFIED", telemetry = mapOf("errorType" to "source"))

            binding.callbacks.onError(ioError)
            runCurrent()

            assertEquals(setOf("source-1"), fixture.negotiations[1].excludedSourceIds)
            assertNull(fixture.negotiations[1].preferredMediaSourceId)
        }

    private fun stuckPlaybackError(): PlayerErrorDetails =
        PlayerErrorDetails(
            reason = "ERROR_CODE_TIMEOUT",
            telemetry =
                mapOf(
                    "errorType" to "playback",
                    "errorCode" to 1_003,
                    "errorName" to "ERROR_CODE_TIMEOUT",
                ),
        )
}
