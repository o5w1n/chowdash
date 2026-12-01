package com.chowdash.vendor.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.vendor.R
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VendorStoreSettingsScreen(
    viewModel: VendorStoreSettingsViewModel,
    onSignedOut: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var campusMenuExpanded by remember { mutableStateOf(false) }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadCoverPhoto(uri.toString())
        }
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadLogoPhoto(uri.toString())
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VendorStoreSettingsEvent.SignedOut -> onSignedOut()
                VendorStoreSettingsEvent.Saved -> Unit
            }
        }
    }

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
                    text = "Store Settings",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = uiState.vendor.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.isSuspended) {
                SuspendedStoreNotice()
            }

            if (uiState.errorMessage != null) {
                ChowDashErrorBanner(
                    message = uiState.errorMessage!!,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (uiState.saveSuccessMessage != null) {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.SuccessGreen.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ChowDashColors.SuccessGreen.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
                            text = uiState.saveSuccessMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = ChowDashColors.SuccessGreen,
                        )
                    }
                }
            }

            // Store Open / Closed Switch
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.CardSurface,
                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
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
                            text = if (uiState.isOpen) "Store is Open" else "Store is Closed",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (uiState.isOpen) ChowDashColors.SuccessGreen else ChowDashColors.EspressoInk,
                        )
                        Text(
                            text = if (uiState.isSuspended) {
                                "Suspended by admin — cannot accept orders"
                            } else if (uiState.isOpen) {
                                "Customers can browse and place orders right now"
                            } else {
                                "Paused — customers cannot place new orders"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = uiState.isOpen,
                        onCheckedChange = viewModel::toggleStoreOpen,
                        enabled = !uiState.isSuspended && !uiState.isTogglingOpen,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = ChowDashColors.SuccessGreen,
                        ),
                    )
                }
            }

            // Store Branding Photos (Cover & Logo)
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
                    Text(
                        text = "Store Photos",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )

                    if (uiState.photoError != null) {
                        ChowDashErrorBanner(
                            message = uiState.photoError!!,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Cover Photo
                    Text(
                        text = "Cover Photo",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.MutedInk,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(ChowDashShapeTokens.Card)
                            .background(ChowDashColors.CreamSurfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!uiState.coverImageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = uiState.coverImageUrl,
                                contentDescription = "Store cover photo",
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.placeholder_food),
                                error = painterResource(R.drawable.placeholder_food),
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Storefront,
                                contentDescription = null,
                                tint = ChowDashColors.MutedInk,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        if (uiState.isUploadingCover) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.4f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = Color.White)
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                coverPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !uiState.isUploadingCover,
                            shape = ChowDashShapeTokens.Pill,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (uiState.coverImageUrl.isNullOrBlank()) "Upload Cover" else "Change Cover")
                        }
                        if (!uiState.coverImageUrl.isNullOrBlank()) {
                            TextButton(
                                onClick = viewModel::removeCoverPhoto,
                                enabled = !uiState.isUploadingCover,
                            ) {
                                Text("Remove", color = ChowDashColors.ErrorRed)
                            }
                        }
                    }

                    HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

                    // Logo Photo
                    Text(
                        text = "Store Logo",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.MutedInk,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(ChowDashShapeTokens.Card)
                                .background(ChowDashColors.CreamSurfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!uiState.logoImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = uiState.logoImageUrl,
                                    contentDescription = "Store logo",
                                    contentScale = ContentScale.Crop,
                                    placeholder = painterResource(R.drawable.placeholder_food),
                                    error = painterResource(R.drawable.placeholder_food),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Storefront,
                                    contentDescription = null,
                                    tint = ChowDashColors.MutedInk,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            if (uiState.isUploadingLogo) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.4f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = {
                                    logoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !uiState.isUploadingLogo,
                                shape = ChowDashShapeTokens.Pill,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (uiState.logoImageUrl.isNullOrBlank()) "Upload Logo" else "Change Logo")
                            }
                            if (!uiState.logoImageUrl.isNullOrBlank()) {
                                TextButton(
                                    onClick = viewModel::removeLogoPhoto,
                                    enabled = !uiState.isUploadingLogo,
                                ) {
                                    Text("Remove Logo", color = ChowDashColors.ErrorRed)
                                }
                            }
                        }
                    }
                }
            }

            // Store Profile Form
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
                    Text(
                        text = "Store Profile",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )

                    OutlinedTextField(
                        value = uiState.name,
                        onValueChange = viewModel::onNameChange,
                        label = { Text("Store Name") },
                        singleLine = true,
                        isError = uiState.nameError != null,
                        supportingText = uiState.nameError?.let { error -> { Text(error) } },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = uiState.description,
                        onValueChange = viewModel::onDescriptionChange,
                        label = { Text("Description") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Category Tags
                    Text(
                        text = "Category Tags",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChowDashColors.MutedInk,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VendorStoreSettingsViewModel.QUICK_CATEGORY_TAGS.forEach { tag ->
                            val selected = uiState.categoryTags.any { it.equals(tag, ignoreCase = true) }
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.toggleCategoryTag(tag) },
                                label = { Text(tag) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ChowDashColors.EmberPrimary.copy(alpha = 0.16f),
                                    selectedLabelColor = ChowDashColors.EmberPrimary,
                                ),
                            )
                        }
                    }

                    val customTags = uiState.categoryTags.filter { tag ->
                        VendorStoreSettingsViewModel.QUICK_CATEGORY_TAGS.none { it.equals(tag, ignoreCase = true) }
                    }
                    if (customTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            customTags.forEach { tag ->
                                InputChip(
                                    selected = true,
                                    onClick = { viewModel.removeCategoryTag(tag) },
                                    label = { Text(tag) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remove $tag",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = uiState.customTagInput,
                            onValueChange = viewModel::onCustomTagInputChange,
                            label = { Text("Add custom tag") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { viewModel.addCustomTag() }),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = viewModel::addCustomTag,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add tag",
                                tint = ChowDashColors.EmberPrimary,
                            )
                        }
                    }

                    // Campus Location Dropdown
                    val selectedLocationName = uiState.campusLocations
                        .firstOrNull { it.id == uiState.campusLocationId }
                        ?.name
                        ?: "Select campus location"
                    ExposedDropdownMenuBox(
                        expanded = campusMenuExpanded,
                        onExpandedChange = { campusMenuExpanded = !campusMenuExpanded },
                    ) {
                        OutlinedTextField(
                            value = selectedLocationName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Campus Location") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = campusMenuExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = campusMenuExpanded,
                            onDismissRequest = { campusMenuExpanded = false },
                        ) {
                            uiState.campusLocations.forEach { location ->
                                DropdownMenuItem(
                                    text = { Text(location.name) },
                                    onClick = {
                                        viewModel.onCampusLocationSelected(location.id)
                                        campusMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = uiState.addressNotes,
                        onValueChange = viewModel::onAddressNotesChange,
                        label = { Text("Stall / Address Notes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = uiState.minOrderInput,
                        onValueChange = viewModel::onMinOrderInputChange,
                        label = { Text("Minimum Order (GH₵)") },
                        prefix = { Text("GH₵ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = uiState.minOrderError != null,
                        supportingText = uiState.minOrderError?.let { error -> { Text(error) } },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = uiState.prepTimeMinInput,
                            onValueChange = viewModel::onPrepTimeMinInputChange,
                            label = { Text("Prep Min (min)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = uiState.prepTimeMinError != null,
                            supportingText = uiState.prepTimeMinError?.let { error -> { Text(error) } },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = uiState.prepTimeMaxInput,
                            onValueChange = viewModel::onPrepTimeMaxInputChange,
                            label = { Text("Prep Max (min)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = uiState.prepTimeMaxError != null,
                            supportingText = uiState.prepTimeMaxError?.let { error -> { Text(error) } },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ChowDashPrimaryButton(
                        text = if (uiState.isSaving) "Saving..." else "Save Store Settings",
                        onClick = viewModel::save,
                        enabled = !uiState.isSaving && !uiState.isUploadingCover && !uiState.isUploadingLogo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                }
            }

            // Read-Only Platform Info Card
            PlatformInfoCard(uiState = uiState)

            // Sign Out
            OutlinedButton(
                onClick = viewModel::signOut,
                enabled = !uiState.isSigningOut,
                shape = ChowDashShapeTokens.Pill,
                border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ChowDashColors.ErrorRed),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.isSigningOut) "Signing out..." else "Sign Out",
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SuspendedStoreNotice() {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.ErrorRed.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = ChowDashColors.ErrorRed,
            )
            Text(
                text = "Store suspended by admin — contact support to reactivate.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = ChowDashColors.ErrorRed,
            )
        }
    }
}

@Composable
private fun PlatformInfoCard(
    uiState: VendorStoreSettingsUiState,
) {
    val approvalLabel = when (uiState.vendor.approvalStatus) {
        ApprovalStatus.APPROVED -> if (uiState.vendor.isActive) "Approved & Active" else "Approved (Suspended)"
        ApprovalStatus.PENDING -> "Pending Approval"
        ApprovalStatus.REJECTED -> "Rejected"
    }
    val ratingText = if (uiState.vendor.ratingCount > 0) {
        String.format(Locale.US, "%.1f (%d reviews)", uiState.vendor.ratingAvg, uiState.vendor.ratingCount)
    } else {
        "No ratings yet"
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Platform Information",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
            InfoRow(label = "Approval Status", value = approvalLabel)
            InfoRow(label = "Effective Commission", value = uiState.effectiveCommissionLabel)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Store Rating",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = ratingText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.EspressoInk,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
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
            color = ChowDashColors.EspressoInk,
        )
    }
}
