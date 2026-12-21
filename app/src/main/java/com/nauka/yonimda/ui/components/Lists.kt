package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

enum class IconWellStyle(val background: Color, val tint: Color) {
    /** Grey well, ink icon (settings rows, address/hours rows). */
    Neutral(YonimdaColors.Surface2, YonimdaColors.Ink),
    /** Blue well, white icon (primary actions, categories). */
    Primary(YonimdaColors.Primary, Color.White),
    /** Light-blue well, blue icon. */
    Soft(YonimdaColors.PrimarySoft, YonimdaColors.Primary),
    /** Yellow well, ink icon (student discounts). */
    Accent(YonimdaColors.Accent, YonimdaColors.Ink),
}

/** Rounded square holding an icon (36dp / radius 10 by default; 44dp / radius 12 for categories). */
@Composable
fun IconWell(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    style: IconWellStyle = IconWellStyle.Neutral,
    size: Dp = 36.dp,
) {
    Box(
        modifier
            .size(size)
            .background(style.background, if (size >= 44.dp) YonimdaShape.Medium else YonimdaShape.Small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = style.tint, modifier = Modifier.size(if (size >= 44.dp) 22.dp else 20.dp))
    }
}

/** White bordered card (radius 14) that stacks [ListRow]s; put [ListDivider] between rows. */
@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large),
        content = content,
    )
}

@Composable
fun ListDivider(modifier: Modifier = Modifier) = HorizontalDivider(modifier, color = YonimdaColors.Border2)

/**
 * Row inside a [ListGroup] (Profil settings, Qidiruv categories, venue info rows):
 * icon well · title (+ subtitle) · value · chevron. Clickable when [onClick] is set.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = null,
    iconStyle: IconWellStyle = IconWellStyle.Neutral,
    iconSize: Dp = 36.dp,
    subtitle: String? = null,
    value: String? = null,
    showChevron: Boolean = onClick != null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (iconSize >= 44.dp) 64.dp else 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconWell(icon, style = iconStyle, size = iconSize)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (subtitle != null && iconSize >= 44.dp) YonimdaText.CardTitle else YonimdaText.RowTitle,
                color = YonimdaColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!value.isNullOrBlank()) {
            Text(value, style = YonimdaText.Body, color = YonimdaColors.Text2, maxLines = 1)
        }
        trailing?.invoke()
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null,
                tint = YonimdaColors.Text3, modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8, widthDp = 390)
@Composable
private fun ListsPreview() {
    YonimdaTheme {
        Column(Modifier.padding(horizontal = 20.dp)) {
            SectionLabel("Sozlamalar")
            ListGroup {
                ListRow("Til", onClick = {}, icon = Icons.Outlined.Language, value = "Oʻzbekcha")
                ListDivider()
                ListRow("Maskan qoʻshish", onClick = {}, icon = Icons.Outlined.AddBusiness, iconStyle = IconWellStyle.Primary)
                ListDivider()
                ListRow("Talaba chegirmalari", onClick = {}, icon = Icons.Outlined.QrCode2, iconStyle = IconWellStyle.Accent, value = "QR-kod")
            }
            SectionLabel("Toifalar")
            ListGroup {
                ListRow("Kafe", onClick = {}, icon = categoryIcon("kafe"), iconStyle = IconWellStyle.Primary, iconSize = 44.dp, subtitle = "24 ta joy")
            }
        }
    }
}
