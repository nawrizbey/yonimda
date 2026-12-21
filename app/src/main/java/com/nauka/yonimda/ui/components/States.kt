package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

/** Centered spinner filling the available space. */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    val cd = stringResource(R.string.ui_loading)
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            color = YonimdaColors.Primary,
            trackColor = YonimdaColors.PrimarySoft,
            strokeWidth = 3.dp,
            modifier = Modifier.size(36.dp).semantics { contentDescription = cd },
        )
    }
}

/**
 * Text for an API error code: "network" → connection hint, anything else → generic message.
 * Feature screens may map their own codes first and fall back to this.
 */
@Composable
fun apiErrorText(code: String?): String = when (code) {
    "network" -> stringResource(R.string.ui_error_network)
    else -> stringResource(R.string.ui_error_generic)
}

/** Error with a retry button. [message] is shown under the title (use [apiErrorText]). */
@Composable
fun ErrorState(
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isNetwork: Boolean = false,
) {
    StateLayout(
        icon = if (isNetwork) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline,
        title = stringResource(R.string.ui_error_title),
        subtitle = message,
        modifier = modifier,
        iconTint = YonimdaColors.Closed,
        iconBackground = YonimdaColors.ClosedSoft,
    ) {
        PrimaryButton(stringResource(R.string.ui_retry), onRetry, icon = Icons.Rounded.Refresh)
    }
}

/** Empty list placeholder: soft icon well, title, optional subtitle and action button. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    StateLayout(icon, title, subtitle, modifier) {
        if (actionLabel != null && onAction != null) PrimaryButton(actionLabel, onAction)
    }
}

@Composable
private fun StateLayout(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    modifier: Modifier,
    iconTint: Color = YonimdaColors.Primary,
    iconBackground: Color = YonimdaColors.PrimarySoft,
    action: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Box(
                Modifier.size(64.dp).background(iconBackground, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(30.dp))
            }
            Text(title, style = YonimdaText.SectionTitle, color = YonimdaColors.Ink, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp))
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = YonimdaText.Body, color = YonimdaColors.Text2, textAlign = TextAlign.Center)
            }
            Box(Modifier.padding(top = 8.dp)) { action() }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8, widthDp = 390, heightDp = 300)
@Composable
private fun ErrorStatePreview() {
    YonimdaTheme { ErrorState(apiErrorText("network"), onRetry = {}, isNetwork = true) }
}

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8, widthDp = 390, heightDp = 300)
@Composable
private fun EmptyStatePreview() {
    YonimdaTheme {
        EmptyState(Icons.Outlined.BookmarkBorder, "Hali hech narsa saqlanmagan", "Yoqqan joylarni saqlab qoʻying")
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 160)
@Composable
private fun LoadingStatePreview() {
    YonimdaTheme { LoadingState() }
}
