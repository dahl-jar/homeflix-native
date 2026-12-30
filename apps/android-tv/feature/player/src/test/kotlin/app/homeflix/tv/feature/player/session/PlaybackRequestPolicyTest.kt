package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.MediaSourceDto
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybackRequestPolicyTest {
    @Test
    fun `should disable direct stream during discovery`() {
        val policy = androidTvPlaybackPolicy()

        assertTrue(policy.enableDirectPlay)
        assertFalse(policy.enableDirectStream)
        assertTrue(policy.enableTranscoding)
        assertTrue(policy.allowVideoStreamCopy)
        assertTrue(policy.allowAudioStreamCopy)
    }

    @Test
    fun `should allow supported direct stream for remote source`() {
        val policy = androidTvPlaybackPolicy(mediaSource(isRemote = true))

        assertFalse(policy.enableDirectPlay)
        assertTrue(policy.enableDirectStream)
        assertTrue(policy.enableTranscoding)
    }

    @Test
    fun `should retain exact direct play for local source`() {
        val policy = androidTvPlaybackPolicy(mediaSource(isRemote = false))

        assertTrue(policy.enableDirectPlay)
        assertTrue(policy.enableDirectStream)
        assertTrue(policy.enableTranscoding)
    }

    @Test
    fun `should allow supported direct stream when source locality is unknown`() {
        val policy = androidTvPlaybackPolicy(mediaSource(isRemote = null))

        assertFalse(policy.enableDirectPlay)
        assertTrue(policy.enableDirectStream)
    }

    @Test
    fun `should disable unsupported direct stream during release`() {
        val policy = androidTvPlaybackPolicy(mediaSource(isRemote = true, supportsDirectStream = false))

        assertFalse(policy.enableDirectStream)
    }

    @Test
    fun `should disable unsupported local direct play`() {
        val local = mediaSource(isRemote = false).copy(supportsDirectPlay = false)

        val policy = androidTvPlaybackPolicy(local)

        assertFalse(policy.enableDirectPlay)
        assertTrue(policy.enableDirectStream)
    }

    private fun mediaSource(
        isRemote: Boolean?,
        supportsDirectStream: Boolean = true,
    ): MediaSourceDto =
        MediaSourceDto(
            id = "source-1",
            name = "Source",
            supportsDirectPlay = true,
            supportsDirectStream = supportsDirectStream,
            supportsTranscoding = true,
            transcodingUrl = "/Videos/item-1/master.m3u8",
            transcodingSubProtocol = "hls",
            mediaStreams = emptyList(),
            isRemote = isRemote,
        )
}
