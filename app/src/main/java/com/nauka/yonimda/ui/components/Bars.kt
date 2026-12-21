package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

enum class TopBarStyle {
    /** Blue header with rounded bottom corners (Toifa, Restoran, Kinoteatr, Profil…). */
    Blue,
    /** White bar with a bottom border (Qidiruv, forms). */
    White,
}

/**
 * Blue container with 24dp bottom corners that extends under the status bar. Used by
 * [YonimdaTopBar] and by screens with custom headers (Home, Saved, Profile).
 * Pair it with `StatusBarIcons(darkIcons = false)` on the screen.
 */
@Composable
fun YonimdaHeader(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Header)
            .background(YonimdaColors.Primary)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Screen top bar: back arrow, title (26sp ExtraBold) + optional subtitle, trailing [actions]
 * (use [HeaderActionButton] on the blue style). Handles the status-bar inset itself.
 */
@Composable
fun YonimdaTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    style: TopBarStyle = TopBarStyle.Blue,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val blue = style == TopBarStyle.Blue
    val fg = if (blue) Color.White else YonimdaColors.Ink
    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.ui_back),
                        tint = fg,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = YonimdaText.ScreenTitle,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = YonimdaText.Secondary,
                        color = if (blue) YonimdaColors.PrimarySoft2 else YonimdaColors.Text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
    if (blue) {
        YonimdaHeader(modifier, contentPadding = PaddingValues(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) { row() }
    } else {
        Column(modifier.fillMaxWidth().background(YonimdaColors.Surface)) {
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
            ) { row() }
            HorizontalDivider(color = YonimdaColors.Border)
        }
    }
}

/** 48dp square button: white with primary icon (on blue headers) — e.g. the map button. */
@Composable
fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = YonimdaColors.Surface,
    contentColor: Color = YonimdaColors.Primary,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(YonimdaShape.Large)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
    }
}

/**
 * Section heading with an optional link on the right: "Yaqin atrofda   Xaritada koʻrish ›".
 * 50dp tall, 20dp horizontal padding by default.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = YonimdaText.SectionTitle,
            color = YonimdaColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (action != null) {
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(YonimdaShape.Small)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(action, style = YonimdaText.Label, color = YonimdaColors.Primary)
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
                    tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Uppercase small section label above grouped lists ("SOZLAMALAR", "TOIFALAR", "MOʻLJAL"). */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = YonimdaColors.Text3,
) {
    Text(
        text.uppercase(),
        style = YonimdaText.Overline,
        color = color,
        modifier = modifier
            .padding(top = 16.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/**
 * Underlined equal-width tabs ("Umumiy | Menyu | Sharhlar"). 48dp tall, 3dp primary indicator,
 * 1dp divider under the whole row.
 */
@Composable
fun SegmentedTabs(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .drawBehind {
                val h = 1.dp.toPx()
                drawLine(YonimdaColors.Border2, Offset(0f, size.height - h / 2), Offset(size.width, size.height - h / 2), h)
            }
            .selectableGroup(),
    ) {
        tabs.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .height(48.dp)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(index) })
                    .drawBehind {
                        if (isSelected) {
                            val h = 3.dp.toPx()
                            drawRect(YonimdaColors.Primary, Offset(0f, size.height - h), Size(size.width, h))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = YonimdaText.Label.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold),
                    color = if (isSelected) YonimdaColors.Ink else YonimdaColors.Text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** One bottom navigation destination. */
@Immutable
data class BottomItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/**
 * App bottom bar: white, 1dp top border, selected item = 56×30 primary pill with a white icon
 * and a bold primary label. Adds the navigation-bar inset below itself.
 */
@Composable
fun YonimdaBottomBar(
    items: List<BottomItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().background(YonimdaColors.Surface)) {
        HorizontalDivider(color = YonimdaColors.Border)
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .selectableGroup(),
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selected
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        Modifier
                            .size(width = 56.dp, height = 30.dp)
                            .background(if (isSelected) YonimdaColors.Primary else Color.Transparent, RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isSelected) item.selectedIcon else item.icon,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else YonimdaColors.Text2,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        item.label,
                        style = YonimdaText.NavLabel.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold),
                        color = if (isSelected) YonimdaColors.Primary else YonimdaColors.Text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Default bottom items (labels from strings_ui.xml) — handy for previews. */
@Composable
fun defaultBottomItems(): List<BottomItem> = listOf(
    BottomItem(stringResource(R.string.ui_nav_home), Icons.Outlined.Home, Icons.Filled.Home),
    BottomItem(stringResource(R.string.ui_nav_map), Icons.Outlined.Map, Icons.Filled.Map),
    BottomItem(stringResource(R.string.ui_nav_saved), Icons.Outlined.BookmarkBorder, Icons.Filled.Bookmark),
    BottomItem(stringResource(R.string.ui_nav_profile), Icons.Outlined.Person, Icons.Filled.Person),
)

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8, widthDp = 390)
@Composable
private fun BarsPreview() {
    YonimdaTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            YonimdaTopBar(
                title = "Kafe", subtitle = "24 ta joy", onBack = {},
                actions = { HeaderActionButton(Icons.Outlined.Map, stringResource(R.string.ui_show_on_map), {}) },
            )
            YonimdaTopBar(title = "Qidiruv", onBack = {}, style = TopBarStyle.White)
            SectionHeader("Yaqin atrofda", action = "Xaritada koʻrish")
            SectionLabel("Sozlamalar", Modifier.padding(horizontal = 20.dp))
            SegmentedTabs(listOf("Umumiy", "Menyu", "Sharhlar"), selected = 0, onSelect = {}, modifier = Modifier.padding(horizontal = 20.dp))
            YonimdaBottomBar(defaultBottomItems(), selected = 0, onSelect = {})
        }
    }
}
