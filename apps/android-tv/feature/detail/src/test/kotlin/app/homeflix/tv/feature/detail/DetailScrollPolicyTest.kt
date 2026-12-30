package app.homeflix.tv.feature.detail

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class DetailScrollPolicyTest {
    @ParameterizedTest
    @ValueSource(floats = [100f, 400f, 700f])
    fun `should hold within margins`(offset: Float) {
        val distance =
            DetailScrollPolicy.scrollDistance(offset = offset, size = 200f, containerSize = 1000f, edgeMargin = 100f)

        assertEquals(0f, distance)
    }

    @Test
    fun `should scroll beyond bottom margin`() {
        val distance =
            DetailScrollPolicy.scrollDistance(offset = 750f, size = 200f, containerSize = 1000f, edgeMargin = 100f)

        assertEquals(450f, distance)
    }

    @Test
    fun `should scroll beyond top margin`() {
        val distance =
            DetailScrollPolicy.scrollDistance(offset = 50f, size = 200f, containerSize = 1000f, edgeMargin = 100f)

        assertEquals(-250f, distance)
    }
}
