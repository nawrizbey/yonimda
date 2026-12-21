package com.nauka.yonimda.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Attractions
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Theaters
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

/**
 * Icon for a backend category icon name (`restaurant`, `local_cafe`, `theater_comedy`, `movie`,
 * `school`, `sports_esports`) or a category slug (`restoran`, `kafe`, `teatr`, `kinoteatr`,
 * `oquv-markazi`, `kongilochar`). Falls back to a place pin.
 * Icons follow the designs: cinema = film strip, entertainment = ferris wheel.
 */
fun categoryIcon(nameOrSlug: String?): ImageVector = when (nameOrSlug?.lowercase()) {
    "restaurant", "restoran" -> Icons.Outlined.Restaurant
    "local_cafe", "cafe", "kafe" -> Icons.Outlined.LocalCafe
    "theater_comedy", "theatre", "theater", "teatr" -> Icons.Outlined.TheaterComedy
    "movie", "cinema", "kinoteatr" -> Icons.Outlined.Theaters
    "school", "education", "oquv-markazi" -> Icons.Outlined.School
    "sports_esports", "entertainment", "kongilochar" -> Icons.Outlined.Attractions
    "esports", "games" -> Icons.Outlined.SportsEsports
    else -> Icons.Outlined.Place
}

/**
 * Rounded 44dp chip (filters/sort/category filter). Selected = filled primary, bold white text.
 * Touch target is padded to 48dp.
 * @param showCheckWhenSelected shows a check mark before the text when selected ("✓ Hozir ochiq").
 */
@Composable
fun CategoryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    showCheckWhenSelected: Boolean = false,
) {
    val bg = if (selected) YonimdaColors.Primary else YonimdaColors.Surface
    val border = if (selected) YonimdaColors.Primary else YonimdaColors.Border
    val fg = if (selected) Color.White else YonimdaColors.Ink
    val lead = if (selected && showCheckWhenSelected) Icons.Rounded.Check else leadingIcon
    Box(modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .clip(YonimdaShape.Medium)
                .background(bg)
                .border(BorderStroke(1.dp, border), YonimdaShape.Medium)
                .semantics { this.selected = selected }
                .clickable(role = Role.Checkbox, onClick = onClick)
                .padding(start = if (lead != null) 12.dp else 14.dp, end = if (trailingIcon != null) 12.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (lead != null) {
                Icon(
                    lead, contentDescription = null,
                    tint = if (selected) Color.White else YonimdaColors.Primary,
                    modifier = Modifier.size(if (lead == Icons.Rounded.Check) 16.dp else 18.dp),
                )
            }
            Text(
                text,
                style = YonimdaText.Label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
            )
            if (trailingIcon != null) {
                Icon(
                    trailingIcon, contentDescription = null,
                    tint = if (selected) Color.White else YonimdaColors.Text3,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** One chip of a [FilterChipRow]. [key] identifies it in `selectedKeys`. */
@Immutable
data class ChipItem(
    val key: String,
    val label: String,
    val leadingIcon: ImageVector? = null,
    val trailingIcon: ImageVector? = null,
    val showCheckWhenSelected: Boolean = false,
)

/** Horizontally scrolling chip row ("Masofa boʻyicha ▾ | ✓ Hozir ochiq | 1 km gacha"). */
@Composable
fun FilterChipRow(
    items: List<ChipItem>,
    selectedKeys: Set<String>,
    onClick: (ChipItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.key }) { item ->
            CategoryChip(
                text = item.label,
                selected = item.key in selectedKeys,
                onClick = { onClick(item) },
                leadingIcon = item.leadingIcon,
                trailingIcon = item.trailingIcon,
                showCheckWhenSelected = item.showCheckWhenSelected,
            )
        }
    }
}

/** Home category grid tile (72dp, icon well + condensed label). Use 3 per row with 8dp gaps. */
@Composable
fun CategoryTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = modifier
            .height(72.dp)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, if (pressed) YonimdaColors.Primary else YonimdaColors.Border, YonimdaShape.Large)
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .background(YonimdaColors.Primary, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(label, style = YonimdaText.TileLabel, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8)
@Composable
private fun ChipsPreview() {
    YonimdaTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            FilterChipRow(
                items = listOf(
                    ChipItem("sort", "Masofa boʻyicha", Icons.Rounded.SwapVert, Icons.Rounded.KeyboardArrowDown),
                    ChipItem("open", "Hozir ochiq", showCheckWhenSelected = true),
                    ChipItem("1km", "1 km gacha"),
                ),
                selectedKeys = setOf("open"),
                onClick = {},
            )
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryTile("Restoran", categoryIcon("restaurant"), {}, Modifier.weight(1f))
                CategoryTile("Kafe", categoryIcon("local_cafe"), {}, Modifier.weight(1f))
                CategoryTile("Oʻquv markazi", categoryIcon("school"), {}, Modifier.weight(1f))
            }
        }
    }
}
