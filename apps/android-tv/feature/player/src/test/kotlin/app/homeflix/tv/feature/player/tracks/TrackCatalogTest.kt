package app.homeflix.tv.feature.player.tracks

import app.homeflix.tv.feature.player.MediaSourceDto
import app.homeflix.tv.feature.player.MediaStreamDto
import app.homeflix.tv.feature.player.session.trackCatalog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class TrackCatalogTest {
    @ParameterizedTest
    @ValueSource(strings = ["Audio", "Subtitle"])
    fun `should retain unknown selected tracks`(type: String) {
        val source =
            source(
                id = "source",
                mediaStreams =
                    listOf(
                        stream(index = 1, type = type, title = "Director commentary"),
                        stream(index = 4, type = type, language = "und", channels = 6),
                        stream(index = 7, type = type, title = "Japanese 5.1"),
                        stream(index = 9, type = type, language = "eng"),
                    ),
            )

        val catalog = trackCatalog(source, audioStreamIndex = 4, subtitleStreamIndex = 4)
        val tracks = if (type == "Audio") catalog.audioTracks else catalog.subtitleTracks

        val unknownLabel = if (type == "Audio") "Unknown · 5.1" else "Unknown"
        assertEquals(listOf(unknownLabel, "Japanese", "English"), tracks.map { it.label })
        assertEquals(listOf(4, 7, 9), tracks.map { it.streamIndex })
        assertEquals(listOf(1, 2, 3), tracks.map { it.typeOrdinal })
        val selected = if (type == "Audio") catalog.selectedAudioTrack else catalog.selectedSubtitleTrack
        assertEquals(4, selected?.streamIndex)
    }

    private fun source(
        id: String,
        mediaStreams: List<MediaStreamDto>,
    ) = MediaSourceDto(id, null, true, true, true, null, null, mediaStreams)

    private fun stream(
        index: Int,
        type: String,
        language: String? = null,
        channels: Int? = null,
        title: String? = null,
    ) = MediaStreamDto(index, type, language, null, title, channels, false, false, null)
}
