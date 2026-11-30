package com.chowdash.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object ChowDashShapeTokens {
    val Pill = RoundedCornerShape(50)
    val Card = RoundedCornerShape(16.dp)
    val BottomSheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

val ChowDashShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = ChowDashShapeTokens.Pill,
    medium = ChowDashShapeTokens.Card,
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(24.dp),
)
