package com.nauka.yonimda.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner radii from the designs: cards 14, chips/inputs 12, small tiles 10, badges 6. */
object YonimdaRadius {
    val Badge = 6.dp
    val Small = 10.dp
    val Medium = 12.dp
    val Large = 14.dp
    val Map = 16.dp
    val Header = 24.dp
}

object YonimdaShape {
    val Badge = RoundedCornerShape(YonimdaRadius.Badge)
    val Small = RoundedCornerShape(YonimdaRadius.Small)
    val Medium = RoundedCornerShape(YonimdaRadius.Medium)
    val Large = RoundedCornerShape(YonimdaRadius.Large)
    val Map = RoundedCornerShape(YonimdaRadius.Map)
    /** Blue screen header: rounded bottom corners only. */
    val Header = RoundedCornerShape(bottomStart = YonimdaRadius.Header, bottomEnd = YonimdaRadius.Header)
    /** Bottom sheet / venue content panel: rounded top corners only. */
    val Sheet = RoundedCornerShape(topStart = YonimdaRadius.Header, topEnd = YonimdaRadius.Header)
}

internal val YonimdaShapes = Shapes(
    extraSmall = YonimdaShape.Badge,
    small = YonimdaShape.Small,
    medium = YonimdaShape.Medium,
    large = YonimdaShape.Large,
    extraLarge = RoundedCornerShape(YonimdaRadius.Header),
)
