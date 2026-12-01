package com.chowdash.vendor.feature.earnings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.VendorEarningsSummary
import com.chowdash.core.model.VendorLedgerEntryType
import com.chowdash.core.model.VendorPayoutLedgerEntry
import com.chowdash.core.model.formatPesewas
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorEarningsScreen(
    viewModel: VendorEarningsViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        Surface(
            color = ChowDashColors.CardSurface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Text(
                    text = "Earnings & Payouts",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                if (uiState.storeName.isNotBlank()) {
                    Text(
                        text = uiState.storeName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (uiState.isLoading && uiState.entries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
            }
            return
        }

        if (uiState.errorMessage != null && uiState.entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ChowDashErrorBanner(
                        message = uiState.errorMessage!!,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = viewModel::retry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChowDashColors.EmberPrimary,
                            contentColor = Color.White,
                        ),
                        shape = ChowDashShapeTokens.Pill,
                    ) {
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.errorMessage != null) {
                    item(key = "error_banner") {
                        ChowDashErrorBanner(
                            message = uiState.errorMessage!!,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item(key = "summary_hero") {
                    EarningsSummaryHeroCard(summary = uiState.summary)
                }

                item(key = "ledger_header") {
                    Text(
                        text = "Payout Ledger",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (uiState.isEmpty) {
                    item(key = "empty_ledger") {
                        EmptyLedgerCard()
                    }
                } else {
                    items(
                        items = uiState.entries,
                        key = { it.id },
                    ) { entry ->
                        LedgerEntryCard(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun EarningsSummaryHeroCard(
    summary: VendorEarningsSummary,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.EspressoInk,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Balance Owed",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChowDashColors.CreamBackground.copy(alpha = 0.78f),
                )
                Text(
                    text = formatSignedPesewas(summary.balanceOwedPesewas, showPlusSign = false),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryMetricColumn(
                    label = "Total Net Earnings",
                    value = formatPesewas(summary.totalEarningsPesewas),
                    valueColor = ChowDashColors.AmberBadgeBg,
                    modifier = Modifier.weight(1f),
                )
                SummaryMetricColumn(
                    label = "Settled Payouts",
                    value = formatPesewas(summary.totalSettledPesewas),
                    valueColor = Color.White,
                    modifier = Modifier.weight(1f),
                )
            }

            if (summary.totalAdjustmentsPesewas != 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Adjustments",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.CreamBackground.copy(alpha = 0.75f),
                    )
                    Text(
                        text = formatSignedPesewas(summary.totalAdjustmentsPesewas, showPlusSign = true),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = ChowDashColors.CreamBackground.copy(alpha = 0.75f),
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
private fun EmptyLedgerCard() {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.AccountBalanceWallet,
                contentDescription = null,
                tint = ChowDashColors.MutedInk,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = "No earnings yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = "Completed order earnings and settled payouts will appear here automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}

@Composable
private fun LedgerEntryCard(
    entry: VendorPayoutLedgerEntry,
) {
    val (title, icon, tint, badgeBg) = ledgerVisualStyle(entry.entryType)
    val amountText = when (entry.entryType) {
        VendorLedgerEntryType.ORDER_EARNING ->
            formatSignedPesewas(entry.amountPesewas, showPlusSign = true)
        VendorLedgerEntryType.PAYOUT_SETTLED ->
            "-${formatPesewas(abs(entry.amountPesewas))}"
        VendorLedgerEntryType.ADJUSTMENT ->
            formatSignedPesewas(entry.amountPesewas, showPlusSign = true)
    }
    val amountColor = when {
        entry.entryType == VendorLedgerEntryType.ORDER_EARNING || entry.amountPesewas > 0 ->
            ChowDashColors.SuccessGreen
        entry.entryType == VendorLedgerEntryType.PAYOUT_SETTLED ->
            ChowDashColors.EmberDark
        entry.amountPesewas < 0 ->
            ChowDashColors.ErrorRed
        else ->
            ChowDashColors.EspressoInk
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = ChowDashShapeTokens.Pill,
                color = badgeBg,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ChowDashColors.EspressoInk,
                )
                if (entry.orderId != null) {
                    Text(
                        text = "Order #${entry.orderId}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.EmberPrimary,
                    )
                }
                if (!entry.note.isNullOrBlank()) {
                    Text(
                        text = entry.note!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatLedgerTimestamp(entry.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = ChowDashColors.MutedInk,
                )
            }

            Text(
                text = amountText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = amountColor,
            )
        }
    }
}

private data class LedgerVisualStyle(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val badgeBg: Color,
)

private fun ledgerVisualStyle(entryType: VendorLedgerEntryType): LedgerVisualStyle = when (entryType) {
    VendorLedgerEntryType.ORDER_EARNING -> LedgerVisualStyle(
        title = "Order Earning",
        icon = Icons.Outlined.ArrowDownward,
        tint = ChowDashColors.SuccessGreen,
        badgeBg = ChowDashColors.SuccessGreen.copy(alpha = 0.12f),
    )
    VendorLedgerEntryType.PAYOUT_SETTLED -> LedgerVisualStyle(
        title = "Payout Settled",
        icon = Icons.Outlined.ArrowUpward,
        tint = ChowDashColors.EmberPrimary,
        badgeBg = ChowDashColors.EmberPrimary.copy(alpha = 0.12f),
    )
    VendorLedgerEntryType.ADJUSTMENT -> LedgerVisualStyle(
        title = "Adjustment",
        icon = Icons.Outlined.Tune,
        tint = ChowDashColors.EspressoInk,
        badgeBg = ChowDashColors.CreamSurfaceVariant,
    )
}

private fun formatSignedPesewas(amountPesewas: Int, showPlusSign: Boolean): String {
    val magnitude = formatPesewas(abs(amountPesewas))
    return when {
        amountPesewas < 0 -> "-$magnitude"
        amountPesewas > 0 && showPlusSign -> "+$magnitude"
        else -> magnitude
    }
}

private fun formatLedgerTimestamp(raw: String): String {
    val cleaned = raw.trim()
    if (cleaned.length >= 16 && cleaned[10] == 'T') {
        return "${cleaned.substring(0, 10)} · ${cleaned.substring(11, 16)}"
    }
    return cleaned
}
