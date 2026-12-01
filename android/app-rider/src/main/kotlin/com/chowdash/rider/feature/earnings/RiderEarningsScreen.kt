package com.chowdash.rider.feature.earnings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.chowdash.core.model.RiderCashEntryType
import com.chowdash.core.model.RiderCashLedgerEntry
import com.chowdash.core.model.RiderPayoutEntryType
import com.chowdash.core.model.RiderPayoutLedgerEntry
import com.chowdash.core.model.formatPesewas
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiderEarningsScreen(
    viewModel: RiderEarningsViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var skippedInitialResume by remember { mutableStateOf(false) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        RiderEarningsHeader(
            selectedTab = uiState.selectedTab,
            onSelectTab = viewModel::selectTab,
        )

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh(silent = false) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                uiState.isLoading && uiState.payoutEntries.isEmpty() && uiState.cashEntries.isEmpty() -> {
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
                                text = "Loading earnings & COD ledger...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ChowDashColors.MutedInk,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (uiState.errorMessage != null) {
                            item(key = "earnings-error") {
                                ChowDashErrorBanner(
                                    message = uiState.errorMessage!!,
                                    onRetry = { viewModel.refresh(silent = false) },
                                )
                            }
                        }

                        when (uiState.selectedTab) {
                            RiderEarningsTab.PAYOUTS -> {
                                item(key = "payouts-hero") {
                                    PayoutsHeroCard(
                                        balanceOwedPesewas = uiState.earningsSummary.balanceOwedPesewas,
                                        totalEarningsPesewas = uiState.earningsSummary.totalEarningsPesewas,
                                        totalSettledPesewas = uiState.earningsSummary.totalSettledPesewas,
                                        completedDeliveriesCount = uiState.completedDeliveriesCount,
                                    )
                                }

                                item(key = "payouts-section-title") {
                                    Text(
                                        text = "Payout Ledger",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ChowDashColors.EspressoInk,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }

                                if (uiState.payoutEntries.isEmpty()) {
                                    item(key = "payouts-empty") {
                                        LedgerEmptyStateCard(
                                            title = "No payout entries yet",
                                            subtitle = "Completed delivery earnings and weekly MoMo settlements will appear here.",
                                        )
                                    }
                                } else {
                                    items(
                                        items = uiState.payoutEntries,
                                        key = { "payout-${it.id}" },
                                    ) { entry ->
                                        PayoutLedgerRowCard(entry = entry)
                                    }
                                }
                            }

                            RiderEarningsTab.CASH_ON_HAND -> {
                                item(key = "cash-hero") {
                                    CashOnHandHeroCard(
                                        cashOnHandPesewas = uiState.cashOnHandPesewas,
                                        riderCashLimitPesewas = uiState.riderCashLimitPesewas,
                                        isCodLimitReached = uiState.isCodLimitReached,
                                        totalCodCollectedPesewas = uiState.cashSummary.totalCodCollectedPesewas,
                                        totalRemittedPesewas = uiState.cashSummary.totalRemittedPesewas,
                                    )
                                }

                                item(key = "cash-section-title") {
                                    Text(
                                        text = "Cash on Hand Ledger",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ChowDashColors.EspressoInk,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }

                                if (uiState.cashEntries.isEmpty()) {
                                    item(key = "cash-empty") {
                                        LedgerEmptyStateCard(
                                            title = "No cash ledger entries yet",
                                            subtitle = "COD collections and admin desk cash remittances will appear here.",
                                        )
                                    }
                                } else {
                                    items(
                                        items = uiState.cashEntries,
                                        key = { "cash-${it.id}" },
                                    ) { entry ->
                                        CashLedgerRowCard(entry = entry)
                                    }
                                }
                            }
                        }

                        item(key = "earnings-bottom-spacer") {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RiderEarningsHeader(
    selectedTab: RiderEarningsTab,
    onSelectTab: (RiderEarningsTab) -> Unit,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Earnings & COD",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = "Track delivery payouts and cash remittance balance",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
            }

            Surface(
                shape = ChowDashShapeTokens.Pill,
                color = ChowDashColors.CreamSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SegmentedTabButton(
                        label = "Payouts",
                        selected = selectedTab == RiderEarningsTab.PAYOUTS,
                        onClick = { onSelectTab(RiderEarningsTab.PAYOUTS) },
                        modifier = Modifier.weight(1f),
                    )
                    SegmentedTabButton(
                        label = "Cash on Hand",
                        selected = selectedTab == RiderEarningsTab.CASH_ON_HAND,
                        onClick = { onSelectTab(RiderEarningsTab.CASH_ON_HAND) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = ChowDashShapeTokens.Pill,
        color = if (selected) ChowDashColors.EmberPrimary else Color.Transparent,
        modifier = modifier
            .clip(ChowDashShapeTokens.Pill)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else ChowDashColors.EspressoInk,
            )
        }
    }
}

@Composable
private fun PayoutsHeroCard(
    balanceOwedPesewas: Int,
    totalEarningsPesewas: Int,
    totalSettledPesewas: Int,
    completedDeliveriesCount: Int,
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
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Balance Owed",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = formatPesewas(balanceOwedPesewas),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberPrimary,
                    )
                }
                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = ChowDashColors.SuccessGreen.copy(alpha = 0.12f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = ChowDashColors.SuccessGreen,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "$completedDeliveriesCount completed",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ChowDashColors.SuccessGreen,
                        )
                    }
                }
            }

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryStatTile(
                    label = "Total Delivery Earnings",
                    value = formatPesewas(totalEarningsPesewas),
                    valueColor = ChowDashColors.EspressoInk,
                    modifier = Modifier.weight(1f),
                )
                SummaryStatTile(
                    label = "Settled Payouts",
                    value = formatPesewas(totalSettledPesewas),
                    valueColor = ChowDashColors.SuccessGreen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CashOnHandHeroCard(
    cashOnHandPesewas: Int,
    riderCashLimitPesewas: Int,
    isCodLimitReached: Boolean,
    totalCodCollectedPesewas: Int,
    totalRemittedPesewas: Int,
) {
    val progressFraction = (
        cashOnHandPesewas.coerceAtLeast(0).toFloat() /
            riderCashLimitPesewas.coerceAtLeast(1).toFloat()
        ).coerceIn(0f, 1f)

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCodLimitReached) {
                ChowDashColors.EmberPrimary.copy(alpha = 0.55f)
            } else {
                ChowDashColors.CreamSurfaceVariant
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Cash on Hand",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = formatPesewas(cashOnHandPesewas),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isCodLimitReached) ChowDashColors.EmberDark else ChowDashColors.EspressoInk,
                    )
                }
                StatusPillBadge(
                    text = "Limit ${formatPesewas(riderCashLimitPesewas)}",
                    containerColor = if (isCodLimitReached) {
                        ChowDashColors.AmberBadgeBg
                    } else {
                        ChowDashColors.CreamSurfaceVariant
                    },
                    contentColor = ChowDashColors.EspressoInk,
                )
            }

            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(ChowDashShapeTokens.Pill),
                color = if (isCodLimitReached) ChowDashColors.EmberPrimary else ChowDashColors.SuccessGreen,
                trackColor = ChowDashColors.CreamSurfaceVariant,
            )

            if (isCodLimitReached) {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.AmberBadgeBg.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = ChowDashColors.EmberDark,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "COD cash limit reached (${formatPesewas(cashOnHandPesewas)} / ${formatPesewas(riderCashLimitPesewas)}) — remit cash to admin before claiming new COD jobs. MoMo jobs remain available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.EspressoInk,
                        )
                    }
                }
            }

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryStatTile(
                    label = "Total COD Collected",
                    value = formatPesewas(totalCodCollectedPesewas),
                    valueColor = ChowDashColors.EspressoInk,
                    modifier = Modifier.weight(1f),
                )
                SummaryStatTile(
                    label = "Total Remitted",
                    value = formatPesewas(totalRemittedPesewas),
                    valueColor = ChowDashColors.SuccessGreen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ChowDashColors.MutedInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor,
        )
    }
}

