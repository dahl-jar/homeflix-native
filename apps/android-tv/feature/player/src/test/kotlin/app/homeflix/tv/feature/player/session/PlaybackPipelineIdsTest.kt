package app.homeflix.tv.feature.player.session

import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PlaybackPipelineIdsTest {
    @Test
    fun `should accept maximum length pipeline id`() {
        val id = "x".repeat(64)
        val pipeline = pipeline(id)

        val attempt = pipeline.startAttempt()

        assertEquals("$id-a1", attempt.attemptId)
    }

    @Test
    fun `should restore active attempt after failed preparation`() {
        val pipeline = pipeline(id = "native-abc")
        pipeline.startAttempt()
        val active = pipeline.selectAttemptSource("source-1", "Movie")
        pipeline.startAttempt()

        pipeline.restoreAttempt(active)

        val event = pipeline.nextEvent("playback_quality_sample")
        assertEquals("native-abc-a1", event.getValue("attemptId").jsonPrimitive.content)
        assertEquals("source-1", event.getValue("mediaSourceId").jsonPrimitive.content)
        assertEquals("native-abc-a3", pipeline.startAttempt().attemptId)
    }

    @Test
    fun `should reject invalid pipeline ids`() {
        assertThrows(IllegalArgumentException::class.java) { pipeline(id = "") }
        assertThrows(IllegalArgumentException::class.java) { pipeline(id = "has space") }
        assertThrows(IllegalArgumentException::class.java) { pipeline(id = "x".repeat(65)) }
    }

    @Test
    fun `should number attempts within the pipeline`() {
        val pipeline = pipeline(id = "native-abc")

        val first = pipeline.startAttempt()
        val second = pipeline.startAttempt()

        assertEquals("native-abc-a1", first.attemptId)
        assertEquals("native-abc-a2", second.attemptId)
        assertEquals(2, second.attempt)
    }

    @Test
    fun `should build sequenced event envelopes for selected source`() {
        var clock = 1_000L
        val pipeline = pipeline(id = "native-abc", now = { clock })
        val attempt = pipeline.startAttempt()
        pipeline.selectAttemptSource("source-9", "Remux")
        clock = 1_250L

        val event = pipeline.nextEvent("player_failed")

        assertEquals("player_failed", event.getValue("event").jsonPrimitive.content)
        assertEquals("native-abc", event.getValue("pipelineId").jsonPrimitive.content)
        assertEquals(attempt.attemptId, event.getValue("attemptId").jsonPrimitive.content)
        assertEquals("1", event.getValue("sequence").jsonPrimitive.content)
        assertEquals("native", event.getValue("component").jsonPrimitive.content)
        assertEquals("item-1", event.getValue("itemId").jsonPrimitive.content)
        assertEquals("source-9", event.getValue("mediaSourceId").jsonPrimitive.content)
        assertEquals("Remux", event.getValue("sourceName").jsonPrimitive.content)
        assertEquals("250", event.getValue("elapsedMs").jsonPrimitive.content)
        assertEquals(
            "2",
            pipeline
                .nextEvent("next")
                .getValue("sequence")
                .jsonPrimitive.content,
        )
    }

    private fun pipeline(
        id: String,
        now: () -> Long = { 0L },
    ): PlaybackPipelineIds =
        PlaybackPipelineIds(
            itemId = "item-1",
            itemName = "Item",
            pipelineId = id,
            now = now,
        )
}
