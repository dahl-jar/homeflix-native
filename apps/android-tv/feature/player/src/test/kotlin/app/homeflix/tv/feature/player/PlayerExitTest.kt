package app.homeflix.tv.feature.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerExitTest {
    @Test
    fun `should navigate once after shutdown`() =
        runTest {
            val stopped = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            val exit =
                PlayerExit(this) {
                    events.add("stop")
                    stopped.await()
                }

            exit.leave { events.add("back") }
            exit.leave { events.add("next") }
            testScheduler.runCurrent()
            assertEquals(listOf("stop"), events)
            stopped.complete(Unit)
            testScheduler.runCurrent()
            exit.leave { events.add("menu") }
            testScheduler.runCurrent()

            assertEquals(listOf("stop", "back"), events)
        }
}
