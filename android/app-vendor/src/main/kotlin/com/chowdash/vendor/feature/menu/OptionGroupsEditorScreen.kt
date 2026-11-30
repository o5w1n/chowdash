package com.chowdash.vendor.feature.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.model.formatPesewasAsCediInput

private sealed interface GroupDialogState {
    data object Creating : GroupDialogState
    data class Editing(val group: ItemOptionGroup) : GroupDialogState
}

private sealed interface OptionDialogState {
    data class Creating(val optionGroupId: Long) : OptionDialogState
    data class Editing(val optionGroupId: Long, val option: ItemOption) : OptionDialogState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionGroupsEditorScreen(
    viewModel: OptionGroupsEditorViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var groupDialogState by remember { mutableStateOf<GroupDialogState?>(null) }
    var optionDialogState by remember { mutableStateOf<OptionDialogState?>(null) }
    var deletingGroup by remember { mutableStateOf<ItemOptionGroup?>(null) }

    Scaffold(
        containerColor = ChowDashColors.CreamBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Option Groups",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EspressoInk,
                        )
                        Text(
                            text = uiState.itemName,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    viewModel.clearFormError()
                    groupDialogState = GroupDialogState.Creating
                },
                containerColor = ChowDashColors.EmberPrimary,
                contentColor = ChowDashColors.CardSurface,
                shape = ChowDashShapeTokens.Pill,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add group",
                    )
                    Text(
                        text = "Add Group",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ChowDashColors.CreamBackground),
        ) {
            if (uiState.actionErrorMessage != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ChowDashErrorBanner(
                        message = uiState.actionErrorMessage.orEmpty(),
                        onRetry = viewModel::dismissActionError,
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    uiState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                        }
                    }

                    uiState.errorMessage != null && uiState.groups.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ChowDashErrorBanner(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = viewModel::refresh,
                            )
                        }
                    }

                    uiState.groups.isEmpty() -> {
                        EmptyOptionGroupsState(
                            onAddGroup = {
                                viewModel.clearFormError()
                                groupDialogState = GroupDialogState.Creating
                            },
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 92.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(items = uiState.groups, key = { it.id }) { group ->
                                OptionGroupCard(
                                    group = group,
                                    options = uiState.optionsByGroupId[group.id].orEmpty(),
                                    togglingOptionIds = uiState.togglingOptionIds,
                                    isBusy = uiState.isSaving,
                                    onEditGroup = {
                                        viewModel.clearFormError()
                                        groupDialogState = GroupDialogState.Editing(group)
                                    },
                                    onDeleteGroup = { deletingGroup = group },
                                    onAddOption = {
                                        viewModel.clearFormError()
                                        optionDialogState = OptionDialogState.Creating(group.id)
                                    },
                                    onEditOption = { option ->
                                        viewModel.clearFormError()
                                        optionDialogState = OptionDialogState.Editing(group.id, option)
                                    },
                                    onToggleOptionAvailable = viewModel::toggleOptionAvailable,
                                    onDeleteOption = { option ->
                                        viewModel.deleteOption(group.id, option.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    groupDialogState?.let { dialog ->
        val editing = (dialog as? GroupDialogState.Editing)?.group
        OptionGroupFormDialog(
            initialGroup = editing,
            isSaving = uiState.isSaving,
            errorMessage = uiState.formErrorMessage,
            onDismiss = {
                viewModel.clearFormError()
                groupDialogState = null
            },
            onSave = { name, isRequired, minSelect, maxSelect ->
                viewModel.saveOptionGroup(
                    editingGroupId = editing?.id,
                    name = name,
                    isRequired = isRequired,
                    minSelect = minSelect,
                    maxSelect = maxSelect,
                    sortOrder = editing?.sortOrder,
                    onSuccess = { groupDialogState = null },
                )
            },
        )
    }

    optionDialogState?.let { dialog ->
        val (groupId, editingOption) = when (dialog) {
            is OptionDialogState.Creating -> dialog.optionGroupId to null
            is OptionDialogState.Editing -> dialog.optionGroupId to dialog.option
        }
        OptionFormDialog(
            initialOption = editingOption,
            isSaving = uiState.isSaving,
            errorMessage = uiState.formErrorMessage,
            onDismiss = {
                viewModel.clearFormError()
                optionDialogState = null
            },
            onSave = { name, priceDeltaInput, isDefault, isAvailable ->
                viewModel.saveOption(
                    optionGroupId = groupId,
                    editingOptionId = editingOption?.id,
                    name = name,
                    priceDeltaInput = priceDeltaInput,
                    isDefault = isDefault,
                    isAvailable = isAvailable,
                    sortOrder = editingOption?.sortOrder,
                    onSuccess = { optionDialogState = null },
                )
            },
        )
    }

    deletingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            containerColor = ChowDashColors.CardSurface,
            title = {
                Text(
                    text = "Delete \"${group.name}\"?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
            },
            text = {
                Text(
                    text = "All options inside this group will also be removed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingGroup = null
                        viewModel.deleteOptionGroup(group.id)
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
                TextButton(onClick = { deletingGroup = null }) {
                    Text("Cancel", color = ChowDashColors.MutedInk)
                }
            },
        )
    }
}

@Composable
private fun OptionGroupCard(
    group: ItemOptionGroup,
    options: List<ItemOption>,
    togglingOptionIds: Set<Long>,
    isBusy: Boolean,
    onEditGroup: () -> Unit,
    onDeleteGroup: () -> Unit,
    onAddOption: () -> Unit,
    onEditOption: (ItemOption) -> Unit,
    onToggleOptionAvailable: (ItemOption, Boolean) -> Unit,
    onDeleteOption: (ItemOption) -> Unit,
) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EspressoInk,
                        )
                        StatusPillBadge(
                            text = if (group.isRequired) "Required" else "Optional",
                            containerColor = if (group.isRequired) {
                                ChowDashColors.EmberPrimary.copy(alpha = 0.14f)
                            } else {
                                ChowDashColors.CreamSurfaceVariant
                            },
                            contentColor = if (group.isRequired) {
                                ChowDashColors.EmberDark
                            } else {
                                ChowDashColors.MutedInk
                            },
                        )
                    }
                    Text(
                        text = "Select ${group.minSelect} to ${group.maxSelect}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEditGroup, enabled = !isBusy) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit ${group.name}",
                            tint = ChowDashColors.MutedInk,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDeleteGroup, enabled = !isBusy) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete ${group.name}",
                            tint = ChowDashColors.ErrorRed,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (options.isEmpty()) {
                Text(
                    text = "No choices yet. Add at least one option.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { index, option ->
                        if (index > 0) {
                            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
                        }
                        OptionRow(
                            option = option,
                            isToggling = option.id in togglingOptionIds,
                            isBusy = isBusy,
                            onEdit = { onEditOption(option) },
                            onDelete = { onDeleteOption(option) },
                            onToggleAvailable = { nextAvailable ->
                                onToggleOptionAvailable(option, nextAvailable)
                            },
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onAddOption,
                enabled = !isBusy,
                shape = ChowDashShapeTokens.Pill,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Option")
            }
        }
    }
}

@Composable
private fun OptionRow(
    option: ItemOption,
    isToggling: Boolean,
    isBusy: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleAvailable: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = option.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (option.isDefault) {
                    StatusPillBadge(
                        text = "Default",
                        containerColor = ChowDashColors.AmberBadgeBg,
                        contentColor = ChowDashColors.EspressoInk,
                    )
                }
            }
            Text(
                text = if (option.priceDeltaPesewas > 0) {
                    "+${formatPesewas(option.priceDeltaPesewas)}"
                } else {
                    "No extra charge"
                },
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.EmberDark,
                fontWeight = FontWeight.Medium,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = option.isAvailable,
                onCheckedChange = onToggleAvailable,
                enabled = !isToggling && !isBusy,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ChowDashColors.CardSurface,
                    checkedTrackColor = ChowDashColors.SuccessGreen,
                    uncheckedThumbColor = ChowDashColors.CardSurface,
                    uncheckedTrackColor = ChowDashColors.CreamSurfaceVariant,
                ),
            )
            IconButton(onClick = onEdit, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit ${option.name}",
                    tint = ChowDashColors.MutedInk,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onDelete, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete ${option.name}",
                    tint = ChowDashColors.ErrorRed,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyOptionGroupsState(onAddGroup: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Tune,
            contentDescription = null,
            tint = ChowDashColors.MutedInk.copy(alpha = 0.6f),
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "No option groups yet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ChowDashColors.EspressoInk,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Add customization groups like Protein, Spice Level, or Extras.",
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onAddGroup,
            shape = ChowDashShapeTokens.Pill,
            colors = ButtonDefaults.buttonColors(
                containerColor = ChowDashColors.EmberPrimary,
                contentColor = ChowDashColors.CardSurface,
            ),
        ) {
            Text("+ Add Option Group")
        }
    }
}

