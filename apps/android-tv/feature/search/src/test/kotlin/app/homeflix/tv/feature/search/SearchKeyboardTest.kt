package app.homeflix.tv.feature.search

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchKeyboardTest {
    @Test
    fun `should consume back only while keyboard is open`() {
        val keyboard = SearchKeyboard()
        keyboard.show()

        assertTrue(keyboard.intercept(Key.Back, KeyEventType.KeyDown))
        assertFalse(keyboard.intercept(Key.Back, KeyEventType.KeyDown))
        assertFalse(keyboard.intercept(Key.DirectionCenter, KeyEventType.KeyDown))
        assertTrue(keyboard.intercept(Key.Back, KeyEventType.KeyDown))
    }
}
