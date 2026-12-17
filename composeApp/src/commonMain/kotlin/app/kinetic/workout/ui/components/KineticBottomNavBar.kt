package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Home
import com.composables.icons.materialsymbols.outlined.Fitness_center
import com.composables.icons.materialsymbols.outlined.Bar_chart
import com.composables.icons.materialsymbols.outlined.Settings
import com.composables.icons.materialsymbols.outlinedfilled.Home
import com.composables.icons.materialsymbols.outlinedfilled.Fitness_center
import com.composables.icons.materialsymbols.outlinedfilled.Bar_chart
import com.composables.icons.materialsymbols.outlinedfilled.Settings
import org.jetbrains.compose.resources.stringResource
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.nav_home
import kinetic.composeapp.generated.resources.nav_workout
import kinetic.composeapp.generated.resources.nav_settings
import kinetic.composeapp.generated.resources.nav_data

enum class BottomNavScreen(val route: String) {
    HOME("home"),
    WORKOUT("workout"),
    DATA("data"),
    SETTINGS("settings")
}

private data class NavItem(
    val screen: BottomNavScreen,
    val labelRes: org.jetbrains.compose.resources.StringResource,
    val defaultIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val activeIcon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val navItems = listOf(
    NavItem(
        screen = BottomNavScreen.HOME,
        labelRes = Res.string.nav_home,
        defaultIcon = MaterialSymbols.Outlined.Home,
        activeIcon = MaterialSymbols.OutlinedFilled.Home
    ),
    NavItem(
        screen = BottomNavScreen.WORKOUT,
        labelRes = Res.string.nav_workout,
        defaultIcon = MaterialSymbols.Outlined.Fitness_center,
        activeIcon = MaterialSymbols.OutlinedFilled.Fitness_center
    ),
    NavItem(
        screen = BottomNavScreen.DATA,
        labelRes = Res.string.nav_data,
        defaultIcon = MaterialSymbols.Outlined.Bar_chart,
        activeIcon = MaterialSymbols.OutlinedFilled.Bar_chart
    ),
    NavItem(
        screen = BottomNavScreen.SETTINGS,
        labelRes = Res.string.nav_settings,
        defaultIcon = MaterialSymbols.Outlined.Settings,
        activeIcon = MaterialSymbols.OutlinedFilled.Settings
    ),
)

@Composable
fun KineticBottomNavBar(
    currentRoute: String?,
    onNavigate: (BottomNavScreen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = navItems.map { stringResource(it.labelRes) }
    val labelStyle = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widestLabel = labels.maxOf { label ->
        textMeasurer.measure(text = label, style = labelStyle, softWrap = false, maxLines = 1).size.width
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(NavigationBarDefaults.windowInsets),
    ) {
        // Material's four equal cells have three 8dp gaps. Leave 8dp beside each label.
        val cellWidth = (maxWidth - 8.dp * (navItems.size - 1)) / navItems.size
        val labelFits = with(density) { widestLabel <= (cellWidth - 16.dp).toPx() }
        if (labelFits) {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
            ) {
                navItems.forEachIndexed { index, item ->
                    val selected = currentRoute == item.screen.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onNavigate(item.screen) },
                        icon = {
                            Icon(
                                imageVector = if (selected) item.activeIcon else item.defaultIcon,
                                contentDescription = null,
                            )
                        },
                        label = {
                            Text(
                                text = labels[index],
                                modifier = Modifier.fillMaxWidth(),
                                style = labelStyle,
                                textAlign = TextAlign.Center,
                                softWrap = false,
                                maxLines = 1,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSurface,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                navItems.chunked(2).forEachIndexed { rowIndex, items ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEachIndexed { columnIndex, item ->
                            val selected = currentRoute == item.screen.route
                            val ink = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                                    .selectable(selected = selected, role = Role.Tab) { onNavigate(item.screen) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (selected) item.activeIcon else item.defaultIcon,
                                    contentDescription = null,
                                    tint = ink,
                                    modifier = Modifier.size(24.dp),
                                )
                                Text(
                                    text = labels[rowIndex * 2 + columnIndex],
                                    modifier = Modifier.weight(1f),
                                    style = labelStyle,
                                    color = ink,
                                    softWrap = false,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
