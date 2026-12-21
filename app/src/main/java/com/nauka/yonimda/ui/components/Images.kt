package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

enum class PlaceholderStyle {
    /** Diagonal light-blue stripes with a grey icon (posters, venue hero photo). */
    Striped,
    /** Flat primary-soft background with a primary icon (venue card thumbnail). */
    Tinted,
}

/**
 * Box shown instead of a photo (most demo venues have no photos).
 * @param label optional caption under the icon ("Maskan rasmi").
 * @param stripeWidth width of one stripe (8dp small tiles, 14dp hero).
 */
@Composable
fun PhotoPlaceholder(
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Image,
    label: String? = null,
    style: PlaceholderStyle = PlaceholderStyle.Striped,
    iconSize: Dp = if (style == PlaceholderStyle.Tinted) 26.dp else 20.dp,
    stripeWidth: Dp = 8.dp,
    shape: Shape = RectangleShape,
) {
    val cd = stringResource(R.string.ui_photo_placeholder)
    val bg = when (style) {
        PlaceholderStyle.Striped -> Modifier.background(YonimdaColors.PlaceholderStripeB).drawBehind {
            // CSS repeating-linear-gradient(135deg, A 0 w, B w 2w): "/" stripes, period 2w measured
            // perpendicular to the stripes, i.e. 2w·√2 along the x axis.
            val w = stripeWidth.toPx()
            val step = 2f * w * 1.4142f
            var x = 0f
            while (x < size.width + size.height + step) {
                drawLine(
                    color = YonimdaColors.PlaceholderStripeA,
                    start = Offset(x, 0f),
                    end = Offset(x - size.height, size.height),
                    strokeWidth = w,
                )
                x += step
            }
        }
        PlaceholderStyle.Tinted -> Modifier.background(YonimdaColors.PrimarySoft)
    }
    val tint = if (style == PlaceholderStyle.Tinted) YonimdaColors.Primary else YonimdaColors.Text2
    Box(
        modifier = modifier
            .clip(shape)
            .clipToBounds()
            .then(bg)
            .semantics { if (label == null && style == PlaceholderStyle.Striped) contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
            if (label != null) Text(label, style = YonimdaText.Secondary.copy(fontWeight = FontWeight.SemiBold), color = tint)
        }
    }
}

/**
 * Coil 3 image with [placeholder] shown while loading, on error, and when [url] is null.
 */
@Composable
fun NetworkImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    shape: Shape = RectangleShape,
    placeholder: @Composable () -> Unit = { PhotoPlaceholder(Modifier.fillMaxSize()) },
) {
    Box(modifier.clip(shape)) {
        if (url.isNullOrBlank()) {
            placeholder()
        } else {
            var showPlaceholder by remember(url) { mutableStateOf(true) }
            if (showPlaceholder) placeholder()
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onState = { showPlaceholder = it !is AsyncImagePainter.State.Success },
            )
        }
    }
}

/** 60dp venue thumbnail: photo if available, else tinted tile with the category icon. */
@Composable
fun VenueThumb(
    photoUrl: String?,
    categoryIconName: String?,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
) {
    NetworkImage(
        url = photoUrl,
        modifier = modifier.size(size),
        shape = YonimdaShape.Medium,
        placeholder = {
            PhotoPlaceholder(
                Modifier.fillMaxSize(),
                icon = categoryIcon(categoryIconName),
                style = PlaceholderStyle.Tinted,
            )
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun ImagesPreview() {
    YonimdaTheme {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoPlaceholder(Modifier.size(50.dp, 66.dp), shape = YonimdaShape.Small)
            PhotoPlaceholder(Modifier.size(160.dp, 100.dp), label = "Maskan rasmi", stripeWidth = 14.dp, iconSize = 28.dp)
            VenueThumb(null, "local_cafe")
        }
    }
}
