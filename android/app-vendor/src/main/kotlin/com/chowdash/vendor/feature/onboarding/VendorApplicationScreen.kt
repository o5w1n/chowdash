package com.chowdash.vendor.feature.onboarding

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens

@Composable
fun VendorApplicationScreen(
    viewModel: VendorApplicationViewModel,
    onNavigateToGate: () -> Unit,
    onNavigateBack: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VendorApplicationEvent.NavigateToGate -> onNavigateToGate()
            }
        }
    }

    VendorApplicationScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onNameChange = viewModel::onNameChange,
        onSlugChange = viewModel::onSlugChange,
        onDescriptionChange = viewModel::onDescriptionChange,
        onToggleTag = viewModel::toggleCategoryTag,
        onCustomTagInputChange = viewModel::onCustomTagInputChange,
        onAddCustomTag = viewModel::addCustomTag,
        onRemoveTag = viewModel::removeCategoryTag,
        onCampusLocationSelected = viewModel::onCampusLocationSelected,
        onAddressNotesChange = viewModel::onAddressNotesChange,
        onPhoneChange = viewModel::onPhoneChange,
        onSubmit = viewModel::submit,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VendorApplicationScreenContent(
    uiState: VendorApplicationUiState,
    onNavigateBack: (() -> Unit)?,
    onNameChange: (String) -> Unit,
    onSlugChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onCustomTagInputChange: (String) -> Unit,
    onAddCustomTag: () -> Unit,
    onRemoveTag: (String) -> Unit,
    onCampusLocationSelected: (Long?) -> Unit,
    onAddressNotesChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onSubmit: () -> Unit,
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

    var campusDropdownExpanded by remember { mutableStateOf(false) }
    val selectedLocationName = uiState.campusLocations
        .firstOrNull { it.id == uiState.selectedCampusLocationId }
        ?.name
        ?: "Select campus location"

    val customTags = uiState.selectedTags.filter { tag ->
        VendorApplicationViewModel.DEFAULT_CATEGORY_CHIPS.none { it.equals(tag, ignoreCase = true) }
    }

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
                    text = "ChowDash Vendor",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChowDashColors.EmberPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (uiState.isReapplication) {
                        "Submit revised application"
                    } else {
                        "Apply to open your store"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = ChowDashColors.EspressoInk,
                )
            }
        }

        Text(
            text = "Tell us about your campus kitchen. An admin will review and approve your store before it goes live.",
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )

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
                OutlinedTextField(
                    value = uiState.name,
                    onValueChange = onNameChange,
                    label = { Text("Store name *") },
                    placeholder = { Text("e.g. Mama Efua Kitchen") },
                    isError = uiState.nameError != null,
                    supportingText = uiState.nameError?.let { error -> { Text(error) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.slug,
                    onValueChange = onSlugChange,
                    label = { Text("Store URL slug *") },
                    placeholder = { Text("mama-efua-kitchen") },
                    prefix = { Text("chowdash.app/") },
                    isError = uiState.slugError != null,
                    supportingText = {
                        Text(
                            text = uiState.slugError
                                ?: "Auto-generated from store name. You can customize it.",
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.description,
                    onValueChange = onDescriptionChange,
                    label = { Text("Description") },
                    placeholder = { Text("What dishes are you known for?") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Category tags",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.EspressoInk,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VendorApplicationViewModel.DEFAULT_CATEGORY_CHIPS.forEach { chip ->
                            val isSelected = uiState.selectedTags.any { it.equals(chip, ignoreCase = true) }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleTag(chip) },
                                label = { Text(chip) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ChowDashColors.EmberPrimary.copy(alpha = 0.16f),
                                    selectedLabelColor = ChowDashColors.EmberDark,
                                ),
                            )
                        }
                        customTags.forEach { customTag ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveTag(customTag) },
                                label = { Text(customTag) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Remove $customTag",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = uiState.customTagInput,
                            onValueChange = onCustomTagInputChange,
                            label = { Text("Add custom tag") },
                            placeholder = { Text("e.g. Waakye") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { onAddCustomTag() }),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onAddCustomTag,
                            enabled = uiState.customTagInput.isNotBlank(),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add tag",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = campusDropdownExpanded,
                    onExpandedChange = { campusDropdownExpanded = !campusDropdownExpanded },
                ) {
                    OutlinedTextField(
                        value = selectedLocationName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Campus location") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = campusDropdownExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = campusDropdownExpanded,
                        onDismissRequest = { campusDropdownExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Not specified") },
                            onClick = {
                                onCampusLocationSelected(null)
                                campusDropdownExpanded = false
                            },
                        )
                        uiState.campusLocations.forEach { location ->
                            DropdownMenuItem(
                                text = { Text(location.name) },
                                onClick = {
                                    onCampusLocationSelected(location.id)
                                    campusDropdownExpanded = false
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.addressNotes,
                    onValueChange = onAddressNotesChange,
                    label = { Text("Address / stall notes") },
                    placeholder = { Text("e.g. Cafeteria Pavilion Bay 2") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.phone,
                    onValueChange = onPhoneChange,
                    label = { Text("Contact phone *") },
                    placeholder = { Text("0241234567") },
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
                        "Submit Revised Application"
                    } else {
                        "Submit Store Application"
                    },
                    onClick = onSubmit,
                    loading = uiState.isSubmitting,
                )
            }
        }
    }
}
