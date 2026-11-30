package com.chowdash.customer.feature.tracking

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.OrderStatusStepper
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderTrackingDetails
import com.chowdash.core.model.formatPesewas
import com.chowdash.customer.feature.checkout.PaystackLauncher
import com.chowdash.customer.feature.orders.ReviewSheet
import kotlinx.coroutines.launch

@Composable
fun OrderTrackingScreen(
    viewModel: OrderTrackingViewModel,
    onClose: () -> Unit,
    onOpenChat: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showCancelConfirmDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onTrackingResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is OrderTrackingEffect.LaunchCustomTab -> {
                    runCatching {
                        PaystackLauncher.launch(context, effect.authorizationUrl)
                    }.onFailure {
                        launch {
                            snackbarHostState.showSnackbar(
                                "Could not open Paystack checkout. Tap Verify payment or retry.",
                            )
                        }
                    }
                }
                is OrderTrackingEffect.ShowMessage -> {
                    launch {
                        snackbarHostState.showSnackbar(effect.text)
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ChowDashColors.CreamBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(
                color = ChowDashColors.CardSurface,
                shadowElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close tracking",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                    Text(
                        text = "Track order",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        modifier = Modifier.weight(1f),
                    )
                    uiState.order?.orderCode?.let { code ->
                        StatusPillBadge(text = code)
                    }
                    IconButton(
                        onClick = viewModel::openHelpDialog,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = "Order help",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading && uiState.order == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                }
            }

            uiState.order == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ChowDashErrorBanner(
                        message = uiState.errorMessage ?: "Could not load this order.",
                        onRetry = viewModel::refresh,
                    )
                }
            }

            else -> {
                val order = uiState.order!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    CampusTrackingMap(
                        vendorCoordinate = uiState.vendorCoordinate,
                        destinationCoordinate = uiState.destinationCoordinate,
                        riderCoordinate = uiState.riderCoordinate,
                        fulfillmentMode = order.fulfillmentMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.45f),
                    )

                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = ChowDashColors.CreamBackground,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.55f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (!uiState.errorMessage.isNullOrBlank()) {
                                ChowDashErrorBanner(
                                    message = uiState.errorMessage!!,
                                    onRetry = viewModel::refresh,
                                )
                            }

                            StatusHeaderSection(
                                headline = uiState.headlineStatus,
                                vendorName = uiState.vendorName,
                                order = order,
                            )

                            Surface(
                                shape = ChowDashShapeTokens.Card,
                                color = ChowDashColors.CardSurface,
                                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OrderStatusStepper(
                                    status = order.status,
                                    fulfillmentMode = order.fulfillmentMode,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }

                            if (uiState.showPinBanner && !uiState.deliveryCode.isNullOrBlank()) {
                                DeliveryPinBanner(
                                    code = uiState.deliveryCode!!,
                                    promptCopy = uiState.pinPromptCopy,
                                )
                            }

                            if (uiState.canPayNow || uiState.pendingPaystackReference != null) {
                                PaymentActionCard(
                                    canPayNow = uiState.canPayNow,
                                    hasPendingReference = uiState.pendingPaystackReference != null,
                                    pendingMessage = uiState.pendingPaymentMessage,
                                    isInitializing = uiState.isInitializingPayment,
                                    isVerifying = uiState.isVerifyingPayment,
                                    onPayNow = viewModel::payNow,
                                    onVerifyPayment = { viewModel.verifyPayment() },
                                )
                            }

                            if (uiState.showActiveRiderCard && uiState.trackingDetails != null) {
                                ActiveRiderCard(
                                    details = uiState.trackingDetails!!,
                                    onCallRider = { phone ->
                                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                        runCatching { context.startActivity(dialIntent) }
                                    },
                                    onOpenChat = { onOpenChat(order.id) },
                                )
                            } else if (order.status.isTerminal() && order.riderId != null) {
                                OutlinedButton(
                                    onClick = { onOpenChat(order.id) },
                                    shape = ChowDashShapeTokens.Pill,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ChatBubbleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("View chat history")
                                }
                            }

                            ExpandableOrderSummaryCard(
                                order = order,
                                vendorName = uiState.vendorName,
                                items = uiState.items,
                                expanded = uiState.isOrderSummaryExpanded,
                                onToggle = viewModel::toggleOrderSummary,
                            )

                            if (uiState.canRate) {
                                ChowDashPrimaryButton(
                                    text = "Rate your order",
                                    onClick = viewModel::openReviewSheet,
                                )
                            }

                            if (uiState.canCancel) {
                                OutlinedButton(
                                    onClick = { showCancelConfirmDialog = true },
                                    enabled = !uiState.isCancelling,
                                    shape = ChowDashShapeTokens.Pill,
                                    border = BorderStroke(1.dp, ChowDashColors.ErrorRed),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(
                                        text = if (uiState.isCancelling) "Cancelling..." else "Cancel order",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ChowDashColors.ErrorRed,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    if (uiState.isHelpDialogOpen) {
        val code = uiState.order?.orderCode ?: "#${uiState.orderId}"
        AlertDialog(
            onDismissRequest = viewModel::dismissHelpDialog,
            title = { Text("Need help with $code?") },
            text = {
                Text(
                    "Share order code $code with ChowDash campus support if there is a delay, missing item, or payment question.",
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissHelpDialog) {
                    Text("Got it")
                }
            },
        )
    }

    if (showCancelConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCancelConfirmDialog = false },
            title = { Text("Cancel this order?") },
            text = {
                Text("This will cancel your order before the kitchen starts preparing it.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirmDialog = false
                        viewModel.cancelOrder("Cancelled by customer")
                    },
                ) {
                    Text("Cancel order", color = ChowDashColors.ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirmDialog = false }) {
                    Text("Keep order")
                }
            },
        )
    }

    if (uiState.isReviewSheetOpen && uiState.order != null) {
        ReviewSheet(
            vendorName = uiState.vendorName ?: "Vendor #${uiState.order!!.vendorId}",
            orderCode = uiState.order!!.orderCode,
            isSubmitting = uiState.isSubmittingReview,
            errorMessage = uiState.reviewErrorMessage,
            onDismiss = viewModel::dismissReviewSheet,
            onSubmit = viewModel::submitReview,
        )
    }
}

