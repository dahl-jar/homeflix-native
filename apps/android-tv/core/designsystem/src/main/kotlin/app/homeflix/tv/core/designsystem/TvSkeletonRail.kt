package app.homeflix.tv.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

@Composable
fun TvSkeletonRail(
    title: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.semantics { this.contentDescription = contentDescription }) {
        TvRailTitle(title)
        Spacer(Modifier.height(TvPosterRailStyle.TitleSpacing))
        Row(
            horizontalArrangement = Arrangement.spacedBy(TvPosterRailStyle.CardSpacing),
            modifier = Modifier.padding(TvPosterRailStyle.FocusGutter),
        ) {
            repeat(TvPosterRailStyle.SKELETON_CARDS) {
                TvSkeletonBlock(
                    modifier =
                        Modifier
                            .size(TvPosterRailStyle.CardWidth, TvPosterRailStyle.CardHeight)
                            .clip(RoundedCornerShape(HomeflixDimensions.CardCornerRadius)),
                )
            }
        }
    }
}
