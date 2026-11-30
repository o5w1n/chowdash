package com.chowdash.vendor.feature.menu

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.vendor.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MenuItemEditorScreen(
    viewModel: MenuItemEditorViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadPickedPhoto(uri.toString())
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                MenuItemEditorEvent.Saved,
                MenuItemEditorEvent.Deleted,
                -> onNavigateBack()
            }
        }
    }

    Scaffold(
        containerColor = ChowDashColors.CreamBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.isEditMode) "Edit Dish" else "Add Dish",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = ChowDashColors.EspressoInk,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ChowDashColors.CardSurface,
                ),
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (uiState.errorMessage != null) {
                ChowDashErrorBanner(
                    message = uiState.errorMessage.orEmpty(),
                    onRetry = viewModel::reload,
                )
            }

            if (uiState.deleteErrorMessage != null) {
                ChowDashErrorBanner(
                    message = uiState.deleteErrorMessage.orEmpty(),
                    onRetry = viewModel::dismissErrors,
                )
            }

            // Dish photo card
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.CardSurface,
                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Dish Photo",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(ChowDashShapeTokens.Card)
                            .background(ChowDashColors.CreamSurfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = uiState.imageUrl,
                            contentDescription = uiState.name.ifBlank { "Dish photo" },
                            placeholder = painterResource(R.drawable.placeholder_food),
                            error = painterResource(R.drawable.placeholder_food),
                            fallback = painterResource(R.drawable.placeholder_food),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (uiState.isUploadingPhoto) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ChowDashColors.EspressoInk.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = ChowDashColors.CardSurface)
                            }
                        }
                    }

                    if (uiState.photoError != null) {
                        Text(
                            text = uiState.photoError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.ErrorRed,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !uiState.isUploadingPhoto && !uiState.isSaving,
                            shape = ChowDashShapeTokens.Pill,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (uiState.imageUrl == null) "Choose Photo" else "Replace Photo")
                        }

                        if (uiState.imageUrl != null) {
                            TextButton(
                                onClick = viewModel::removePhoto,
                                enabled = !uiState.isUploadingPhoto && !uiState.isSaving,
                            ) {
                                Text("Remove", color = ChowDashColors.ErrorRed)
                            }
                        }
                    }
                }
            }

            // Dish details card
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.CardSurface,
                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.name,
                        onValueChange = viewModel::onNameChange,
                        label = { Text("Dish Name *") },
                        placeholder = { Text("e.g. Party Jollof") },
                        isError = uiState.nameError != null,
                        supportingText = uiState.nameError?.let { error -> { Text(error) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = uiState.description,
                        onValueChange = viewModel::onDescriptionChange,
                        label = { Text("Description") },
                        placeholder = { Text("Short description of ingredients or portion") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = uiState.priceInput,
                        onValueChange = viewModel::onPriceInputChange,
                        label = { Text("Price (GH₵) *") },
                        placeholder = { Text("25.00") },
                        prefix = { Text("GH₵ ") },
                        isError = uiState.priceError != null,
                        supportingText = uiState.priceError?.let { error -> { Text(error) } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Category",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = ChowDashColors.EspressoInk,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = uiState.categoryId == null,
                                onClick = { viewModel.onCategorySelect(null) },
                                label = { Text(VendorMenuUiState.UNCATEGORIZED_TITLE) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ChowDashColors.EmberPrimary,
                                    selectedLabelColor = ChowDashColors.CardSurface,
                                ),
                            )
                            uiState.categories.forEach { category ->
                                FilterChip(
                                    selected = uiState.categoryId == category.id,
                                    onClick = { viewModel.onCategorySelect(category.id) },
                                    label = { Text(category.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ChowDashColors.EmberPrimary,
                                        selectedLabelColor = ChowDashColors.CardSurface,
                                    ),
                                )
                            }
                        }
                    }

                    ToggleRow(
                        title = "Popular Dish",
                        subtitle = "Highlights this dish with a Popular badge on your storefront.",
                        checked = uiState.isPopular,
                        onCheckedChange = viewModel::onPopularChange,
                    )

                    ToggleRow(
                        title = "Available for Ordering",
                        subtitle = "Turn off to mark this dish Sold out immediately.",
                        checked = uiState.isAvailable,
                        onCheckedChange = viewModel::onAvailableChange,
                    )
                }
            }

            Button(
                onClick = viewModel::save,
                enabled = !uiState.isSaving && !uiState.isDeleting && !uiState.isUploadingPhoto,
                shape = ChowDashShapeTokens.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = ChowDashColors.CardSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp),
            ) {
                if (uiState.isSaving) {
                    CircularProgressIndicator(
                        color = ChowDashColors.CardSurface,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        text = if (uiState.isEditMode) "Save Changes" else "Add Dish to Menu",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (uiState.isEditMode) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !uiState.isDeleting && !uiState.isSaving,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ChowDashColors.ErrorRed,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    if (uiState.isDeleting) {
                        CircularProgressIndicator(
                            color = ChowDashColors.ErrorRed,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Delete Dish", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = ChowDashColors.CardSurface,
            title = {
                Text(
                    text = "Delete Dish?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
            },
            text = {
                Text(
                    text = "This permanently removes \"${uiState.name}\" and its option groups. If it has past orders, mark it Sold out instead.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteItem()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChowDashColors.ErrorRed,
                        contentColor = ChowDashColors.CardSurface,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = ChowDashColors.MutedInk)
                }
            },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ChowDashColors.CardSurface,
                checkedTrackColor = ChowDashColors.EmberPrimary,
                uncheckedThumbColor = ChowDashColors.CardSurface,
                uncheckedTrackColor = ChowDashColors.CreamSurfaceVariant,
            ),
        )
    }
}
