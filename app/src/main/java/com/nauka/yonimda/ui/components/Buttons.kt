package com.nauka.yonimda.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

private val ButtonPadding = PaddingValues(horizontal = 16.dp)

/** Filled primary button (48dp, radius 14, bold 16sp) — "Yoʻnalish", "Kirish". */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = YonimdaColors.Primary,
    contentColor: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled && !loading,
        shape = YonimdaShape.Large,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (pressed && containerColor == YonimdaColors.Primary) YonimdaColors.PrimaryPressed else containerColor,
            contentColor = contentColor,
            disabledContainerColor = YonimdaColors.Border,
            disabledContentColor = YonimdaColors.Text3,
        ),
        contentPadding = ButtonPadding,
        interactionSource = interaction,
    ) {
        ButtonContent(text, icon, loading, contentColor)
    }
}

/** Outlined button (white, 2dp primary border, primary text) — "Qoʻngʻiroq". */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled && !loading,
        shape = YonimdaShape.Large,
        border = BorderStroke(2.dp, if (enabled) YonimdaColors.Primary else YonimdaColors.Border),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = YonimdaColors.Surface,
            contentColor = YonimdaColors.Primary,
            disabledContainerColor = YonimdaColors.Surface,
            disabledContentColor = YonimdaColors.Text3,
        ),
        contentPadding = ButtonPadding,
    ) {
        ButtonContent(text, icon, loading, YonimdaColors.Primary)
    }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?, loading: Boolean, color: Color) {
    if (loading) {
        CircularProgressIndicator(Modifier.size(20.dp), color = color, strokeWidth = 2.dp)
        return
    }
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = YonimdaText.Button, maxLines = 1)
}

/** 48dp square outlined icon button (e.g. Telegram next to "Qoʻngʻiroq"). */
@Composable
fun OutlinedIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = YonimdaShape.Large,
        border = BorderStroke(2.dp, YonimdaColors.Primary),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = YonimdaColors.Surface, contentColor = YonimdaColors.Primary),
        contentPadding = PaddingValues(0.dp),
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp))
    }
}

/**
 * White floating square icon button with a soft shadow, for use over photos/maps
 * (venue page back / share / save). 48dp touch target, 44dp visual.
 */
@Composable
fun FloatingIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = YonimdaColors.Ink,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .padding(2.dp)
            .size(44.dp)
            .shadow(6.dp, YonimdaShape.Medium, ambientColor = YonimdaColors.Shadow, spotColor = YonimdaColors.Shadow),
        shape = YonimdaShape.Medium,
        color = YonimdaColors.Surface,
        contentColor = tint,
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp))
        }
    }
}

@Preview(showBackground = true, widthDp = 390)
@Composable
private fun ButtonsPreview() {
    YonimdaTheme {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Yoʻnalish", {}, Modifier.weight(1.5f), icon = Icons.Outlined.Navigation)
                SecondaryButton("Qoʻngʻiroq", {}, Modifier.weight(1f), icon = Icons.Outlined.Call)
                OutlinedIconButton(Icons.AutoMirrored.Outlined.Send, "Telegram", {})
            }
            PrimaryButton("Kirish", {}, loading = true)
            SecondaryButton("Bekor qilish", {}, enabled = false)
            FloatingIconButton(Icons.Outlined.Call, "Call", {}, Modifier.padding(4.dp))
        }
    }
}

