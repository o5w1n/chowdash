package com.chowdash.rider.feature.onboarding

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
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PedalBike
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TwoWheeler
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VehicleType

@Composable
fun RiderGateScreen(
    viewModel: RiderGateViewModel,
    onSignedOut: () -> Unit,
    onNoProfile: () -> Unit,
    onReapply: () -> Unit,
    onApproved: (RiderProfile, UserProfile?) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState) {
        when (val state = uiState) {
            RiderGateUiState.SignedOut -> onSignedOut()
            RiderGateUiState.NoProfile -> onNoProfile()
            is RiderGateUiState.Approved -> onApproved(state.riderProfile, state.userProfile)
            else -> Unit
        }
    }

    RiderGateScreenContent(
        uiState = uiState,
        onRefresh = viewModel::refresh,
        onReapply = onReapply,
        onSignOut = viewModel::signOut,
    )
}

@Composable
private fun RiderGateScreenContent(
    uiState: RiderGateUiState,
    onRefresh: () -> Unit,
    onReapply: () -> Unit,
    onSignOut: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        when (uiState) {
            RiderGateUiState.Loading,
            RiderGateUiState.SignedOut,
            RiderGateUiState.NoProfile,
            is RiderGateUiState.Approved,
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
                        text = "Checking your rider status...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }

            is RiderGateUiState.Pending -> {
                PendingApprovalContent(
                    state = uiState,
                    onRefresh = onRefresh,
                    onSignOut = onSignOut,
                )
            }

            is RiderGateUiState.Rejected -> {
                RejectedApplicationContent(
                    state = uiState,
                    onReapply = onReapply,
                    onRefresh = onRefresh,
                    onSignOut = onSignOut,
                )
            }

            is RiderGateUiState.Error -> {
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
                    RiderSignOutButton(onClick = onSignOut)
                }
            }
        }
    }
}

@Composable
private fun PendingApprovalContent(
    state: RiderGateUiState.Pending,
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
                text = "ChowDash Rider",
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
                    text = "Our campus team is reviewing your rider application. Once approved, you can go online and start claiming deliveries.",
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
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = state.riderProfile.vehicleType.icon(),
                                contentDescription = null,
                                tint = ChowDashColors.EmberDark,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Vehicle: ${state.riderProfile.vehicleType.displayLabel()}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EspressoInk,
                            )
                        }

                        val plate = state.riderProfile.plateNumber?.takeIf { it.isNotBlank() }
                        if (plate != null) {
                            Text(
                                text = "Plate Number: $plate",
                                style = MaterialTheme.typography.bodySmall,
                                color = ChowDashColors.MutedInk,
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

        RiderSignOutButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RejectedApplicationContent(
    state: RiderGateUiState.Rejected,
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
                text = "ChowDash Rider",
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
                    text = "Your rider application could not be approved as submitted. Update your details and resubmit for review.",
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
                            text = state.riderProfile.rejectionReason?.takeIf { it.isNotBlank() }
                                ?: "Please review your rider details and submit an updated application.",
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
            text = "Update & Resubmit Application",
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

        RiderSignOutButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun RiderSignOutButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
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

internal fun VehicleType.displayLabel(): String = when (this) {
    VehicleType.MOTORBIKE -> "Motorbike"
    VehicleType.BICYCLE -> "Bicycle"
    VehicleType.FOOT -> "On Foot"
    VehicleType.CAR -> "Car"
}

internal fun VehicleType.icon(): ImageVector = when (this) {
    VehicleType.MOTORBIKE -> Icons.Outlined.TwoWheeler
    VehicleType.BICYCLE -> Icons.Outlined.PedalBike
    VehicleType.FOOT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    VehicleType.CAR -> Icons.Outlined.DirectionsCar
}
