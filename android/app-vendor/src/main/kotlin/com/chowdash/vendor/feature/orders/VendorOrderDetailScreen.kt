package com.chowdash.vendor.feature.orders

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.formatPesewas

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorOrderDetailScreen(
    viewModel: VendorOrderDetailViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showRejectDialog by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is VendorOrderDetailEvent.DialPhone -> {
                    runCatching {
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${event.phone}"))
                        context.startActivity(dialIntent)
                    }
                }
            }
        }
    }

    val title = uiState.order?.let { "Order #${it.orderCode}" } ?: "Order #${uiState.orderId}"

    Scaffold(
        containerColor = ChowDashColors.CreamBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = !uiState.isLoading && !uiState.isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh order",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ChowDashColors.CardSurface,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val detail = uiState.orderWithItems
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                    }
                }

                uiState.errorMessage != null && detail == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ChowDashErrorBanner(
                            message = uiState.errorMessage.orEmpty(),
                            onRetry = viewModel::refresh,
                        )
                    }
                }

                detail != null -> {
                    OrderDetailContent(
                        detail = detail,
                        uiState = uiState,
                        onCallCustomer = viewModel::callCustomer,
                        onAccept = viewModel::acceptOrder,
                        onRejectClick = { showRejectDialog = true },
                        onCancelClick = { showCancelDialog = true },
                        onAdvanceStatus = viewModel::advanceOrderStatus,
                        onOpenPinDialog = viewModel::openPinDialog,
                        onDismissActionError = viewModel::dismissActionError,
                    )
                }
            }
        }
    }

    if (showRejectDialog) {
        val code = uiState.order?.orderCode ?: uiState.orderId.toString()
        OrderReasonDialog(
            title = "Reject Order #$code",
            confirmLabel = "Reject Order",
            onDismiss = { showRejectDialog = false },
            onConfirm = { reason ->
                showRejectDialog = false
                viewModel.rejectOrder(reason)
            },
        )
    }

    if (showCancelDialog) {
        val code = uiState.order?.orderCode ?: uiState.orderId.toString()
        OrderReasonDialog(
            title = "Cancel Order #$code",
            confirmLabel = "Cancel Order",
            onDismiss = { showCancelDialog = false },
            onConfirm = { reason ->
                showCancelDialog = false
                viewModel.cancelOrder(reason)
            },
        )
    }

    if (uiState.showPinDialog) {
        PickupPinConfirmationDialog(
            pinInput = uiState.pinInput,
            isConfirming = uiState.isConfirmingPin,
            pinError = uiState.pinError,
            isPinLocked = uiState.isPinLocked,
            onPinChange = viewModel::onPinInputChange,
            onConfirm = { viewModel.confirmPickup() },
            onDismiss = viewModel::dismissPinDialog,
        )
    }
}