@Composable
private fun StatusHeaderSection(
    headline: String,
    vendorName: String?,
    order: Order,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
                modifier = Modifier.weight(1f),
            )
            StatusPillBadge(
                text = if (order.fulfillmentMode == FulfillmentMode.PICKUP) "Pickup" else "Delivery",
            )
        }
        val subtitle = buildString {
            if (!vendorName.isNullOrBlank()) {
                append(vendorName)
            }
            if (order.fulfillmentMode == FulfillmentMode.DELIVERY && !order.deliveryLocationName.isNullOrBlank()) {
                if (isNotEmpty()) append(" • ")
                append(order.deliveryLocationName)
            }
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}

@Composable
private fun DeliveryPinBanner(
    code: String,
    promptCopy: String,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Delivery PIN",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EmberDark,
                )
                Text(
                    text = promptCopy,
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.EspressoInk,
                )
            }
            Text(
                text = code,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 4.sp,
                color = ChowDashColors.EspressoInk,
            )
        }
    }
}

@Composable
private fun PaymentActionCard(
    canPayNow: Boolean,
    hasPendingReference: Boolean,
    pendingMessage: String?,
    isInitializing: Boolean,
    isVerifying: Boolean,
    onPayNow: () -> Unit,
    onVerifyPayment: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Mobile Money Payment Required",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = pendingMessage
                    ?: "Complete your Mobile Money payment so the kitchen can start preparing your order.",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
            if (canPayNow) {
                ChowDashPrimaryButton(
                    text = "Pay now",
                    onClick = onPayNow,
                    loading = isInitializing,
                    enabled = !isVerifying,
                )
            }
            if (hasPendingReference) {
                OutlinedButton(
                    onClick = onVerifyPayment,
                    enabled = !isVerifying && !isInitializing,
                    shape = ChowDashShapeTokens.Pill,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = if (isVerifying) "Verifying payment..." else "Verify payment",
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberDark,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveRiderCard(
    details: OrderTrackingDetails,
    onCallRider: (String) -> Unit,
    onOpenChat: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.TwoWheeler,
                            contentDescription = null,
                            tint = ChowDashColors.EmberPrimary,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = details.firstName ?: "Assigned rider",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    val vehicle = details.vehicleType?.replaceFirstChar { it.uppercase() } ?: "Campus courier"
                    Text(
                        text = vehicle,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val phone = details.phone?.trim()?.takeIf { it.isNotEmpty() }
                if (phone != null) {
                    OutlinedButton(
                        onClick = { onCallRider(phone) },
                        shape = ChowDashShapeTokens.Pill,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Call")
                    }
                }
                OutlinedButton(
                    onClick = onOpenChat,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.EmberPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Chat", color = ChowDashColors.EmberPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ExpandableOrderSummaryCard(
    order: Order,
    vendorName: String?,
    items: List<OrderItemWithOptions>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Order summary",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = "${items.sumOf { it.item.quantity }} item(s) • ${formatPesewas(order.totalPesewas)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse summary" else "Expand summary",
                    tint = ChowDashColors.EspressoInk,
                )
            }

            if (expanded) {
                HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!vendorName.isNullOrBlank()) {
                        Text(
                            text = vendorName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EmberDark,
                        )
                    }
                    items.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${entry.item.quantity}x ${entry.item.itemName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ChowDashColors.EspressoInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formatPesewas(entry.item.lineTotalPesewas),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ChowDashColors.EspressoInk,
                                )
                            }
                            if (entry.options.isNotEmpty()) {
                                Text(
                                    text = entry.options.joinToString(", ") { it.optionName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ChowDashColors.MutedInk,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

                    SummaryAmountRow("Subtotal", order.subtotalPesewas)
                    if (order.deliveryFeePesewas > 0) {
                        SummaryAmountRow("Delivery fee", order.deliveryFeePesewas)
                    }
                    if (order.serviceFeePesewas > 0) {
                        SummaryAmountRow("Service fee", order.serviceFeePesewas)
                    }
                    SummaryAmountRow("Total", order.totalPesewas, bold = true)
                }
            }
        }
    }
}

@Composable
private fun SummaryAmountRow(
    label: String,
    amountPesewas: Int,
    bold: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) ChowDashColors.EspressoInk else ChowDashColors.MutedInk,
        )
        Text(
            text = formatPesewas(amountPesewas),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = ChowDashColors.EspressoInk,
        )
    }
}
