package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.loopthread.ferocastclient.data.model.MediaSearchResult
import kotlinx.coroutines.launch

@Composable
fun LoadingState(modifier: Modifier = Modifier, label: String = "Loading…") {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    retryFocusRequester: FocusRequester? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = AppIcons.Error,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.ifBlank { "Something went wrong. Please try again." },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(start = 0.dp, top = 8.dp, end = 12.dp, bottom = 0.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (retryFocusRequester != null) Modifier.focusRequester(retryFocusRequester) else Modifier)
                            .then(if (LocalPlatformUiConfig.current.isTv) Modifier.focusHighlight() else Modifier),
                    ) {
                        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
        action?.invoke()
    }
}

@Composable
fun SharedScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    backFocusRequester: FocusRequester? = null,
) {
    val isTv = LocalPlatformUiConfig.current.isTv
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp),
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .then(
                        if (isTv && backFocusRequester != null) {
                            Modifier.focusRequester(backFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .then(if (isTv) Modifier.focusHighlight(shape = CircleShape, scaleFactor = 1f) else Modifier),
            ) {
                Icon(AppIcons.Back, contentDescription = "Back")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        actions?.invoke()
    }
}

/** Poster artwork with a durable fallback while the authenticated image loads or if it fails. */
@Composable
fun MediaArtwork(
    imageUrl: String,
    modifier: Modifier = Modifier,
    mediaType: String = "movie",
    iconSize: Dp = 40.dp,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (mediaType.equals("tv", ignoreCase = true)) AppIcons.Tv else AppIcons.Movie,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (imageUrl.isNotBlank()) {
            AsyncImage(
                model = imageUrl,
                imageLoader = rememberAppImageLoader(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Every poster card is exactly this tall, regardless of title length or metadata. */
private val PosterCardHeight = 300.dp
private val TvPosterCaptionHeight = 84.dp
private val PosterCaptionHeight = 76.dp

@Composable
fun MediaPosterCard(
    item: MediaSearchResult,
    onClick: () -> Unit,
    onFocus: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    width: Dp = if (LocalPlatformUiConfig.current.isTv) 144.dp else 150.dp,
    fillWidth: Boolean = false,
) {
    val config = LocalPlatformUiConfig.current
    val shape = MaterialTheme.shapes.medium
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(width))
            .height(PosterCardHeight)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .then(
                if (config.isTv) {
                    Modifier
                        .focusHighlight(shape = shape, onFocused = onFocus)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                // On TV the focus ring is the indicator; a ripple focus layer would
                // tint the whole poster and double up the highlight.
                indication = if (config.isTv) null else LocalIndication.current,
                onClick = onClick,
            ),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = if (config.isTv) 3.dp else 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxSize()) {
            // The artwork takes the remaining space so cards stay the same height even
            // when grid cells are wider or narrower than the default card width.
            MediaArtwork(
                imageUrl = item.poster,
                mediaType = item.mediaType,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(shape),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (config.isTv) TvPosterCaptionHeight else PosterCaptionHeight)
                    .padding(if (config.isTv) 10.dp else 8.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.year.isNotBlank()) {
                        Text(
                            text = item.year,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (item.rating > 0) {
                        if (item.year.isNotBlank()) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.Star,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = item.rating.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Icon-only top-bar action, shared by the phone top bar and the rail screen header. */
@Composable
fun HeaderIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(
            if (LocalPlatformUiConfig.current.isTv) {
                Modifier.focusHighlight(shape = CircleShape, scaleFactor = 1f)
            } else {
                Modifier
            },
        ),
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

/**
 * TV-only supporting hint for read-only text fields. On TV a field stays read-only until
 * the remote's select (center/OK) key is pressed; this makes that discoverable.
 */
@Composable
fun tvEditSupportingText(editing: Boolean): (@Composable () -> Unit)? {
    if (!LocalPlatformUiConfig.current.isTv || editing) return null
    return {
        Text(
            text = "Select to edit",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** A poster row with left/right scroll arrows for pointer-driven (desktop) layouts. */
@Composable
fun MediaRow(
    title: String,
    items: List<MediaSearchResult>,
    onOpenDetail: (MediaSearchResult) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    focusItemId: Long? = null,
    onRowFocus: (() -> Unit)? = null,
    onPosterFocus: ((MediaSearchResult) -> Unit)? = null,
) {
    val config = LocalPlatformUiConfig.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // A restore target deep in the row is not composed yet; scroll it in first so the
    // caller's focus request can land.
    LaunchedEffect(focusItemId, items) {
        if (config.isTv && focusRequester != null && focusItemId != null) {
            val index = items.indexOfFirst { it.id == focusItemId }
            if (index > 0) listState.scrollToItem(index)
        }
    }
    val rowBringIntoViewRequester = remember { BringIntoViewRequester() }
    Column(
        modifier = modifier
            .then(if (config.isTv) Modifier.bringIntoViewRequester(rowBringIntoViewRequester) else Modifier)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (config.isDesktop) {
                val firstVisible = listState.firstVisibleItemIndex
                IconButton(
                    onClick = { scope.launch { listState.animateScrollToItem((firstVisible - 4).coerceAtLeast(0)) } },
                    enabled = firstVisible > 0,
                ) {
                    Icon(AppIcons.ChevronLeft, contentDescription = "Scroll $title left")
                }
                IconButton(
                    onClick = { scope.launch { listState.animateScrollToItem(firstVisible + 4) } },
                    enabled = firstVisible < items.lastIndex,
                ) {
                    Icon(AppIcons.ChevronRight, contentDescription = "Scroll $title right")
                }
            }
        }
        val fadeColor = MaterialTheme.colorScheme.background
        LazyRow(
            state = listState,
            // Fade the peek slice at the row's right edge so a clipped card melts into the
            // background instead of ending mid-artwork. Focused cards scroll clear of it.
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (config.isTv) {
                        Modifier.drawWithContent {
                            drawContent()
                            val fadeWidth = 40.dp.toPx()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, fadeColor),
                                    startX = size.width - fadeWidth,
                                    endX = size.width,
                                ),
                                topLeft = Offset(size.width - fadeWidth, 0f),
                                size = Size(fadeWidth, size.height),
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (config.isTv) 16.dp else 12.dp),
        ) {
            itemsIndexed(items, key = { _, item -> "${title}-${item.id}-${item.mediaType}" }) { index, item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onOpenDetail(item) },
                    onFocus = if (config.isTv) {
                        {
                            onPosterFocus?.invoke(item)
                            // A caller that owns the vertical list (TV Home) snaps it to
                            // this row instead of the minimal bring-into-view below, which
                            // would leave a sliver of the previous row at the top edge.
                            if (onRowFocus != null) {
                                onRowFocus.invoke()
                            } else {
                                scope.launch { rowBringIntoViewRequester.bringIntoView() }
                            }
                            scope.launch { listState.animateScrollToItem(index) }
                        }
                    } else {
                        null
                    },
                    modifier = if (focusRequester != null && item.id == focusItemId) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}
