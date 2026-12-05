package io.github.loopthread.ferocastclient.ui.shared

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.loopthread.ferocastclient.navigation.AppDestination

/** Width of the desktop sidebar. */
internal val DesktopRailWidth = 216.dp

private val DesktopRailItemShape = RoundedCornerShape(12.dp)

/** Destinations that browse the catalogue; everything else is management. */
private val BrowseDestinations = setOf(
    AppDestination.Dashboard,
    AppDestination.TmdbSearch,
    AppDestination.MediaLibrary,
)

/**
 * Pointer-oriented sidebar for wide windows and tablets.
 *
 * Material's [androidx.compose.material3.NavigationRail] keeps a narrow icon column, which
 * looks cramped on a desktop window. This rail uses full-width rows with a visible label,
 * a brand header, and an account footer so the vertical space reads as deliberate.
 */
@Composable
internal fun DesktopNavigationRail(
    items: List<TopLevelItem>,
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
    username: String? = null,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(DesktopRailWidth)
            .background(MaterialTheme.colorScheme.surface)
            .onFocusChanged { onFocusChanged(it.hasFocus) },
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(top = 20.dp, bottom = 16.dp),
        ) {
            RailBrand()
            Spacer(Modifier.height(26.dp))
            val browseItems = items.filter { it.destination in BrowseDestinations }
            val manageItems = items.filterNot { it.destination in BrowseDestinations }
            RailSection(title = "BROWSE", items = browseItems, selected = selected, onSelect = onSelect)
            if (manageItems.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                RailSection(title = "MANAGE", items = manageItems, selected = selected, onSelect = onSelect)
            }
            Spacer(Modifier.weight(1f))
            username?.takeIf { it.isNotBlank() }?.let { name ->
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(12.dp))
                RailAccount(name)
            }
        }
        // A hairline separates the rail from content without a heavy scaffold edge.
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
private fun RailSection(
    title: String,
    items: List<TopLevelItem>,
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
) {
    if (items.isEmpty()) return
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(start = 24.dp, bottom = 8.dp),
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { item ->
            DesktopRailItem(
                item = item,
                selected = selected == item.destination,
                onClick = { onSelect(item.destination) },
            )
        }
    }
}

@Composable
private fun RailBrand() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Ferocast,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                // Keep the icon's own brand gradients instead of applying a theme tint.
                tint = Color.Unspecified,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "Ferocast",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Self-hosted streaming",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DesktopRailItem(
    item: TopLevelItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val container by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            hovered -> MaterialTheme.colorScheme.surfaceVariant
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "desktopRailContainer",
    )
    val content = when {
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        hovered -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(DesktopRailItemShape)
            .background(container)
            .hoverable(interactionSource)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = content,
        )
        Text(
            text = item.label,
            style = MaterialTheme.typography.titleSmall,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailAccount(username: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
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
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = username,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Signed in",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
