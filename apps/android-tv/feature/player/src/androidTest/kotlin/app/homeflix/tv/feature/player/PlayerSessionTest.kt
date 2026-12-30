package app.homeflix.tv.feature.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.homeflix.tv.feature.player.controls.PlayerNotice
import app.homeflix.tv.feature.player.session.PlaybackNotice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSessionTest {
    @get:Rule
    val compose = createComposeRule(UnconfinedTestDispatcher())

    @Test
    fun shouldDismissAudioFailureAfterFourSeconds() {
        var notice by mutableStateOf<PlaybackNotice?>(PlaybackNotice.AUDIO_SWITCH_FAILED)
        compose.mainClock.autoAdvance = false
        compose.setContent { PlayerNotice(notice) { notice = null } }
        val message = compose.onNodeWithText("Could not switch the audio track")

        compose.mainClock.advanceTimeBy(3900)
        message.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(200)

        message.assertDoesNotExist()
        assertEquals(null, notice)
    }

    @Test
    fun shouldReplacePlaybackWhenHeadersChange() {
        val events = CopyOnWriteArrayList<String>()
        val gateway =
            object : PlayerGateway by StageEmittingGateway(emptyList()) {
                override suspend fun resolveAttempt(request: ResolveRequest): PlaybackInfoResult {
                    events.add("start")
                    try {
                        awaitCancellation()
                    } finally {
                        events.add("cancel")
                    }
                }
            }
        var headers by mutableStateOf(emptyMap<String, String>())
        compose.setContent {
            PlayerScreen(gateway, "https://example.test", headers, "user", "movie", {})
        }
        compose.waitUntil(10_000) { events.isNotEmpty() }

        compose.runOnIdle { headers = mapOf("Authorization" to "fixture") }

        compose.waitUntil(10_000) { events.size == 3 }
        assertEquals(listOf("start", "cancel", "start"), events.toList())
    }
}
