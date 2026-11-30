package com.chowdash.customer.feature.store

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.formatPesewas
import com.chowdash.customer.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemOptionSheet(
    viewModel: ItemOptionViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ItemOptionEffect.AddedToCart -> onDismiss()
                is ItemOptionEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        modifier = modifier,
        shape = ChowDashShapeTokens.BottomSheet,
        containerColor = ChowDashColors.CreamBackground,
        contentColor = ChowDashColors.EspressoInk,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "dish_hero") {
                        DishHeroHeader(
                            imageUrl = uiState.menuItem.imageUrl,
                            name = uiState.menuItem.name,
                            onDismiss = onDismiss,
                        )
                    }

                    item(key = "dish_summary") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = uiState.menuItem.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EspressoInk,
                            )
                            val description = uiState.menuItem.description?.takeIf { it.isNotBlank() }
                            if (description != null) {
                                Text(
                                    text = description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ChowDashColors.MutedInk,
                                )
                            }
                            Text(
                                text = formatPesewas(uiState.menuItem.pricePesewas),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EmberDark,
                            )
                        }
                    }

                    uiState.groups.forEach { groupModel ->
                        val groupId = groupModel.group.id
                        val selectedIds = uiState.selectedOptionIdsByGroup[groupId].orEmpty()

                        item(key = "group_header_$groupId") {
                            OptionGroupHeader(
                                groupModel = groupModel,
                                hasValidationError = groupId in uiState.invalidGroupIds,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }

                        items(
                            items = groupModel.options,
                            key = { option -> "opt_${groupId}_${option.id}" },
                        ) { option ->
                            val isSelected = option.id in selectedIds
                            val maxReached = !groupModel.isSingleSelect &&
                                !isSelected &&
                                selectedIds.size >= groupModel.group.maxSelect

                            OptionSelectionRow(
                                option = option,
                                isSingleSelect = groupModel.isSingleSelect,
                                isSelected = isSelected,
                                isMaxReached = maxReached,
                                onClick = { viewModel.toggleOption(groupId, option.id) },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }

                    item(key = "special_instructions") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Special instructions",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EspressoInk,
                            )
                            OutlinedTextField(
                                value = uiState.specialInstructions,
                                onValueChange = viewModel::onSpecialInstructionsChange,
                                placeholder = { Text("Add a note for the kitchen (optional)") },
                                supportingText = {
                                    Text("${uiState.specialInstructions.length}/$MAX_SPECIAL_INSTRUCTIONS_LENGTH")
                                },
                                maxLines = 3,
                                shape = ChowDashShapeTokens.Card,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ChowDashColors.CardSurface,
                                    unfocusedContainerColor = ChowDashColors.CardSurface,
                                    focusedBorderColor = ChowDashColors.EmberPrimary,
                                    unfocusedBorderColor = ChowDashColors.CreamSurfaceVariant,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

                ItemOptionBottomBar(
                    quantity = uiState.quantity,
                    addToOrderLabel = uiState.addToOrderLabel,
                    isAddEnabled = uiState.isAddEnabled,
                    isSubmitting = uiState.isSubmitting,
                    onDecrement = viewModel::decrementQuantity,
                    onIncrement = viewModel::incrementQuantity,
                    onAddClick = viewModel::addToCart,
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    uiState.vendorConflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = viewModel::dismissVendorConflict,
            containerColor = ChowDashColors.CardSurface,
            titleContentColor = ChowDashColors.EspressoInk,
            textContentColor = ChowDashColors.MutedInk,
            title = {
                Text(
                    text = "Start a new cart?",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = "Start a new cart with ${conflict.newVendorName}? Your items from ${conflict.existingVendorName} will be cleared.",
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissVendorConflict) {
                    Text(
                        text = "Cancel",
                        color = ChowDashColors.MutedInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmVendorConflict) {
                    Text(
                        text = "Start new cart",
                        color = ChowDashColors.EmberPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
        )
    }
}

@Composable
private fun DishHeroHeader(
    imageUrl: String?,
    name: String,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
    ) {
        val placeholder = painterResource(R.drawable.placeholder_food)
        AsyncImage(
            model = imageUrl?.takeIf { it.isNotBlank() },
            contentDescription = name,
            placeholder = placeholder,
            error = placeholder,
            fallback = placeholder,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = ChowDashColors.CardSurface.copy(alpha = 0.94f),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = ChowDashColors.EspressoInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionGroupHeader(
    groupModel: OptionGroupUiModel,
    hasValidationError: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = groupModel.group.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusPillBadge(
                text = if (groupModel.isRequiredEffective) "Required" else "Optional",
                containerColor = when {
                    hasValidationError -> ChowDashColors.ErrorRed.copy(alpha = 0.14f)
                    groupModel.isRequiredEffective -> ChowDashColors.EmberPrimary.copy(alpha = 0.14f)
                    else -> ChowDashColors.CreamSurfaceVariant
                },
                contentColor = when {
                    hasValidationError -> ChowDashColors.ErrorRed
                    groupModel.isRequiredEffective -> ChowDashColors.EmberDark
                    else -> ChowDashColors.MutedInk
                },
            )
        }
        if (!groupModel.isSingleSelect) {
            Text(
                text = "Select up to ${groupModel.group.maxSelect}",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}

@Composable
private fun OptionSelectionRow(
    option: ItemOption,
    isSingleSelect: Boolean,
    isSelected: Boolean,
    isMaxReached: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEnabled = option.isAvailable && (!isMaxReached || isSelected)
    val rowAlpha = if (option.isAvailable) 1f else 0.5f

    Surface(
        onClick = onClick,
        enabled = isEnabled,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) ChowDashColors.EmberPrimary else ChowDashColors.CreamSurfaceVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .alpha(rowAlpha),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isSingleSelect) {
                RadioButton(
                    selected = isSelected,
                    onClick = null,
                    enabled = isEnabled,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = ChowDashColors.EmberPrimary,
                        unselectedColor = ChowDashColors.MutedInk,
                    ),
                )
            } else {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = null,
                    enabled = isEnabled,
                    colors = CheckboxDefaults.colors(
                        checkedColor = ChowDashColors.EmberPrimary,
                        uncheckedColor = ChowDashColors.MutedInk,
                    ),
                )
            }

            Text(
                text = option.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = ChowDashColors.EspressoInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (!option.isAvailable) {
                StatusPillBadge(
                    text = "Sold out",
                    containerColor = ChowDashColors.CreamSurfaceVariant,
                    contentColor = ChowDashColors.MutedInk,
                )
            } else {
                val priceTag = if (option.priceDeltaPesewas == 0) {
                    "(included)"
                } else {
                    "(+${formatPesewas(option.priceDeltaPesewas)})"
                }
                Text(
                    text = priceTag,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (option.priceDeltaPesewas == 0) ChowDashColors.MutedInk else ChowDashColors.EspressoInk,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ItemOptionBottomBar(
    quantity: Int,
    addToOrderLabel: String,
    isAddEnabled: Boolean,
    isSubmitting: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onAddClick: () -> Unit,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChowDashColors.CardSurface)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Quantity",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )

                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = ChowDashColors.CreamBackground,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = onDecrement,
                            enabled = quantity > 1 && !isSubmitting,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Remove,
                                contentDescription = "Decrease quantity",
                                tint = if (quantity > 1) ChowDashColors.EspressoInk else ChowDashColors.MutedInk,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Text(
                            text = quantity.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EspressoInk,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )

                        IconButton(
                            onClick = onIncrement,
                            enabled = !isSubmitting,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Increase quantity",
                                tint = ChowDashColors.EspressoInk,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            ChowDashPrimaryButton(
                text = addToOrderLabel,
                onClick = onAddClick,
                enabled = isAddEnabled,
                loading = isSubmitting,
            )
        }
    }
}
