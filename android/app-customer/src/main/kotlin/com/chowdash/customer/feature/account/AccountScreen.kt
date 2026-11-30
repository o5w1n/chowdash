package com.chowdash.customer.feature.account

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.SectionHeader
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.VendorSummary

@Composable
fun AccountScreen(
    viewModel: AccountViewModel,
    onNavigateToAuth: () -> Unit,
    onOpenVendor: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AccountScreenContent(
        uiState = uiState,
        onNavigateToAuth = onNavigateToAuth,
        onFullNameChange = viewModel::onFullNameChange,
        onPhoneChange = viewModel::onPhoneChange,
        onDefaultLocationSelected = viewModel::onDefaultLocationSelected,
        onSaveProfile = viewModel::saveProfile,
        onOpenVendor = onOpenVendor,
        onRemoveFavorite = viewModel::removeFavorite,
        onSignOut = viewModel::signOut,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
private fun AccountScreenContent(
    uiState: AccountUiState,
    onNavigateToAuth: () -> Unit,
    onFullNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onDefaultLocationSelected: (Long?) -> Unit,
    onSaveProfile: () -> Unit,
    onOpenVendor: (Long) -> Unit,
    onRemoveFavorite: (Long) -> Unit,
    onSignOut: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.isLoading) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
        }
        return
    }

    if (!uiState.isAuthenticated) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.CardSurface,
                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PersonOutline,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = "Sign in to ChowDash",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = "Save your default campus drop-off point, favorite kitchens, and order history.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ChowDashPrimaryButton(
                        text = "Sign In or Create Account",
                        onClick = onNavigateToAuth,
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = "Account",
                style = MaterialTheme.typography.headlineMedium,
                color = ChowDashColors.EspressoInk,
            )
        }

        if (uiState.errorMessage != null) {
            item {
                ChowDashErrorBanner(
                    message = uiState.errorMessage,
                    onRetry = onRetry,
                )
            }
        }

        if (uiState.statusMessage != null) {
            item {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.SuccessGreen.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, ChowDashColors.SuccessGreen.copy(alpha = 0.3f)),
                ) {
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.SuccessGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }

        item {
            ProfileEditorCard(
                fullNameInput = uiState.fullNameInput,
                phoneInput = uiState.phoneInput,
                selectedLocationId = uiState.selectedDefaultLocationId,
                campusLocations = uiState.campusLocations,
                isSaving = uiState.isSaving,
                onFullNameChange = onFullNameChange,
                onPhoneChange = onPhoneChange,
                onDefaultLocationSelected = onDefaultLocationSelected,
                onSaveProfile = onSaveProfile,
            )
        }

        item {
            SectionHeader(title = "Saved Favorites")
        }

        if (uiState.favoriteVendors.isEmpty()) {
            item {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CardSurface,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                ) {
                    Text(
                        text = "No favorite kitchens yet. Tap the heart icon on any vendor to save it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            }
        } else {
            items(
                items = uiState.favoriteVendors,
                key = { it.id },
            ) { vendor ->
                FavoriteVendorRow(
                    vendor = vendor,
                    onClick = { onOpenVendor(vendor.id) },
                    onRemove = { onRemoveFavorite(vendor.id) },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onSignOut,
                enabled = !uiState.isSigningOut,
                shape = ChowDashShapeTokens.Pill,
                border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = null,
                    tint = ChowDashColors.ErrorRed,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = if (uiState.isSigningOut) "Signing out..." else "Sign Out",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.ErrorRed,
                )
            }
        }
    }
}

@Composable
private fun ProfileEditorCard(
    fullNameInput: String,
    phoneInput: String,
    selectedLocationId: Long?,
    campusLocations: List<CampusLocation>,
    isSaving: Boolean,
    onFullNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onDefaultLocationSelected: (Long?) -> Unit,
    onSaveProfile: () -> Unit,
) {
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
            SectionHeader(title = "Your Profile")

            OutlinedTextField(
                value = fullNameInput,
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
                value = phoneInput,
                onValueChange = onPhoneChange,
                label = { Text("Phone number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            DefaultLocationPicker(
                selectedLocationId = selectedLocationId,
                campusLocations = campusLocations,
                onLocationSelected = onDefaultLocationSelected,
            )

            ChowDashPrimaryButton(
                text = "Save Profile",
                onClick = onSaveProfile,
                loading = isSaving,
            )
        }
    }
}

@Composable
private fun DefaultLocationPicker(
    selectedLocationId: Long?,
    campusLocations: List<CampusLocation>,
    onLocationSelected: (Long?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLocation = campusLocations.firstOrNull { it.id == selectedLocationId }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (campusLocations.isNotEmpty()) expanded = true },
            shape = ChowDashShapeTokens.Card,
            color = ChowDashColors.CreamBackground,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Default campus location",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = selectedLocation?.name ?: "Select a campus drop-off point",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = ChowDashColors.EspressoInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Choose location",
                    tint = ChowDashColors.MutedInk,
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            campusLocations.forEach { location ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = location.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            val notes = location.landmarkNotes
                            if (!notes.isNullOrBlank()) {
                                Text(
                                    text = notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ChowDashColors.MutedInk,
                                )
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onLocationSelected(location.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun FavoriteVendorRow(
    vendor: VendorSummary,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = vendor.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "${vendor.ratingAvg} (${vendor.ratingCount}) • ${vendor.prepTimeMin}-${vendor.prepTimeMax} min",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = "Remove from favorites",
                    tint = ChowDashColors.EmberPrimary,
                )
            }
        }
    }
}
