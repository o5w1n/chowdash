package com.chowdash.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.OrderStatus

fun stepperLabelsForMode(mode: FulfillmentMode): List<String> = when (mode) {
    FulfillmentMode.DELIVERY -> listOf("Placed", "Accepted", "Preparing", "On the way", "Delivered")
    FulfillmentMode.PICKUP -> listOf("Placed", "Accepted", "Preparing", "Ready", "Picked up")
}

fun activeStepIndexForMode(status: OrderStatus, mode: FulfillmentMode): Int = when (mode) {
    FulfillmentMode.DELIVERY -> status.toCustomerStepperIndex()
    FulfillmentMode.PICKUP -> when (status) {
        OrderStatus.PLACED -> 0
        OrderStatus.ACCEPTED -> 1
        OrderStatus.PREPARING -> 2
        OrderStatus.READY_FOR_PICKUP -> 3
        OrderStatus.PICKED_UP, OrderStatus.DELIVERED -> 4
        OrderStatus.PENDING_PAYMENT, OrderStatus.PAYMENT_FAILED, OrderStatus.CANCELLED -> -1
    }
}

@Composable
fun OrderStatusStepper(
    status: OrderStatus,
    fulfillmentMode: FulfillmentMode,
    modifier: Modifier = Modifier,
) {
    val labels = stepperLabelsForMode(fulfillmentMode)
    val activeIndex = activeStepIndexForMode(status, fulfillmentMode)
    val summaryDescription = if (activeIndex in labels.indices) {
        "Order status: ${labels[activeIndex]}, step ${activeIndex + 1} of ${labels.size}"
    } else {
        "Order status: ${status.wireValue.replace('_', ' ')}"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = summaryDescription
            },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (activeIndex == -1) {
            val (badgeText, containerColor, contentColor) = when (status) {
                OrderStatus.CANCELLED -> Triple(
                    "Order cancelled",
                    ChowDashColors.ErrorRed.copy(alpha = 0.12f),
                    ChowDashColors.ErrorRed,
                )
                OrderStatus.PAYMENT_FAILED -> Triple(
                    "Payment failed",
                    ChowDashColors.ErrorRed.copy(alpha = 0.12f),
                    ChowDashColors.ErrorRed,
                )
                else -> Triple(
                    "Awaiting payment confirmation",
                    ChowDashColors.AmberBadgeBg,
                    ChowDashColors.EspressoInk,
                )
            }
            StatusPillBadge(
                text = badgeText,
                containerColor = containerColor,
                contentColor = contentColor,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, _ ->
                val isCompleted = activeIndex >= 0 && index < activeIndex
                val isCurrent = index == activeIndex
                val isTerminalComplete = isCurrent && index == labels.lastIndex

                StepNode(
                    isCompleted = isCompleted,
                    isCurrent = isCurrent,
                    isTerminalComplete = isTerminalComplete,
                )

                if (index < labels.lastIndex) {
                    val connectorActive = activeIndex >= 0 && index < activeIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .padding(horizontal = 2.dp)
                            .background(
                                color = if (connectorActive) {
                                    ChowDashColors.EmberPrimary
                                } else {
                                    ChowDashColors.CreamSurfaceVariant
                                },
                                shape = CircleShape,
                            ),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEachIndexed { index, label ->
                val isReached = activeIndex >= 0 && index <= activeIndex
                val isCurrent = index == activeIndex
                Text(
                    text = label,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isReached) ChowDashColors.EspressoInk else ChowDashColors.MutedInk,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StepNode(
    isCompleted: Boolean,
    isCurrent: Boolean,
    isTerminalComplete: Boolean,
) {
    val nodeSize = 24.dp
    when {
        isTerminalComplete -> {
            Box(
                modifier = Modifier
                    .size(nodeSize)
                    .clip(CircleShape)
                    .background(ChowDashColors.SuccessGreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = ChowDashColors.CardSurface,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        isCompleted -> {
            Box(
                modifier = Modifier
                    .size(nodeSize)
                    .clip(CircleShape)
                    .background(ChowDashColors.EmberPrimary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = ChowDashColors.CardSurface,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        isCurrent -> {
            Box(
                modifier = Modifier
                    .size(nodeSize)
                    .clip(CircleShape)
                    .background(ChowDashColors.EmberPrimary.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Spacer(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(ChowDashColors.EmberPrimary),
                )
            }
        }
        else -> {
            Box(
                modifier = Modifier
                    .size(nodeSize)
                    .clip(CircleShape)
                    .background(ChowDashColors.CreamBackground)
                    .border(2.dp, ChowDashColors.CreamSurfaceVariant, CircleShape),
            )
        }
    }
}
