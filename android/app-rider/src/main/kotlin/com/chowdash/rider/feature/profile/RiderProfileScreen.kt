package com.chowdash.rider.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.PedalBike
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.VehicleType
import com.chowdash.core.model.formatPesewas

@Composable
fun RiderProfileScreen(
    viewModel: RiderProfileViewModel,
    onSignedOut: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RiderProfileEvent.SignedOut -> onSignedOut()
            }
        }
    }

    RiderProfileScreenContent(
        uiState = uiState,
        onToggleOnline = viewModel::toggleOnline,
        onVehicleTypeSelected = viewModel::onVehicleTypeSelected,
        onPlateNumberChange = viewModel::onPlateNumberChange,
        onSaveVehicle = viewModel::saveVehicle,
        onSignOut = viewModel::signOut,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RiderProfileScreenContent(
    uiState: RiderProfileUiState,
    onToggleOnline: (Boolean) -> Unit,
    onVehicleTypeSelected: (VehicleType) -> Unit,
    onPlateNumberChange: (String) -> Unit,
    onSaveVehicle: () -> Unit,
    onSignOut: () -> Unit,
) {
    val isMotorized = uiState.selectedVehicleType == VehicleType.MOTORBIKE ||
        uiState.selectedVehicleType == VehicleType.CAR

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Rider Profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = "Manage your availability, delivery vehicle, and account",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
        }

        if (uiState.isRestricted) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.ErrorRed.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Block,
                        contentDescription = null,
                        tint = ChowDashColors.ErrorRed,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Account suspended or not active as a rider — contact ChowDash support",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.ErrorRed,
                    )
                }
            }
        }

        if (uiState.errorMessage != null) {
            ChowDashErrorBanner(message = uiState.errorMessage)
        }

        if (uiState.saveSuccessMessage != null) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.SuccessGreen.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, ChowDashColors.SuccessGreen.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = ChowDashColors.SuccessGreen,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = uiState.saveSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.SuccessGreen,
                    )
                }
            }
        }

        // Availability Switch Card
        Surface(
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (uiState.isOnline) "Online for Deliveries" else "Offline",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = if (uiState.isRestricted) {
                            "Online toggle disabled while account is restricted"
                        } else if (uiState.isOnline) {
                            "You are visible in the campus dispatch pool"
                        } else {
                            "Switch online to browse and claim campus deliveries"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }
                Switch(
                    checked = uiState.isOnline,
                    onCheckedChange = onToggleOnline,
                    enabled = !uiState.isRestricted && !uiState.isTogglingOnline,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ChowDashColors.SuccessGreen,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = ChowDashColors.MutedInk.copy(alpha = 0.35f),
                    ),
                )
            }
        }

        // Vehicle & Plate Editor Card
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
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Vehicle & Plate Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VehicleType.entries.forEach { vehicleType ->
                        val selected = uiState.selectedVehicleType == vehicleType
                        FilterChip(
                            selected = selected,
                            onClick = { onVehicleTypeSelected(vehicleType) },
                            label = { Text(vehicleType.profileLabel()) },
                            leadingIcon = {
                                Icon(
                                    imageVector = vehicleType.profileIcon(),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChowDashColors.EmberPrimary.copy(alpha = 0.16f),
                                selectedLabelColor = ChowDashColors.EmberDark,
                                selectedLeadingIconColor = ChowDashColors.EmberDark,
                            ),
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.plateNumberInput,
                    onValueChange = onPlateNumberChange,
                    label = {
                        Text(
                            if (isMotorized) {
                                "Plate number (recommended)"
                            } else {
                                "Plate number (optional)"
                            },
                        )
                    },
                    placeholder = { Text("e.g. GW-4421-24") },
                    supportingText = {
                        Text(
                            if (isMotorized) {
                                "Leave blank to clear your saved plate number."
                            } else {
                                "Optional for bicycle and on-foot riders."
                            },
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSaveVehicle() }),
                    modifier = Modifier.fillMaxWidth(),
                )

                ChowDashPrimaryButton(
                    text = "Save Vehicle",
                    onClick = onSaveVehicle,
                    enabled = !uiState.isSavingVehicle && uiState.hasVehicleChanges,
                    loading = uiState.isSavingVehicle,
                )
            }
        }

        // Account Info Card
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Account Info",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    ApprovalStatusBadge(status = uiState.riderProfile.approvalStatus)
                }

                HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

                ProfileInfoRow(
                    label = "Full Name",
                    value = uiState.userProfile?.fullName?.takeIf { it.isNotBlank() } ?: "Not set",
                )
                ProfileInfoRow(
                    label = "Email",
                    value = uiState.email?.takeIf { it.isNotBlank() } ?: "Not available",
                )
                ProfileInfoRow(
                    label = "Phone",
                    value = uiState.userProfile?.phone?.takeIf { it.isNotBlank() } ?: "Not set",
                )
                ProfileInfoRow(
                    label = "Cash on Hand / COD Limit",
                    value = "${formatPesewas(uiState.cashOnHandPesewas)} / ${formatPesewas(uiState.riderCashLimitPesewas)}",
                    valueColor = if (uiState.isCodLimitReached) ChowDashColors.EmberDark else ChowDashColors.EspressoInk,
                )
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            enabled = !uiState.isSigningOut,
            shape = ChowDashShapeTokens.Pill,
            border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = ChowDashColors.ErrorRed,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 50.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Logout,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = if (uiState.isSigningOut) "Signing out..." else "Sign out",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ApprovalStatusBadge(status: ApprovalStatus) {
    val (label, containerColor, contentColor) = when (status) {
        ApprovalStatus.APPROVED -> Triple(
            "Approved",
            ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
            ChowDashColors.SuccessGreen,
        )

        ApprovalStatus.PENDING -> Triple(
            "Pending Review",
            ChowDashColors.AmberBadgeBg,
            ChowDashColors.EspressoInk,
        )

        ApprovalStatus.REJECTED -> Triple(
            "Not Approved",
            ChowDashColors.ErrorRed.copy(alpha = 0.14f),
            ChowDashColors.ErrorRed,
        )
    }

    StatusPillBadge(
        text = label,
        containerColor = containerColor,
        contentColor = contentColor,
    )
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    valueColor: Color = ChowDashColors.EspressoInk,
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

private fun VehicleType.profileLabel(): String = when (this) {
    VehicleType.MOTORBIKE -> "Motorbike"
    VehicleType.BICYCLE -> "Bicycle"
    VehicleType.FOOT -> "On Foot"
    VehicleType.CAR -> "Car"
}

private fun VehicleType.profileIcon(): ImageVector = when (this) {
    VehicleType.MOTORBIKE -> Icons.Outlined.TwoWheeler
    VehicleType.BICYCLE -> Icons.Outlined.PedalBike
    VehicleType.FOOT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    VehicleType.CAR -> Icons.Outlined.DirectionsCar
}
