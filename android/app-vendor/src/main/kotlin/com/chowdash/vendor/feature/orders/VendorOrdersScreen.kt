package com.chowdash.vendor.feature.orders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocalMall
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.VendorOrderTab
import com.chowdash.core.model.formatPesewas

internal val PRESET_KITCHEN_REASONS = listOf(
    "Item out of stock",
    "Kitchen closing",
    "Too busy right now",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorOrdersScreen(
    viewModel: VendorOrdersViewModel,
    onOrderClick: (Long) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var rejectTargetOrder by remember { mutableStateOf<Order?>(null) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh(silent = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        StoreStatusHeader(
            storeName = uiState.vendor.name,
            isOpen = uiState.isOpen,
            isSuspended = uiState.isSuspended,
            isTogglingOpen = uiState.isTogglingOpen,
            onToggleOpen = viewModel::toggleStoreOpen,
        )

        if (uiState.isSuspended) {
            SuspendedStoreBanner(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        OrderTabSelector(
            selectedTab = uiState.selectedTab,
            newCount = uiState.newOrders.size,
            activeCount = uiState.activeOrders.size,
            onSelectTab = viewModel::selectTab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )

        if (uiState.actionErrorMessage != null) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                ChowDashErrorBanner(
                    message = uiState.actionErrorMessage.orEmpty(),
                    onRetry = viewModel::dismissActionError,
                )
            }
        }

        val displayedOrders = when (uiState.selectedTab) {
            VendorOrderTab.NEW -> uiState.newOrders
            VendorOrderTab.ACTIVE -> uiState.activeOrders
            VendorOrderTab.HISTORY -> uiState.historyOrders
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh(silent = false) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                    }
                }

                uiState.errorMessage != null && displayedOrders.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ChowDashErrorBanner(
                            message = uiState.errorMessage.orEmpty(),
                            onRetry = { viewModel.refresh(silent = false) },
                        )
                    }
                }

                displayedOrders.isEmpty() -> {
                    EmptyOrdersState(tab = uiState.selectedTab)
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(items = displayedOrders, key = { it.id }) { order ->
                            VendorOrderQueueCard(
                                order = order,
                                isBusy = order.id in uiState.busyOrderIds,
                                onClick = { onOrderClick(order.id) },
                                onAccept = { viewModel.acceptOrder(order.id) },
                                onRejectClick = { rejectTargetOrder = order },
                                onAdvanceStatus = { nextStatus ->
                                    viewModel.advanceOrderStatus(order.id, nextStatus)
                                },
                            )
                        }
                        item { Spacer(modifier = Modifier.height(12.dp)) }
                    }
                }
            }
        }
    }

    rejectTargetOrder?.let { target ->
        OrderReasonDialog(
            title = "Reject Order #${target.orderCode}",
            confirmLabel = "Reject Order",
            onDismiss = { rejectTargetOrder = null },
            onConfirm = { reason ->
                rejectTargetOrder = null
                viewModel.rejectOrder(target.id, reason)
            },
        )
    }
}

