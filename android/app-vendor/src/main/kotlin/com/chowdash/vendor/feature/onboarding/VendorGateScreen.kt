package com.chowdash.vendor.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.ManagedVendor

@Composable
fun VendorGateScreen(
    viewModel: VendorGateViewModel,
    onSignedOut: () -> Unit,
    onNoStore: () -> Unit,
    onReapply: (Long) -> Unit,
    onApproved: (ManagedVendor) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState) {
        when (val state = uiState) {
            VendorGateUiState.SignedOut -> onSignedOut()
            VendorGateUiState.NoStore -> onNoStore()
            is VendorGateUiState.Approved -> onApproved(state.vendor)
            else -> Unit
        }
    }

    VendorGateScreenContent(
        uiState = uiState,
        onRefresh = viewModel::refresh,
        onReapply = onReapply,
        onSignOut = viewModel::signOut,
    )
}

@Composable
private fun VendorGateScreenContent(
    uiState: VendorGateUiState,
    onRefresh: () -> Unit,
    onReapply: (Long) -> Unit,
    onSignOut: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        when (uiState) {
            VendorGateUiState.Loading,
            VendorGateUiState.SignedOut,
            VendorGateUiState.NoStore,
            is VendorGateUiState.Approved,
            -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Checking your store status...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }

            is VendorGateUiState.Pending -> {
                PendingApprovalContent(
                    state = uiState,
                    onRefresh = onRefresh,
                    onSignOut = onSignOut,
                )
            }

            is VendorGateUiState.Rejected -> {
                RejectedApplicationContent(
                    state = uiState,
                    onReapply = { onReapply(uiState.vendor.id) },
                    onRefresh = onRefresh,
                    onSignOut = onSignOut,
                )
            }

            is VendorGateUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ChowDashErrorBanner(
                        message = uiState.message,
                        onRetry = onRefresh,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SignOutButton(onClick = onSignOut)
                }
            }
        }
    }
}

@Composable
private fun PendingApprovalContent(
    state: VendorGateUiState.Pending,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ChowDash Vendor",
                style = MaterialTheme.typography.labelLarge,
                color = ChowDashColors.EmberPrimary,
                fontWeight = FontWeight.Bold,
            )
            StatusPillBadge(
                text = "Pending Approval",
                containerColor = ChowDashColors.AmberBadgeBg,
                contentColor = ChowDashColors.EspressoInk,
            )
        }

        Surface(
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.HourglassTop,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "Application Under Review",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = "Our campus team is reviewing your store application. Once approved, you can start receiving orders right away.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )

                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CreamBackground,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Storefront,
                                contentDescription = null,
                                tint = ChowDashColors.EmberDark,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = state.vendor.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EspressoInk,
                            )
                        }

                        Text(
                            text = "Store URL: /${state.vendor.slug}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )

                        if (!state.campusLocationName.isNullOrBlank() || !state.vendor.addressNotes.isNullOrBlank()) {
                            val locationSummary = listOfNotNull(
                                state.campusLocationName?.takeIf { it.isNotBlank() },
                                state.vendor.addressNotes?.takeIf { it.isNotBlank() },
                            ).joinToString(" • ")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = ChowDashColors.MutedInk,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = locationSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ChowDashColors.EspressoInk,
                                )
                            }
                        }

                        if (state.vendor.categoryTags.isNotEmpty()) {
                            Text(
                                text = state.vendor.categoryTags.joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = ChowDashColors.EmberDark,
                            )
                        }
                    }
                }
            }
        }

        if (state.errorMessage != null) {
            ChowDashErrorBanner(message = state.errorMessage, onRetry = onRefresh)
        }

        ChowDashPrimaryButton(
            text = "Refresh status",
            onClick = onRefresh,
            loading = state.isRefreshing,
        )

        SignOutButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RejectedApplicationContent(
    state: VendorGateUiState.Rejected,
    onReapply: () -> Unit,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ChowDash Vendor",
                style = MaterialTheme.typography.labelLarge,
                color = ChowDashColors.EmberPrimary,
                fontWeight = FontWeight.Bold,
            )
            StatusPillBadge(
                text = "Not Approved",
                containerColor = ChowDashColors.ErrorRed.copy(alpha = 0.14f),
                contentColor = ChowDashColors.ErrorRed,
            )
        }

        Surface(
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Cancel,
                    contentDescription = null,
                    tint = ChowDashColors.ErrorRed,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "Application Not Approved",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = "Your application for ${state.vendor.name} could not be approved as submitted.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )

                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.ErrorRed.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Admin Feedback",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.ErrorRed,
                        )
                        Text(
                            text = state.vendor.rejectionReason?.takeIf { it.isNotBlank() }
                                ?: "Please review your store details and submit an updated application.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ChowDashColors.EspressoInk,
                        )
                    }
                }
            }
        }

        if (state.errorMessage != null) {
            ChowDashErrorBanner(message = state.errorMessage, onRetry = onRefresh)
        }

        ChowDashPrimaryButton(
            text = "Submit New Application",
            onClick = onReapply,
        )

        OutlinedButton(
            onClick = onRefresh,
            enabled = !state.isRefreshing,
            shape = ChowDashShapeTokens.Pill,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(text = if (state.isRefreshing) "Refreshing..." else "Refresh status")
        }

        SignOutButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SignOutButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.Logout,
            contentDescription = null,
            tint = ChowDashColors.MutedInk,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = "Sign out",
            style = MaterialTheme.typography.labelLarge,
            color = ChowDashColors.MutedInk,
        )
    }
}
