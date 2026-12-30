package app.homeflix.tv.core.designsystem

import androidx.compose.ui.focus.FocusDirection
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TvNavProfilePolicyTest {
    @Test
    fun `should enter from up only`() {
        assertTrue(TvNavProfilePolicy.allowsEntry(FocusDirection.Up))
        assertTrue(TvNavProfilePolicy.allowsEntry(FocusDirection.Enter))
        assertFalse(TvNavProfilePolicy.allowsEntry(FocusDirection.Down))
        assertFalse(TvNavProfilePolicy.allowsEntry(FocusDirection.Left))
        assertFalse(TvNavProfilePolicy.allowsEntry(FocusDirection.Right))
    }
}