@Composable
private fun PayoutLedgerRowCard(
    entry: RiderPayoutLedgerEntry,
) {
    val (title, badgeColor, badgeContentColor) = when (entry.entryType) {
        RiderPayoutEntryType.DELIVERY_EARNING -> Triple(
            "Delivery Earning",
            ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
            ChowDashColors.SuccessGreen,
        )

        RiderPayoutEntryType.PAYOUT_SETTLED -> Triple(
            "Payout Settled",
            ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
            ChowDashColors.EmberDark,
        )

        RiderPayoutEntryType.ADJUSTMENT -> Triple(
            "Adjustment",
            ChowDashColors.CreamSurfaceVariant,
            ChowDashColors.EspressoInk,
        )
    }

    LedgerRowSurface(
        title = title,
        badgeColor = badgeColor,
        badgeContentColor = badgeContentColor,
        amountPesewas = entry.amountPesewas,
        orderId = entry.orderId,
        note = entry.note,
        createdAt = entry.createdAt,
        isCashEntry = false,
    )
}

@Composable
private fun CashLedgerRowCard(
    entry: RiderCashLedgerEntry,
) {
    val (title, badgeColor, badgeContentColor) = when (entry.entryType) {
        RiderCashEntryType.COD_COLLECTED -> Triple(
            "COD Collected",
            ChowDashColors.AmberBadgeBg.copy(alpha = 0.7f),
            ChowDashColors.EspressoInk,
        )

        RiderCashEntryType.CASH_REMITTED -> Triple(
            "Cash Remitted",
            ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
            ChowDashColors.SuccessGreen,
        )

        RiderCashEntryType.ADJUSTMENT -> Triple(
            "Adjustment",
            ChowDashColors.CreamSurfaceVariant,
            ChowDashColors.EspressoInk,
        )
    }

    LedgerRowSurface(
        title = title,
        badgeColor = badgeColor,
        badgeContentColor = badgeContentColor,
        amountPesewas = entry.amountPesewas,
        orderId = entry.orderId,
        note = entry.note,
        createdAt = entry.createdAt,
        isCashEntry = true,
    )
}

