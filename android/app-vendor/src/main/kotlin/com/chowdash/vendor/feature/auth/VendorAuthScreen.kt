package com.chowdash.vendor.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens

@Composable
fun VendorAuthScreen(
    viewModel: VendorAuthViewModel,
    onNavigateToGate: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VendorAuthEvent.NavigateToGate -> onNavigateToGate()
            }
        }
    }

    VendorAuthScreenContent(
        uiState = uiState,
        onModeSelected = viewModel::setMode,
        onFullNameChange = viewModel::onFullNameChange,
        onPhoneChange = viewModel::onPhoneChange,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
    )
}

@Composable
private fun VendorAuthScreenContent(
    uiState: VendorAuthUiState,
    onModeSelected: (VendorAuthMode) -> Unit,
    onFullNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "ChowDash Vendor",
                style = MaterialTheme.typography.labelLarge,
                color = ChowDashColors.EmberPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (uiState.mode == VendorAuthMode.SIGN_IN) {
                    "Welcome back"
                } else {
                    "Create vendor account"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = "Manage live campus orders, menu items, and payouts",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }

        VendorAuthModeSelector(
            selectedMode = uiState.mode,
            onModeSelected = onModeSelected,
        )

        if (uiState.infoMessage != null) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.SuccessGreen.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, ChowDashColors.SuccessGreen.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MarkEmailRead,
                        contentDescription = null,
                        tint = ChowDashColors.SuccessGreen,
                    )
                    Text(
                        text = uiState.infoMessage,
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
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.mode == VendorAuthMode.SIGN_UP) {
                    OutlinedTextField(
                        value = uiState.fullName,
                        onValueChange = onFullNameChange,
                        label = { Text("Full name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = uiState.phone,
                        onValueChange = onPhoneChange,
                        label = { Text("Phone number") },
                        placeholder = { Text("0241234567") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = uiState.email,
                    onValueChange = onEmailChange,
                    label = { Text("Email address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.password,
                    onValueChange = onPasswordChange,
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = if (passwordVisible) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                },
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onSubmit() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (uiState.errorMessage != null) {
                    ChowDashErrorBanner(message = uiState.errorMessage)
                }

                Spacer(modifier = Modifier.height(4.dp))

                ChowDashPrimaryButton(
                    text = if (uiState.mode == VendorAuthMode.SIGN_IN) {
                        "Sign In"
                    } else {
                        "Create Vendor Account"
                    },
                    onClick = onSubmit,
                    loading = uiState.isSubmitting,
                )
            }
        }
    }
}

@Composable
private fun VendorAuthModeSelector(
    selectedMode: VendorAuthMode,
    onModeSelected: (VendorAuthMode) -> Unit,
) {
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
            VendorAuthModeTab(
                label = "Sign In",
                selected = selectedMode == VendorAuthMode.SIGN_IN,
                onClick = { onModeSelected(VendorAuthMode.SIGN_IN) },
                modifier = Modifier.weight(1f),
            )
            VendorAuthModeTab(
                label = "Create Account",
                selected = selectedMode == VendorAuthMode.SIGN_UP,
                onClick = { onModeSelected(VendorAuthMode.SIGN_UP) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun VendorAuthModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = ChowDashShapeTokens.Pill,
        color = if (selected) ChowDashColors.CardSurface else ChowDashColors.CreamSurfaceVariant,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ChowDashColors.EspressoInk else ChowDashColors.MutedInk,
            )
        }
    }
}
