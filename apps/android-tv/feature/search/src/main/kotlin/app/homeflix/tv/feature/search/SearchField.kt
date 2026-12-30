package app.homeflix.tv.feature.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.HomeflixDimensions

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val keyboard = remember { SearchKeyboard() }
    keyboard.controller = LocalSoftwareKeyboardController.current

    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle =
            TextStyle(
                color = HomeflixColors.OnBackground,
                fontSize = FIELD_FONT_SIZE,
            ),
        cursorBrush = SolidColor(HomeflixColors.Focus),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
            KeyboardActions(
                onSearch = {
                    keyboard.hide()
                    onSearchAction()
                },
            ),
        decorationBox = { innerField ->
            SearchFieldFrame(showPlaceholder = query.isEmpty(), isFocused = isFocused, innerField = innerField)
        },
        modifier =
            modifier
                .onPreInterceptKeyBeforeSoftKeyboard(keyboard::intercept)
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    if (focusState.isFocused) keyboard.show() else keyboard.hide()
                }.semantics { contentDescription = "Search query" },
    )
}

private class SearchKeyboard {
    var controller: SoftwareKeyboardController? = null
    private var open = false

    fun show() {
        open = true
        controller?.show()
    }

    fun hide() {
        open = false
        controller?.hide()
    }

    fun intercept(event: KeyEvent): Boolean {
        if (event.key == Key.Back && open) {
            if (event.type == KeyEventType.KeyDown) hide()
            return true
        }
        if (event.key == Key.Enter || event.key == Key.DirectionCenter) {
            open = true
        }
        return false
    }
}

@Composable
private fun SearchFieldFrame(
    showPlaceholder: Boolean,
    isFocused: Boolean,
    innerField: @Composable () -> Unit,
) {
    val borderColor = if (isFocused) HomeflixColors.Focus else HomeflixColors.GlassBorder
    val iconColor = if (isFocused) HomeflixColors.OnBackground else HomeflixColors.Muted
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .size(width = FIELD_WIDTH, height = FIELD_HEIGHT)
                .background(HomeflixColors.GlassBackground, FieldShape)
                .border(HomeflixDimensions.FocusBorderWidth, borderColor, FieldShape)
                .padding(horizontal = FIELD_HORIZONTAL_PADDING),
    ) {
        Image(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            colorFilter = ColorFilter.tint(iconColor),
            modifier = Modifier.size(ICON_SIZE),
        )
        Spacer(Modifier.width(ICON_SPACING))
        Box(contentAlignment = Alignment.CenterStart) {
            if (showPlaceholder) {
                Text(
                    text = "Films, series, anime",
                    color = HomeflixColors.Muted,
                    fontSize = FIELD_FONT_SIZE,
                )
            }
            innerField()
        }
    }
}

private val FieldShape = RoundedCornerShape(10.dp)
private val FIELD_WIDTH = 520.dp
private val FIELD_HEIGHT = 52.dp
private val FIELD_HORIZONTAL_PADDING = 18.dp
private val ICON_SIZE = 22.dp
private val ICON_SPACING = 12.dp
private val FIELD_FONT_SIZE = 16.sp
