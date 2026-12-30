package app.homeflix.tv.core.designsystem

import androidx.compose.ui.focus.FocusDirection
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TvNavEntryPolicyTest {
    @Test
    fun `should enter from left only`() {
        assertTrue(TvNavEntryPolicy.allowsEntry(FocusDirection.Left))
        assertTrue(TvNavEntryPolicy.allowsEntry(FocusDirection.Enter))
        assertFalse(TvNavEntryPolicy.allowsEntry(FocusDirection.Down))
        assertFalse(TvNavEntryPolicy.allowsEntry(FocusDirection.Up))
        assertFalse(TvNavEntryPolicy.allowsEntry(FocusDirection.Right))
    }
}
