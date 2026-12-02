package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.loopthread.ferocastclient.navigation.AppDestination

/** Width of the compact TV navigation rail. */
internal val TvRailWidth = 104.dp

/** A top-level navigation destination rendered in the TV rail. */
internal data class TopLevelItem(
    val destination: AppDestination,
    val label: String,
    val icon: ImageVector,
)

private val RailItemShape = RoundedCornerShape(14.dp)
private val RailBrandShape = RoundedCornerShape(12.dp)

/**
 * Compact, focus-first navigation rail for Android TV.
 *
 * Material's [androidx.compose.material3.NavigationRail] reserves a wide strip for a label
 * column and leaves an awkward gap between the icon and the rail edge on a 10-foot screen.
 * This rail keeps the labels but constrains each destination to a single rounded pill, so the
 * five destinations read as one tidy group and focus lands on a clearly bounded item.
 */
@Composable
internal fun TvNavigationRail(
    items: List<TopLevelItem>,
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    selectedFocusRequester: FocusRequester,
    onRailFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    username: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(TvRailWidth)
            .background(MaterialTheme.colorScheme.surface)
            // Spatial navigation otherwise picks whichever edge item is closest. Always enter
            // on the highlighted destination so the focus cue matches the visible selection.
            .focusProperties { onEnter = { selectedFocusRequester.requestFocus() } }
            .focusGroup()
            .onFocusChanged { onRailFocusChanged(it.hasFocus) },
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(top = 22.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RailBrand()
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.forEach { item ->
                    TvRailItem(
                        item = item,
                        selected = selected == item.destination,
                        onClick = { onSelect(item.destination) },
                        focusRequester = selectedFocusRequester,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            username?.takeIf { it.isNotBlank() }?.let { name ->
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(10.dp))
                RailUser(name)
            }
        }
        // A hairline separates the rail from content without a heavy Material scaffold edge.
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        )
    }
}

@Composable
private fun RailBrand() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RailBrandShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Ferocast,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                // Keep the icon's own brand gradients instead of applying a theme tint.
                tint = Color.Unspecified,
            )
        }
        Text(
            text = "Ferocast",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun TvRailItem(
    item: TopLevelItem,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val container by animateColorAsState(
        targetValue = when {
            focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "tvRailContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            focused || selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(150),
        label = "tvRailContent",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .then(if (selected) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
            }
            .focusHighlight(shape = RailItemShape, scaleFactor = 1.02f)
            .clip(RailItemShape)
            .background(container)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = contentColor,
            )
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RailUser(username: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Person,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = username,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
