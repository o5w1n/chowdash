package com.chowdash.rider.feature.jobs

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.formatPesewas
import kotlinx.coroutines.delay

private const val JOBS_RECONCILE_INTERVAL_MS = 15_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiderJobsScreen(
    viewModel: RiderJobsViewModel,
    onNavigateToActiveDelivery: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var skippedInitialResume by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RiderJobsEvent.NavigateToActiveDelivery -> onNavigateToActiveDelivery()
            }
        }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skippedInitialResume) {
                    viewModel.refresh(silent = true)
                } else {
                    skippedInitialResume = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.isOnline, uiState.isRestricted) {
        if (uiState.isOnline && !uiState.isRestricted) {
            while (true) {
                delay(JOBS_RECONCILE_INTERVAL_MS)
                viewModel.refresh(silent = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        RiderJobsTopHeader(
            isOnline = uiState.isOnline,
            isRestricted = uiState.isRestricted,
            isTogglingOnline = uiState.isTogglingOnline,
            onToggleOnline = viewModel::toggleOnline,
        )

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh(silent = false) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                uiState.isLoading && uiState.openJobs.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                            Text(
                                text = "Loading campus deliveries...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ChowDashColors.MutedInk,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (uiState.isRestricted) {
                            item(key = "restricted_banner") {
                                RestrictedAccountBanner()
                            }
                        }

                        if (uiState.isCodBlocked) {
                            item(key = "cod_limit_banner") {
                                CodLimitWarningBanner(
                                    cashOnHandPesewas = uiState.cashOnHandPesewas,
                                    riderCashLimitPesewas = uiState.riderCashLimitPesewas,
                                )
                            }
                        } else if (uiState.cashOnHandPesewas > 0) {
                            item(key = "cash_summary_strip") {
                                CashOnHandStrip(
                                    cashOnHandPesewas = uiState.cashOnHandPesewas,
                                    riderCashLimitPesewas = uiState.riderCashLimitPesewas,
                                )
                            }
                        }

                        val activeOrder = uiState.activeOrder
                        if (activeOrder != null) {
                            item(key = "active_order_banner") {
                                ActiveDeliveryPinnedCard(
                                    order = activeOrder,
                                    onClick = onNavigateToActiveDelivery,
                                )
                            }
                        }

                        val errorMessage = uiState.errorMessage
                        if (errorMessage != null) {
                            item(key = "error_banner") {
                                ChowDashErrorBanner(
                                    message = errorMessage,
                                    onRetry = {
                                        viewModel.dismissErrorMessage()
                                        viewModel.refresh(silent = false)
                                    },
                                )
                            }
                        }

                        val actionMessage = uiState.actionMessage
                        if (actionMessage != null) {
                            item(key = "action_banner") {
                                ActionNoticeBanner(
                                    message = actionMessage,
                                    onDismiss = viewModel::dismissActionMessage,
                                )
                            }
                        }

                        if (!uiState.isOnline && !uiState.isRestricted) {
                            item(key = "offline_state") {
                                OfflineEmptyStateCard(
                                    isTogglingOnline = uiState.isTogglingOnline,
                                    onGoOnline = { viewModel.toggleOnline(true) },
                                )
                            }
                        } else if (uiState.isOnline && !uiState.isRestricted && uiState.openJobs.isEmpty()) {
                            item(key = "empty_online_pool") {
                                OnlineEmptyPoolCard()
                            }
                        } else {
                            items(
                                items = uiState.openJobs,
                                key = { it.order.id },
                            ) { card ->
                                OpenJobCard(
                                    card = card,
                                    canClaim = uiState.canClaimJob(card.order),
                                    isClaiming = uiState.claimingOrderId == card.order.id,
                                    isCodBlocked = uiState.isCodBlocked,
                                    hasActiveOrder = uiState.activeOrder != null,
                                    isRestricted = uiState.isRestricted,
                                    onClaim = { viewModel.claimJob(card.order.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RiderJobsTopHeader(
    isOnline: Boolean,
    isRestricted: Boolean,
    isTogglingOnline: Boolean,
    onToggleOnline: (Boolean) -> Unit,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 2.dp,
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
                    text = "Available Jobs",
                    style = MaterialTheme.typography.titleLarge,
                    color = ChowDashColors.EspressoInk,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when {
                        isRestricted -> "Rider account restricted"
                        isOnline -> "Online — receiving live campus deliveries"
                        else -> "Offline — hidden from open delivery pool"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isOnline && !isRestricted) {
                        ChowDashColors.SuccessGreen
                    } else {
                        ChowDashColors.MutedInk
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPillBadge(
                    text = if (isOnline && !isRestricted) "Online" else "Offline",
                    containerColor = if (isOnline && !isRestricted) {
                        ChowDashColors.SuccessGreen.copy(alpha = 0.14f)
                    } else {
                        ChowDashColors.CreamSurfaceVariant
                    },
                    contentColor = if (isOnline && !isRestricted) {
                        ChowDashColors.SuccessGreen
                    } else {
                        ChowDashColors.MutedInk
                    },
                )
                Switch(
                    checked = isOnline && !isRestricted,
                    onCheckedChange = onToggleOnline,
                    enabled = !isRestricted && !isTogglingOnline,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ChowDashColors.CardSurface,
                        checkedTrackColor = ChowDashColors.SuccessGreen,
                        uncheckedThumbColor = ChowDashColors.CardSurface,
                        uncheckedTrackColor = ChowDashColors.MutedInk.copy(alpha = 0.4f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun RestrictedAccountBanner() {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.ErrorRed.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Block,
                contentDescription = null,
                tint = ChowDashColors.ErrorRed,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "Account suspended or not active as a rider — contact ChowDash support",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.ErrorRed,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun CodLimitWarningBanner(
    cashOnHandPesewas: Int,
    riderCashLimitPesewas: Int,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg,
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = ChowDashColors.EmberDark,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "COD cash limit reached (${formatPesewas(cashOnHandPesewas)} / ${formatPesewas(riderCashLimitPesewas)}) — remit cash to admin before claiming COD jobs; MoMo jobs remain available",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun CashOnHandStrip(
    cashOnHandPesewas: Int,
    riderCashLimitPesewas: Int,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountBalanceWallet,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "COD Cash on Hand",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChowDashColors.EspressoInk,
                )
            }
            Text(
                text = "${formatPesewas(cashOnHandPesewas)} / ${formatPesewas(riderCashLimitPesewas)}",
                style = MaterialTheme.typography.labelLarge,
                color = ChowDashColors.MutedInk,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ActiveDeliveryPinnedCard(
    order: Order,
    onClick: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.EmberPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeliveryDining,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Active delivery in progress → Open",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${order.orderCode} • ${formatOrderStatusLabel(order.status)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = "Open active delivery",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ActionNoticeBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg,
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss message",
                    tint = ChowDashColors.EspressoInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun OfflineEmptyStateCard(
    isTogglingOnline: Boolean,
    onGoOnline: () -> Unit,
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.PowerSettingsNew,
                contentDescription = null,
                tint = ChowDashColors.MutedInk,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = "You are currently Offline",
                style = MaterialTheme.typography.titleMedium,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Go Online to see open campus deliveries and start earning.",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
            Spacer(modifier = Modifier.height(4.dp))
            ChowDashPrimaryButton(
                text = "Go Online",
                onClick = onGoOnline,
                loading = isTogglingOnline,
                enabled = !isTogglingOnline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun OnlineEmptyPoolCard() {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.DeliveryDining,
                contentDescription = null,
                tint = ChowDashColors.EmberPrimary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = "No open deliveries right now",
                style = MaterialTheme.typography.titleMedium,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Stay online — new campus orders appear here automatically as vendors prepare them.",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}

@Composable
private fun OpenJobCard(
    card: OpenJobCardModel,
    canClaim: Boolean,
    isClaiming: Boolean,
    isCodBlocked: Boolean,
    hasActiveOrder: Boolean,
    isRestricted: Boolean,
    onClaim: () -> Unit,
) {
    val order = card.order
    val isCod = order.paymentMethod == PaymentMethod.COD
    val isReady = order.status == OrderStatus.READY_FOR_PICKUP

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        shadowElevation = 1.dp,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.vendorName,
                        style = MaterialTheme.typography.titleMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = order.orderCode,
                        style = MaterialTheme.typography.labelMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusPillBadge(
                    text = if (isReady) "Ready for Pickup" else "Preparing",
                    containerColor = if (isReady) {
                        ChowDashColors.SuccessGreen.copy(alpha = 0.15f)
                    } else {
                        ChowDashColors.AmberBadgeBg
                    },
                    contentColor = if (isReady) {
                        ChowDashColors.SuccessGreen
                    } else {
                        ChowDashColors.EspressoInk
                    },
                )
            }

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            // Pickup details
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Storefront,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Pickup: ${card.pickupZoneName ?: card.vendorName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!card.pickupNotes.isNullOrBlank()) {
                        Text(
                            text = card.pickupNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
            }

            // Drop-off details
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = ChowDashColors.SuccessGreen,
                    modifier = Modifier.size(18.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Drop-off: ${card.dropoffName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!card.dropoffLandmark.isNullOrBlank()) {
                        Text(
                            text = card.dropoffLandmark,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
            }

            // Payment badge & Rider payout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Payments,
                        contentDescription = null,
                        tint = if (isCod) ChowDashColors.EmberDark else ChowDashColors.SuccessGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    StatusPillBadge(
                        text = if (isCod) {
                            "COD — Collect ${formatPesewas(order.totalPesewas)}"
                        } else {
                            "MoMo Paid"
                        },
                        containerColor = if (isCod) {
                            ChowDashColors.AmberBadgeBg
                        } else {
                            ChowDashColors.SuccessGreen.copy(alpha = 0.14f)
                        },
                        contentColor = if (isCod) {
                            ChowDashColors.EspressoInk
                        } else {
                            ChowDashColors.SuccessGreen
                        },
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Est. Payout",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = formatPesewas(order.riderPayoutPesewas),
                        style = MaterialTheme.typography.titleMedium,
                        color = ChowDashColors.EmberPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            val buttonLabel = when {
                isClaiming -> "Claiming..."
                isRestricted -> "Account Restricted"
                hasActiveOrder -> "Finish Active Delivery First"
                isCod && isCodBlocked -> "COD Limit Reached"
                else -> "Claim Job"
            }

            Button(
                onClick = onClaim,
                enabled = canClaim && !isClaiming,
                shape = ChowDashShapeTokens.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = Color.White,
                    disabledContainerColor = ChowDashColors.CreamSurfaceVariant,
                    disabledContentColor = ChowDashColors.MutedInk,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                if (isClaiming) {
                    CircularProgressIndicator(
                        color = ChowDashColors.EmberPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun formatOrderStatusLabel(status: OrderStatus): String = when (status) {
    OrderStatus.PLACED -> "Placed"
    OrderStatus.ACCEPTED -> "Accepted"
    OrderStatus.PREPARING -> "Preparing"
    OrderStatus.READY_FOR_PICKUP -> "Ready for Pickup"
    OrderStatus.PICKED_UP -> "Picked Up"
    OrderStatus.DELIVERED -> "Delivered"
    OrderStatus.CANCELLED -> "Cancelled"
    OrderStatus.PENDING_PAYMENT -> "Pending Payment"
    OrderStatus.PAYMENT_FAILED -> "Payment Failed"
}