@Composable
private fun OptionGroupFormDialog(
    initialGroup: ItemOptionGroup?,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, isRequired: Boolean, minSelect: Int, maxSelect: Int) -> Unit,
) {
    var name by remember(initialGroup) { mutableStateOf(initialGroup?.name.orEmpty()) }
    var isRequired by remember(initialGroup) { mutableStateOf(initialGroup?.isRequired ?: false) }
    var minSelectInput by remember(initialGroup) {
        mutableStateOf((initialGroup?.minSelect ?: 0).toString())
    }
    var maxSelectInput by remember(initialGroup) {
        mutableStateOf((initialGroup?.maxSelect ?: 1).toString())
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = ChowDashColors.CardSurface,
        title = {
            Text(
                text = if (initialGroup == null) "New Option Group" else "Edit Option Group",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name *") },
                    placeholder = { Text("e.g. Protein, Extras") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Required selection",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                    )
                    Switch(
                        checked = isRequired,
                        onCheckedChange = { checked ->
                            isRequired = checked
                            if (checked && (minSelectInput.toIntOrNull() ?: 0) < 1) {
                                minSelectInput = "1"
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ChowDashColors.CardSurface,
                            checkedTrackColor = ChowDashColors.EmberPrimary,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = minSelectInput,
                        onValueChange = { minSelectInput = it.filter(Char::isDigit) },
                        label = { Text("Min") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxSelectInput,
                        onValueChange = { maxSelectInput = it.filter(Char::isDigit) },
                        label = { Text("Max") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.ErrorRed,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minSelect = minSelectInput.toIntOrNull() ?: -1
                    val maxSelect = maxSelectInput.toIntOrNull() ?: 0
                    onSave(name, isRequired, minSelect, maxSelect)
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                Text(if (initialGroup == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel", color = ChowDashColors.MutedInk)
            }
        },
    )
}

@Composable
private fun OptionFormDialog(
    initialOption: ItemOption?,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, priceDeltaInput: String, isDefault: Boolean, isAvailable: Boolean) -> Unit,
) {
    var name by remember(initialOption) { mutableStateOf(initialOption?.name.orEmpty()) }
    var priceDeltaInput by remember(initialOption) {
        mutableStateOf(
            if (initialOption != null) {
                formatPesewasAsCediInput(initialOption.priceDeltaPesewas)
            } else {
                "0.00"
            },
        )
    }
    var isDefault by remember(initialOption) { mutableStateOf(initialOption?.isDefault ?: false) }
    var isAvailable by remember(initialOption) { mutableStateOf(initialOption?.isAvailable ?: true) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = ChowDashColors.CardSurface,
        title = {
            Text(
                text = if (initialOption == null) "Add Option" else "Edit Option",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Option Name *") },
                    placeholder = { Text("e.g. Grilled Chicken") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = priceDeltaInput,
                    onValueChange = { priceDeltaInput = it },
                    label = { Text("Add-on Price (+GH₵)") },
                    prefix = { Text("+GH₵ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Pre-selected default",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                    )
                    Switch(
                        checked = isDefault,
                        onCheckedChange = { isDefault = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ChowDashColors.CardSurface,
                            checkedTrackColor = ChowDashColors.EmberPrimary,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Available",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                    )
                    Switch(
                        checked = isAvailable,
                        onCheckedChange = { isAvailable = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ChowDashColors.CardSurface,
                            checkedTrackColor = ChowDashColors.SuccessGreen,
                        ),
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.ErrorRed,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, priceDeltaInput, isDefault, isAvailable) },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                Text(if (initialOption == null) "Add" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel", color = ChowDashColors.MutedInk)
            }
        },
    )
}