@Composable
private fun LedgerRowSurface(
    title: String,
    badgeColor: Color,
    badgeContentColor: Color,
    amountPesewas: Int,
    orderId: Long?,
    note: String?,
    createdAt: String,
    isCashEntry: Boolean,
) {
    val amountColor = when {
        amountPesewas > 0 && !isCashEntry -> ChowDashColors.SuccessGreen
        amountPesewas < 0 && isCashEntry -> ChowDashColors.SuccessGreen
        amountPesewas < 0 -> ChowDashColors.EmberDark
        else -> ChowDashColors.EspressoInk
    }

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = badgeColor,
                ) {
                    Icon(
                        imageVector = if (isCashEntry) {
                            Icons.Outlined.Payments
                        } else {
                            Icons.Outlined.AccountBalanceWallet
                        },
                        contentDescription = null,
                        tint = badgeContentColor,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.EspressoInk,
                    )
                    if (orderId != null) {
                        Text(
                            text = "Order #$orderId",
                            style = MaterialTheme.typography.labelMedium,
                            color = ChowDashColors.EmberDark,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = formatLedgerTimestamp(createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }

            Text(
                text = formatSignedPesewas(amountPesewas),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = amountColor,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun LedgerEmptyStateCard(
    title: String,
    subtitle: String,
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
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                contentDescription = null,
                tint = ChowDashColors.MutedInk,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}

private fun formatSignedPesewas(amountPesewas: Int): String = when {
    amountPesewas > 0 -> "+${formatPesewas(amountPesewas)}"
    amountPesewas < 0 -> "-${formatPesewas(abs(amountPesewas))}"
    else -> formatPesewas(0)
}

private fun formatLedgerTimestamp(isoTimestamp: String): String {
    if (isoTimestamp.length >= 16 && isoTimestamp.contains('T')) {
        val date = isoTimestamp.substring(0, 10)
        val time = isoTimestamp.substring(11, 16)
        return "$date · $time"
    }
    return isoTimestamp
}
