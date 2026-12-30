package app.homeflix.tv.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.homeflix.tv.core.designsystem.HomeflixColors

@Composable
internal fun SearchHeader() {
    Text(
        text = "Search",
        color = HomeflixColors.OnBackground,
        fontSize = HEADER_FONT_SIZE,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
internal fun SelectionError() {
    Text(
        text = "Could not add this title. Try again.",
        color = HomeflixColors.Error,
        fontSize = ERROR_FONT_SIZE,
    )
}

@Composable
internal fun SelectionOverlay() {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.GlassBackground)
                .semantics { contentDescription = "Opening details" },
    )
}

private val HEADER_FONT_SIZE = 28.sp
private val ERROR_FONT_SIZE = 13.sp