@Composable
private fun OrderDetailContent(
    detail: OrderWithItems,
    uiState: VendorOrderDetailUiState,
    onCallCustomer: () -> Unit,
    onAccept: () -> Unit,
    onRejectClick: () -> Unit,
    onCancelClick: () -> Unit,
    onAdvanceStatus: (OrderStatus) -> Unit,
    onOpenPinDialog: () -> Unit,
    onDismissActionError: () -> Unit,
) {
    val order = detail.order

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (uiState.actionErrorMessage != null) {
            ChowDashErrorBanner(
                message = uiState.actionErrorMessage,
                onRetry = onDismissActionError,
            )
        }

        OrderSummaryHeaderCard(
            order = order,
            canCallCustomer = uiState.canCallCustomer,
            isContactLoading = uiState.isContactLoading,
            onCallCustomer = onCallCustomer,
        )

        OrderItemsCard(items = detail.items)

        OrderEarningsBreakdownCard(order = order)

        OrderActionsSection(
            order = order,
            isActionInProgress = uiState.isActionInProgress,
            canConfirmPickupPin = uiState.canConfirmPickupPin,
            onAccept = onAccept,
            onRejectClick = onRejectClick,
            onCancelClick = onCancelClick,
            onAdvanceStatus = onAdvanceStatus,
            onOpenPinDialog = onOpenPinDialog,
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun OrderSummaryHeaderCard(
    order: Order,
    canCallCustomer: Boolean,
    isContactLoading: Boolean,
    onCallCustomer: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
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

            if (order.fulfillmentMode == FulfillmentMode.DELIVERY) {
                if (!order.deliveryLocationName.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = ChowDashColors.EmberDark,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = order.deliveryLocationName.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = ChowDashColors.EspressoInk,
                        )
                    }
                }
                if (!order.deliveryNotes.isNullOrBlank()) {
                    Text(
                        text = "Delivery note: ${order.deliveryNotes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
            } else {
                Text(
                    text = "Counter pickup — customer will present a 4-digit PIN at handoff.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
            }

            if (order.status == OrderStatus.CANCELLED && !order.cancelReason.isNullOrBlank()) {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.ErrorRed.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Cancel reason: ${order.cancelReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.ErrorRed,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (canCallCustomer) {
                OutlinedButton(
                    onClick = onCallCustomer,
                    enabled = !isContactLoading,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.EmberPrimary),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ChowDashColors.EmberPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp),
                ) {
                    if (isContactLoading) {
                        CircularProgressIndicator(
                            color = ChowDashColors.EmberPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Call,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(text = "Call Customer", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderItemsCard(items: List<OrderItemWithOptions>) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Order Items (${items.sumOf { it.item.quantity }})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )

            if (items.isEmpty()) {
                Text(
                    text = "No line items recorded for this order.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            } else {
                items.forEachIndexed { index, itemWithOptions ->
                    if (index > 0) {
                        HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
                    }
                    OrderLineItemRow(itemWithOptions = itemWithOptions)
                }
            }
        }
    }
}

@Composable
private fun OrderLineItemRow(itemWithOptions: OrderItemWithOptions) {
    val lineItem = itemWithOptions.item
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = "${lineItem.quantity}x ${lineItem.itemName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatPesewas(lineItem.lineTotalPesewas),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
        }

        if (itemWithOptions.options.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemWithOptions.options.forEach { option ->
                    val deltaSuffix = if (option.priceDeltaPesewas > 0) {
                        " (+${formatPesewas(option.priceDeltaPesewas)})"
                    } else {
                        ""
                    }
                    Text(
                        text = "• ${option.optionGroupName}: ${option.optionName}$deltaSuffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }
        }

        if (!lineItem.specialInstructions.isNullOrBlank()) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.AmberBadgeBg.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Kitchen note: ${lineItem.specialInstructions}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ChowDashColors.EspressoInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OrderEarningsBreakdownCard(order: Order) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Earnings Breakdown",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )

            BreakdownRow(
                label = "Subtotal",
                value = formatPesewas(order.subtotalPesewas),
            )
            BreakdownRow(
                label = "Commission",
                value = "-${formatPesewas(order.commissionPesewas)}",
                valueColor = ChowDashColors.MutedInk,
            )

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Your Net Earnings",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = formatPesewas(order.vendorNetPesewas),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.SuccessGreen,
                )
            }
        }
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = ChowDashColors.EspressoInk,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@Composable
private fun OrderActionsSection(
    order: Order,
    isActionInProgress: Boolean,
    canConfirmPickupPin: Boolean,
    onAccept: () -> Unit,
    onRejectClick: () -> Unit,
    onCancelClick: () -> Unit,
    onAdvanceStatus: (OrderStatus) -> Unit,
    onOpenPinDialog: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (order.status) {
            OrderStatus.PLACED -> {
                ChowDashPrimaryButton(
                    text = "Accept Order",
                    onClick = onAccept,
                    loading = isActionInProgress,
                )
                OutlinedButton(
                    onClick = onRejectClick,
                    enabled = !isActionInProgress,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ChowDashColors.ErrorRed,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = "Reject Order", fontWeight = FontWeight.SemiBold)
                }
            }

            OrderStatus.ACCEPTED -> {
                ChowDashPrimaryButton(
                    text = "Start Preparing",
                    onClick = { onAdvanceStatus(OrderStatus.PREPARING) },
                    loading = isActionInProgress,
                )
                CancelOrderOutlinedButton(
                    enabled = !isActionInProgress,
                    onClick = onCancelClick,
                )
            }

            OrderStatus.PREPARING -> {
                ChowDashPrimaryButton(
                    text = "Mark Ready for Pickup",
                    onClick = { onAdvanceStatus(OrderStatus.READY_FOR_PICKUP) },
                    loading = isActionInProgress,
                )
                CancelOrderOutlinedButton(
                    enabled = !isActionInProgress,
                    onClick = onCancelClick,
                )
            }

            OrderStatus.READY_FOR_PICKUP -> {
                if (canConfirmPickupPin) {
                    Button(
                        onClick = onOpenPinDialog,
                        enabled = !isActionInProgress,
                        shape = ChowDashShapeTokens.Pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChowDashColors.SuccessGreen,
                            contentColor = ChowDashColors.CardSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = "Confirm Counter Pickup (PIN)",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    Surface(
                        shape = ChowDashShapeTokens.Card,
                        color = ChowDashColors.CardSurface,
                        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (order.riderId != null) {
                                "Rider assigned — waiting for rider pickup."
                            } else {
                                "Waiting for a campus rider to claim this delivery."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = ChowDashColors.MutedInk,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            OrderStatus.PICKED_UP -> {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.SuccessGreen.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Order picked up by rider — delivery in progress.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.SuccessGreen,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            OrderStatus.DELIVERED -> {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.SuccessGreen.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = ChowDashColors.SuccessGreen,
                        )
                        Text(
                            text = "Order completed and earnings recorded.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ChowDashColors.SuccessGreen,
                        )
                    }
                }
            }

            else -> Unit
        }
    }
}

@Composable
private fun CancelOrderOutlinedButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = ChowDashShapeTokens.Pill,
        border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = ChowDashColors.ErrorRed,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
    ) {
        Text(text = "Cancel Order", fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PickupPinConfirmationDialog(
    pinInput: String,
    isConfirming: Boolean,
    pinError: String?,
    isPinLocked: Boolean,
    onPinChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChowDashColors.CardSurface,
        icon = {
            Icon(
                imageVector = if (isPinLocked) Icons.Outlined.WarningAmber else Icons.Outlined.Key,
                contentDescription = null,
                tint = if (isPinLocked) ChowDashColors.ErrorRed else ChowDashColors.SuccessGreen,
            )
        },
        title = {
            Text(
                text = "Confirm Counter Pickup",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Ask the customer for their 4-digit ChowDash pickup code before handing over the order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = onPinChange,
                    label = { Text("4-digit pickup code") },
                    placeholder = { Text("0000") },
                    singleLine = true,
                    enabled = !isConfirming && !isPinLocked,
                    isError = pinError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (pinError != null) {
                    Text(
                        text = pinError,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.ErrorRed,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isConfirming && !isPinLocked && pinInput.length == 4,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.SuccessGreen,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                if (isConfirming) {
                    CircularProgressIndicator(
                        color = ChowDashColors.CardSurface,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(text = "Confirm Handoff")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isConfirming,
            ) {
                Text(text = "Close", color = ChowDashColors.MutedInk)
            }
        },
    )
}
