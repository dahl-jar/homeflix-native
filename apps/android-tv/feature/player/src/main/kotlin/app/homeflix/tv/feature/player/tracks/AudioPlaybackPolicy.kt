package app.homeflix.tv.feature.player.tracks

import app.homeflix.tv.feature.player.MediaStreamDto
import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.session.PlaybackResolution
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val AUDIO_DESCRIPTION_PATTERN =
    Regex("""\b(?:audio[\s-]+descript(?:ion|ive)|descriptive[\s-]+audio)\b""", RegexOption.IGNORE_CASE)

internal fun compatibleAudioOverride(
    resolution: PlaybackResolution,
    deviceProfile: JsonObject,
): TrackOverride? {
    if (resolution.audioDelivery != "encode") return null
    val streams = resolution.mediaSource.mediaStreams
    val selected = streams.find { it.index == resolution.audioStreamIndex && it.type == "Audio" }
    val alternate =
        streams.firstOrNull {
            selected != null && equivalentAudio(it, selected) && supportsAudio(it, deviceProfile)
        }
    return alternate?.let {
        TrackOverride(resolution.mediaSource.id, it.index, resolution.subtitleStreamIndex)
    }
}

internal fun PlaybackRuntime.selectEqualAudio(): Boolean {
    val streams =
        accepted
            ?.takeIf { it.released.playMethod == PlayMethod.DIRECT_PLAY }
            ?.mediaSource
            ?.mediaStreams
            .orEmpty()
    val failed = streams.find { it.index == selectedAudioIndex }
    triedAudio += selectedAudioIndex
    val next = streams.firstOrNull { failed != null && it.index !in triedAudio && equivalentAudio(it, failed) }
    val track =
        state.value.tracks.audioTracks
            .find { it.streamIndex == next?.index }
    if (track != null) {
        updateSelectedTracks(audioStreamIndex = track.streamIndex)
        binding?.selectNativeAudioTrack(track.typeOrdinal)
    }
    return track != null
}

private fun equivalentAudio(
    candidate: MediaStreamDto,
    selected: MediaStreamDto,
): Boolean {
    val language = selected.language?.trim()?.lowercase()
    val sameLanguage =
        !language.isNullOrEmpty() &&
            language != "und" &&
            candidate.language?.trim()?.lowercase() == language
    val alternateContent =
        listOfNotNull(candidate.title, candidate.displayTitle).any {
            it.contains("comment", ignoreCase = true) || AUDIO_DESCRIPTION_PATTERN.containsMatchIn(it)
        }
    return candidate.index != selected.index &&
        candidate.type == "Audio" &&
        sameLanguage &&
        !candidate.isHearingImpaired &&
        candidate.isExternal != true &&
        !alternateContent
}

private fun supportsAudio(
    stream: MediaStreamDto,
    profile: JsonObject,
): Boolean {
    val codec = stream.codec?.lowercase()
    val channels = stream.channels
    if (codec == null || channels == null || channels <= 0) return false
    val direct =
        profile.objects("DirectPlayProfiles").any {
            it.text("Type") == "Video" && codec in it.text("AudioCodec").orEmpty().split(',')
        }
    val codecProfiles =
        profile.objects("CodecProfiles").filter {
            it.text("Type") == "Audio" && codec in it.text("Codec").orEmpty().split(',')
        }
    return direct && codecProfiles.isNotEmpty() && codecProfiles.all { supportsChannels(it, channels) }
}

private fun supportsChannels(
    profile: JsonObject,
    channels: Int,
): Boolean {
    val conditions = profile.objects("Conditions")
    return conditions.isNotEmpty() &&
        conditions.all {
            it.text("Property") == "AudioChannels" &&
                it.text("Condition") == "LessThanEqual" &&
                it.text("Value")?.toIntOrNull()?.let { maximum -> channels <= maximum } == true
        }
}

private fun JsonObject.objects(key: String): List<JsonObject> =
    (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.content
