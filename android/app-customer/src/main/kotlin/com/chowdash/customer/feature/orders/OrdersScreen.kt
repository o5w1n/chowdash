package com.chowdash.customer.feature.orders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.formatPesewas

@Composable
fun OrdersScreen(
    viewModel: OrdersViewModel,
    onNavigateToAuth: () -> Unit,
    onOpenOrderTracking: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ChowDashColors.CreamBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Your Orders",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                if (uiState.isAuthenticated) {
                    IconButton(
                        onClick = viewModel::refresh,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh orders",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                }
            }

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                    }
                }

                !uiState.isAuthenticated -> {
                    SignedOutOrdersCard(onSignIn = onNavigateToAuth)
                }

                else -> {
                    OrdersTabToggle(
                        selectedTab = uiState.selectedTab,
                        activeCount = uiState.activeOrders.size,
                        pastCount = uiState.pastOrders.size,
                        onSelectTab = viewModel::selectTab,
                    )

                    if (!uiState.errorMessage.isNullOrBlank()) {
                        ChowDashErrorBanner(
                            message = uiState.errorMessage!!,
                            onRetry = viewModel::refresh,
                        )
                    }

                    val displayedOrders = when (uiState.selectedTab) {
                        OrdersTab.ACTIVE -> uiState.activeOrders
                        OrdersTab.PAST -> uiState.pastOrders
                    }

                    if (displayedOrders.isEmpty()) {
                        EmptyOrdersCard(tab = uiState.selectedTab)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            items(
                                items = displayedOrders,
                                key = { it.order.id },
                            ) { summary ->
                                OrderHistoryCard(
                                    summary = summary,
                                    onClick = { onOpenOrderTracking(summary.order.id) },
                                    onRateClick = { viewModel.openReviewSheet(summary) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.reviewTarget?.let { target ->
        ReviewSheet(
            vendorName = target.vendorName,
            orderCode = target.order.orderCode,
            isSubmitting = uiState.isSubmittingReview,
            errorMessage = uiState.reviewErrorMessage,
            onDismiss = viewModel::dismissReviewSheet,
            onSubmit = viewModel::submitReview,
        )
    }
}

@Composable
private fun OrdersTabToggle(
    selectedTab: OrdersTab,
    activeCount: Int,
    pastCount: Int,
    onSelectTab: (OrdersTab) -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Pill,
        color = ChowDashColors.CreamSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TabSegmentButton(
                label = "Active ($activeCount)",
                selected = selectedTab == OrdersTab.ACTIVE,
                onClick = { onSelectTab(OrdersTab.ACTIVE) },
                modifier = Modifier.weight(1f),
            )
            TabSegmentButton(
                label = "Past ($pastCount)",
                selected = selectedTab == OrdersTab.PAST,
                onClick = { onSelectTab(OrdersTab.PAST) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TabSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = ChowDashShapeTokens.Pill,
        color = if (selected) ChowDashColors.CardSurface else ChowDashColors.CreamSurfaceVariant,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ChowDashColors.EspressoInk else ChowDashColors.MutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OrderHistoryCard(
    summary: CustomerOrderSummary,
    onClick: () -> Unit,
    onRateClick: () -> Unit,
) {
    val order = summary.order
    val (statusLabel, badgeBg, badgeInk) = orderStatusBadgeStyle(order.status)

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.vendorName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = order.orderCode,
                        style = MaterialTheme.typography.labelMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
                StatusPillBadge(
                    text = statusLabel,
                    containerColor = badgeBg,
                    contentColor = badgeInk,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val modeLabel = if (order.fulfillmentMode == FulfillmentMode.PICKUP) {
                    "Campus Pickup"
                } else {
                    order.deliveryLocationName ?: "Campus Delivery"
                }
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatPesewas(order.totalPesewas),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
            }

            if (summary.isRateable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = onRateClick,
                        shape = ChowDashShapeTokens.Pill,
                        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary),
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = ChowDashColors.EmberPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = "Rate",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EmberPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedOutOrdersCard(onSignIn: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = "Sign in to view your orders",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = "Track live campus deliveries, chat with your rider, and rate past meals.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
                ChowDashPrimaryButton(
                    text = "Sign in",
                    onClick = onSignIn,
                )
            }
        }
    }
}

@Composable
private fun EmptyOrdersCard(tab: OrdersTab) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = ChowDashColors.MutedInk,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = if (tab == OrdersTab.ACTIVE) "No active orders" else "No past orders yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = if (tab == OrdersTab.ACTIVE) {
                        "Place an order from Home or Browse to track it live here."
                    } else {
                        "Completed and cancelled orders will appear here."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            }
        }
    }
}

private fun orderStatusBadgeStyle(status: OrderStatus) = when (status) {
    OrderStatus.DELIVERED -> Triple(
        "Delivered",
        ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
        ChowDashColors.SuccessGreen,
    )
    OrderStatus.CANCELLED -> Triple(
        "Cancelled",
        ChowDashColors.ErrorRed.copy(alpha = 0.12f),
        ChowDashColors.ErrorRed,
    )
    OrderStatus.PAYMENT_FAILED -> Triple(
        "Payment failed",
        ChowDashColors.ErrorRed.copy(alpha = 0.12f),
        ChowDashColors.ErrorRed,
    )
    OrderStatus.PENDING_PAYMENT -> Triple(
        "Pending payment",
        ChowDashColors.AmberBadgeBg,
        ChowDashColors.EspressoInk,
    )
    OrderStatus.PLACED -> Triple(
        "Placed",
        ChowDashColors.AmberBadgeBg,
        ChowDashColors.EspressoInk,
    )
    OrderStatus.ACCEPTED -> Triple(
        "Accepted",
        ChowDashColors.AmberBadgeBg,
        ChowDashColors.EspressoInk,
    )
    OrderStatus.PREPARING -> Triple(
        "Preparing",
        ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
        ChowDashColors.EmberDark,
    )
    OrderStatus.READY_FOR_PICKUP -> Triple(
        "Ready",
        ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
        ChowDashColors.EmberDark,
    )
    OrderStatus.PICKED_UP -> Triple(
        "On the way",
        ChowDashColors.EmberPrimary.copy(alpha = 0.16f),
        ChowDashColors.EmberDark,
    )
}
