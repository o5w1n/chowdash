package com.chowdash.rider.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.VehicleType

@Composable
fun RiderApplicationScreen(
    viewModel: RiderApplicationViewModel,
    onNavigateToGate: () -> Unit,
    onNavigateBack: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RiderApplicationEvent.NavigateToGate -> onNavigateToGate()
            }
        }
    }

    RiderApplicationScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onVehicleTypeSelected = viewModel::onVehicleTypeSelected,
        onPlateNumberChange = viewModel::onPlateNumberChange,
        onPhoneChange = viewModel::onPhoneChange,
        onSubmit = viewModel::submit,
        onSignOut = viewModel::signOut,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RiderApplicationScreenContent(
    uiState: RiderApplicationUiState,
    onNavigateBack: (() -> Unit)?,
    onVehicleTypeSelected: (VehicleType) -> Unit,
    onPlateNumberChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSignOut: () -> Unit,
) {
    if (uiState.isLoadingInitial) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ChowDashColors.CreamBackground),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
        }
        return
    }

    val isMotorized = uiState.vehicleType == VehicleType.MOTORBIKE || uiState.vehicleType == VehicleType.CAR

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onNavigateBack != null) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = ChowDashColors.EspressoInk,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "ChowDash Rider",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChowDashColors.EmberPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (uiState.isReapplication) {
                        "Update & Resubmit Application"
                    } else {
                        "Apply to Deliver on Campus"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = ChowDashColors.EspressoInk,
                )
            }
        }

        Text(
            text = "Share your delivery vehicle and contact details. Once approved by our campus team, you can go online and claim deliveries.",
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )

        if (!uiState.previousRejectionReason.isNullOrBlank()) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.ErrorRed.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Previous Review Feedback",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.ErrorRed,
                    )
                    Text(
                        text = uiState.previousRejectionReason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                    )
                }
            }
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
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Vehicle type *",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.EspressoInk,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VehicleType.entries.forEach { vehicleType ->
                            val selected = uiState.vehicleType == vehicleType
                            FilterChip(
                                selected = selected,
                                onClick = { onVehicleTypeSelected(vehicleType) },
                                label = { Text(vehicleType.displayLabel()) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = vehicleType.icon(),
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
                }

                OutlinedTextField(
                    value = uiState.plateNumber,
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
                                "Recommended for motorbike and car riders so campus security can identify you."
                            } else {
                                "Optional for bicycle and on-foot riders — leave blank if not applicable."
                            },
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.phone,
                    onValueChange = onPhoneChange,
                    label = { Text("Contact phone *") },
                    placeholder = { Text("0244556677") },
                    isError = uiState.phoneError != null,
                    supportingText = uiState.phoneError?.let { error -> { Text(error) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (uiState.generalError != null) {
                    ChowDashErrorBanner(message = uiState.generalError)
                }

                Spacer(modifier = Modifier.height(4.dp))

                ChowDashPrimaryButton(
                    text = if (uiState.isReapplication) {
                        "Resubmit Rider Application"
                    } else {
                        "Submit Rider Application"
                    },
                    onClick = onSubmit,
                    loading = uiState.isSubmitting,
                )
            }
        }

        if (onNavigateBack == null) {
            RiderSignOutButton(
                onClick = onSignOut,
                enabled = !uiState.isSigningOut && !uiState.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
