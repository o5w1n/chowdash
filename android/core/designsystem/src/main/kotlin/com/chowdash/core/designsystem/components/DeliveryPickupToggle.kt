package com.chowdash.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode

@Composable
fun DeliveryPickupToggle(
    selected: FulfillmentMode,
    onSelect: (FulfillmentMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = ChowDashShapeTokens.Pill,
        color = ChowDashColors.CreamSurfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FulfillmentSegment(
                label = "Delivery",
                isSelected = selected == FulfillmentMode.DELIVERY,
                onClick = { onSelect(FulfillmentMode.DELIVERY) },
            )
            FulfillmentSegment(
                label = "Pickup",
                isSelected = selected == FulfillmentMode.PICKUP,
                onClick = { onSelect(FulfillmentMode.PICKUP) },
            )
        }
    }
}

@Composable
private fun FulfillmentSegment(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) ChowDashColors.EmberPrimary else Color.Transparent,
        label = "FulfillmentSegmentContainer",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) ChowDashColors.CardSurface else ChowDashColors.EspressoInk,
        label = "FulfillmentSegmentText",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
            .clip(ChowDashShapeTokens.Pill)
            .background(containerColor)
            .selectable(
                selected = isSelected,
                onClick = onClick,
                role = Role.Tab,
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}
