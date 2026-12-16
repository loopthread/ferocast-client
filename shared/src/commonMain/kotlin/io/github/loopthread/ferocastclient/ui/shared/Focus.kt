package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Focus ring and scale used by TV/remote interactions. No-op visually for touch input.
 *
 * The ring sits on the component's bounds so it reads as a clean halo in the page gutter
 * rather than an inner border over artwork. Scroll containers that hold focusable items
 * provide a few dp of content padding so the 1dp outer half is never clipped. The default
 * scale is 1.0 so focus never shifts the layout or overlaps neighbouring cards.
 */
fun Modifier.focusHighlight(
    shape: Shape = RoundedCornerShape(percent = 50),
    scaleFactor: Float = 1f,
    borderWidth: Dp = 2.dp,
    onFocused: (() -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "focusHighlightProgress",
    )
    val focusColor = MaterialTheme.colorScheme.primary
    // The crisp line must contrast with filled primary buttons as well as dark cards.
    val ringColor = MaterialTheme.colorScheme.onSurface

    onFocusChanged {
        focused = it.isFocused
        if (it.isFocused) onFocused?.invoke()
    }
        .then(
            if (scaleFactor != 1f) {
                Modifier.graphicsLayer {
                    val scale = 1f + (scaleFactor - 1f) * progress
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        )
        .drawWithContent {
            if (progress > 0.01f && borderWidth > 0.dp) {
                val stroke = borderWidth.toPx()
                val outline = shape.createOutline(size, layoutDirection, this)
                val ring = Path().apply { addOutline(outline) }
                // Tint the focus shape *behind* the content. Transparent margins or
                // rows pick up the wash while opaque artwork stays untouched.
                drawPath(
                    path = ring,
                    color = focusColor.copy(alpha = 0.12f * progress),
                )
                drawContent()
                drawPath(
                    path = ring,
                    color = focusColor.copy(alpha = 0.20f * progress),
                    style = Stroke(width = stroke * 2.5f),
                )
                drawPath(
                    path = ring,
                    color = ringColor.copy(alpha = progress),
                    style = Stroke(width = stroke),
                )
            } else {
                drawContent()
            }
        }
}

/** Requests focus after layout, retrying once for asynchronously loaded content. */
suspend fun FocusRequester.requestFocusWhenReady(): Boolean {
    withFrameNanos { }
    if (runCatching { requestFocus() }.getOrDefault(false)) return true
    delay(64)
    return runCatching { requestFocus() }.getOrDefault(false)
}

/**
 * Scrolls [index] into view when focus moves to it, keeping the poster caption (the
 * bottom of the card) visible. Cards that are taller than the grid viewport are
 * bottom-aligned instead of top-aligned, so the focused title never sits below the edge.
 */
suspend fun LazyGridState.scrollFocusedItemIntoView(index: Int) {
    val gridInfo = layoutInfo
    val item = gridInfo.visibleItemsInfo.firstOrNull { it.index == index }
    val viewportHeight = gridInfo.viewportEndOffset - gridInfo.viewportStartOffset
    val itemHeight = item?.size?.height
        ?: gridInfo.visibleItemsInfo.firstOrNull()?.size?.height
        ?: 0
    val bottomAlignOffset = (itemHeight - viewportHeight).coerceAtLeast(0)
    if (
        item == null ||
        item.offset.y < gridInfo.viewportStartOffset ||
        item.offset.y + item.size.height > gridInfo.viewportEndOffset
    ) {
        scrollToItem(index, bottomAlignOffset)
    }
}

/** Lets a focused child action consume Center/Enter before a parent text field starts editing. */
fun Modifier.onCenterActivate(onActivate: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && event.key.isActivationKey()) {
        onActivate()
        true
    } else {
        false
    }
}

private fun Key.isActivationKey(): Boolean =
    this == Key.Enter || this == Key.NumPadEnter || this == Key.DirectionCenter

/**
 * TV text fields stay read-only until Centre/Enter is pressed, preventing D-pad
 * Up/Down from being captured by the IME while moving between form fields.
 */
fun Modifier.editOnCenter(editing: MutableState<Boolean>): Modifier = composed {
    val keyboardController = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(editing.value) {
        if (editing.value) keyboardController?.show() else keyboardController?.hide()
    }
    onFocusChanged {
        focused = it.isFocused
        if (!focused) editing.value = false
    }
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) {
                false
            } else if (!editing.value && focused && event.key.isActivationKey()) {
                editing.value = true
                true
            } else if (editing.value && (event.key == Key.Back || event.key == Key.Escape)) {
                editing.value = false
                true
            } else {
                false
            }
        }
}

/** Moves focus instead of letting a single-line TV text field consume Up/Down. */
fun Modifier.moveFocusOnVerticalKeys(focusManager: FocusManager): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) {
        false
    } else {
        when (event.key) {
            Key.DirectionUp -> {
                focusManager.moveFocus(FocusDirection.Up)
                true
            }
            Key.DirectionDown -> {
                focusManager.moveFocus(FocusDirection.Down)
                true
            }
            else -> false
        }
    }
}