@Composable
private fun StoreStatusHeader(
    storeName: String,
    isOpen: Boolean,
    isSuspended: Boolean,
    isTogglingOpen: Boolean,
    onToggleOpen: (Boolean) -> Unit,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.EmberPrimary.copy(alpha = 0.12f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Storefront,
                            contentDescription = null,
                            tint = ChowDashColors.EmberPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = storeName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            isSuspended -> "Suspended"
                            isOpen -> "Accepting orders"
                            else -> "Store closed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isSuspended -> ChowDashColors.ErrorRed
                            isOpen -> ChowDashColors.SuccessGreen
                            else -> ChowDashColors.MutedInk
                        },
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (isOpen && !isSuspended) "Open" else "Closed",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isOpen && !isSuspended) {
                        ChowDashColors.SuccessGreen
                    } else {
                        ChowDashColors.MutedInk
                    },
                )
                Switch(
                    checked = isOpen && !isSuspended,
                    onCheckedChange = onToggleOpen,
                    enabled = !isSuspended && !isTogglingOpen,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ChowDashColors.CardSurface,
                        checkedTrackColor = ChowDashColors.SuccessGreen,
                        uncheckedThumbColor = ChowDashColors.CardSurface,
                        uncheckedTrackColor = ChowDashColors.CreamSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun SuspendedStoreBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.ErrorRed.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = ChowDashColors.ErrorRed,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "Store suspended by admin — contact support to reactivate",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.ErrorRed,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrderTabSelector(
    selectedTab: VendorOrderTab,
    newCount: Int,
    activeCount: Int,
    onSelectTab: (VendorOrderTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        VendorOrderTab.NEW to if (newCount > 0) "New ($newCount)" else "New",
        VendorOrderTab.ACTIVE to if (activeCount > 0) "Active ($activeCount)" else "Active",
        VendorOrderTab.HISTORY to "History",
    )

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        tabs.forEachIndexed { index, (tab, label) ->
            SegmentedButton(
                selected = selectedTab == tab,
                onClick = { onSelectTab(tab) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = ChowDashColors.EmberPrimary,
                    activeContentColor = ChowDashColors.CardSurface,
                    inactiveContainerColor = ChowDashColors.CardSurface,
                    inactiveContentColor = ChowDashColors.EspressoInk,
                    activeBorderColor = ChowDashColors.EmberPrimary,
                    inactiveBorderColor = ChowDashColors.CreamSurfaceVariant,
                ),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VendorOrderQueueCard(
    order: Order,
    isBusy: Boolean,
    onClick: () -> Unit,
    onAccept: () -> Unit,
    onRejectClick: () -> Unit,
    onAdvanceStatus: (OrderStatus) -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (order.status == OrderStatus.PLACED) {
                ChowDashColors.EmberPrimary.copy(alpha = 0.40f)
            } else {
                ChowDashColors.CreamSurfaceVariant
            },
        ),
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
                Text(
                    text = "#${order.orderCode}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                OrderStatusBadge(status = order.status)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FulfillmentBadge(mode = order.fulfillmentMode)
                PaymentBadge(method = order.paymentMethod, status = order.paymentStatus)
            }

            if (order.fulfillmentMode == FulfillmentMode.DELIVERY && !order.deliveryLocationName.isNullOrBlank()) {
                Text(
                    text = "Drop-off: ${order.deliveryLocationName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Subtotal ${formatPesewas(order.subtotalPesewas)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = "Net ${formatPesewas(order.vendorNetPesewas)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberDark,
                    )
                }

                if (order.status == OrderStatus.CANCELLED && !order.cancelReason.isNullOrBlank()) {
                    Text(
                        text = order.cancelReason.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.ErrorRed,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }

            when (order.status) {
                OrderStatus.PLACED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRejectClick,
                            enabled = !isBusy,
                            shape = ChowDashShapeTokens.Pill,
                            border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ChowDashColors.ErrorRed,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = "Reject")
                        }

                        Button(
                            onClick = onAccept,
                            enabled = !isBusy,
                            shape = ChowDashShapeTokens.Pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChowDashColors.EmberPrimary,
                                contentColor = ChowDashColors.CardSurface,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    color = ChowDashColors.CardSurface,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(text = "Accept")
                            }
                        }
                    }
                }

                OrderStatus.ACCEPTED -> {
                    QueuePrimaryActionButton(
                        label = "Start Preparing",
                        isBusy = isBusy,
                        onClick = { onAdvanceStatus(OrderStatus.PREPARING) },
                    )
                }

                OrderStatus.PREPARING -> {
                    QueuePrimaryActionButton(
                        label = "Mark Ready for Pickup",
                        isBusy = isBusy,
                        onClick = { onAdvanceStatus(OrderStatus.READY_FOR_PICKUP) },
                    )
                }

                OrderStatus.READY_FOR_PICKUP -> {
                    if (order.fulfillmentMode == FulfillmentMode.PICKUP) {
                        Button(
                            onClick = onClick,
                            shape = ChowDashShapeTokens.Pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChowDashColors.SuccessGreen,
                                contentColor = ChowDashColors.CardSurface,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(text = "Confirm Counter Pickup (PIN)")
                        }
                    } else {
                        val riderCopy = if (order.riderId != null) {
                            "Rider assigned — ready for handoff"
                        } else {
                            "Waiting for rider pickup"
                        }
                        Text(
                            text = riderCopy,
                            style = MaterialTheme.typography.labelLarge,
                            color = ChowDashColors.EmberDark,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                OrderStatus.PICKED_UP -> {
                    Text(
                        text = "Rider on the way",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.SuccessGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun QueuePrimaryActionButton(
    label: String,
    isBusy: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = !isBusy,
        shape = ChowDashShapeTokens.Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = ChowDashColors.EmberPrimary,
            contentColor = ChowDashColors.CardSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp),
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                color = ChowDashColors.CardSurface,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Text(text = label, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyOrdersState(tab: VendorOrderTab) {
    val (title, subtitle) = when (tab) {
        VendorOrderTab.NEW -> "No new orders right now" to
            "Incoming paid MoMo and COD orders will appear here live."
        VendorOrderTab.ACTIVE -> "No active orders in progress" to
            "Accepted orders stay here until counter pickup or rider delivery."
        VendorOrderTab.HISTORY -> "No past orders yet" to
            "Completed and cancelled orders will appear here."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
            contentDescription = null,
            tint = ChowDashColors.MutedInk.copy(alpha = 0.6f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ChowDashColors.EspressoInk,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )
    }
}

@Composable
internal fun OrderStatusBadge(status: OrderStatus) {
    val (label, bg, fg) = when (status) {
        OrderStatus.PLACED -> Triple(
            "New",
            ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
            ChowDashColors.EmberDark,
        )
        OrderStatus.ACCEPTED -> Triple(
            "Accepted",
            ChowDashColors.AmberBadgeBg,
            ChowDashColors.EspressoInk,
        )
        OrderStatus.PREPARING -> Triple(
            "Preparing",
            ChowDashColors.AmberBadgeBg,
            ChowDashColors.EspressoInk,
        )
        OrderStatus.READY_FOR_PICKUP -> Triple(
            "Ready",
            ChowDashColors.SuccessGreen.copy(alpha = 0.16f),
            ChowDashColors.SuccessGreen,
        )
        OrderStatus.PICKED_UP -> Triple(
            "Picked Up",
            ChowDashColors.SuccessGreen.copy(alpha = 0.16f),
            ChowDashColors.SuccessGreen,
        )
        OrderStatus.DELIVERED -> Triple(
            "Delivered",
            ChowDashColors.SuccessGreen.copy(alpha = 0.16f),
            ChowDashColors.SuccessGreen,
        )
        OrderStatus.CANCELLED -> Triple(
            "Cancelled",
            ChowDashColors.ErrorRed.copy(alpha = 0.14f),
            ChowDashColors.ErrorRed,
        )
        OrderStatus.PENDING_PAYMENT, OrderStatus.PAYMENT_FAILED -> Triple(
            "Unpaid",
            ChowDashColors.CreamSurfaceVariant,
            ChowDashColors.MutedInk,
        )
    }
    StatusPillBadge(text = label, containerColor = bg, contentColor = fg)
}

@Composable
internal fun FulfillmentBadge(mode: FulfillmentMode) {
    val isPickup = mode == FulfillmentMode.PICKUP
    Surface(
        shape = ChowDashShapeTokens.Pill,
        color = ChowDashColors.CreamSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isPickup) Icons.Outlined.LocalMall else Icons.Outlined.DeliveryDining,
                contentDescription = null,
                tint = ChowDashColors.EspressoInk,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = if (isPickup) "Pickup" else "Delivery",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
        }
    }
}

@Composable
internal fun PaymentBadge(method: PaymentMethod, status: PaymentStatus) {
    val (label, bg, fg) = when {
        method == PaymentMethod.MOMO && status == PaymentStatus.PAID -> Triple(
            "MoMo Paid",
            ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
            ChowDashColors.SuccessGreen,
        )
        method == PaymentMethod.MOMO -> Triple(
            "MoMo",
            ChowDashColors.AmberBadgeBg,
            ChowDashColors.EspressoInk,
        )
        else -> Triple(
            "COD",
            Color(0xFFE7DFD5),
            ChowDashColors.EspressoInk,
        )
    }
    StatusPillBadge(text = label, containerColor = bg, contentColor = fg)
}

@Composable
internal fun OrderReasonDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var reasonText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChowDashColors.CardSurface,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Block,
                contentDescription = null,
                tint = ChowDashColors.ErrorRed,
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select a quick reason or enter a note for the customer:",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRESET_KITCHEN_REASONS.forEach { preset ->
                        FilterChip(
                            selected = reasonText == preset,
                            onClick = { reasonText = preset },
                            label = { Text(text = preset) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChowDashColors.EmberPrimary.copy(alpha = 0.16f),
                                selectedLabelColor = ChowDashColors.EmberDark,
                            ),
                        )
                    }
                }
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Reason") },
                    placeholder = { Text("Enter reason...") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reasonText.trim()) },
                enabled = reasonText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.ErrorRed,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Keep Order", color = ChowDashColors.MutedInk)
            }
        },
    )
}
