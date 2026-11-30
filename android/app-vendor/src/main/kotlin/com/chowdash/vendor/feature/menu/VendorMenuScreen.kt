package com.chowdash.vendor.feature.menu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.formatPesewas
import com.chowdash.vendor.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorMenuScreen(
    viewModel: VendorMenuViewModel,
    storeName: String,
    onAddDish: () -> Unit,
    onEditDish: (Long) -> Unit,
    onManageOptions: (menuItemId: Long, itemName: String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<MenuCategory?>(null) }
    var deletingCategory by remember { mutableStateOf<MenuCategory?>(null) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh(silent = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        containerColor = ChowDashColors.CreamBackground,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddDish,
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
                        contentDescription = "Add dish",
                    )
                    Text(
                        text = "Add Dish",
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
            MenuHeader(
                storeName = storeName,
                dishCount = uiState.items.size,
                categoryCount = uiState.categories.size,
            )

            CategoryFilterBar(
                categories = uiState.categories,
                hasUncategorizedItems = uiState.hasUncategorizedItems,
                selectedFilter = uiState.selectedFilter,
                onSelectFilter = viewModel::selectFilter,
                onAddCategoryClick = { showCreateCategoryDialog = true },
            )

            if (uiState.actionErrorMessage != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ChowDashErrorBanner(
                        message = uiState.actionErrorMessage.orEmpty(),
                        onRetry = viewModel::dismissActionError,
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = { viewModel.refresh(silent = false) },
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

                    uiState.errorMessage != null && uiState.items.isEmpty() && uiState.categories.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ChowDashErrorBanner(
                                message = uiState.errorMessage.orEmpty(),
                                onRetry = { viewModel.refresh(silent = false) },
                            )
                        }
                    }

                    uiState.sections.isEmpty() -> {
                        EmptyMenuState(
                            onAddDish = onAddDish,
                            onAddCategory = { showCreateCategoryDialog = true },
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 92.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            uiState.sections.forEach { section ->
                                item(key = "header_${section.categoryId ?: "uncategorized"}") {
                                    MenuSectionHeader(
                                        section = section,
                                        isBusy = uiState.isCategorySubmitting,
                                        onEditCategory = { cat -> editingCategory = cat },
                                        onDeleteCategory = { cat -> deletingCategory = cat },
                                    )
                                }

                                if (section.items.isEmpty()) {
                                    item(key = "empty_${section.categoryId ?: "uncategorized"}") {
                                        Surface(
                                            shape = ChowDashShapeTokens.Card,
                                            color = ChowDashColors.CardSurface,
                                            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "No dishes in this category yet.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ChowDashColors.MutedInk,
                                                modifier = Modifier.padding(14.dp),
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        items = section.items,
                                        key = { item -> "dish_${item.id}" },
                                    ) { item ->
                                        VendorDishCard(
                                            item = item,
                                            optionGroupCount = uiState.optionGroupCountsByItemId[item.id] ?: 0,
                                            isToggling = item.id in uiState.togglingItemIds,
                                            onEditClick = { onEditDish(item.id) },
                                            onOptionsClick = { onManageOptions(item.id, item.name) },
                                            onToggleAvailability = { nextAvailable ->
                                                viewModel.toggleItemAvailability(item.id, nextAvailable)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateCategoryDialog) {
        CategoryEditorDialog(
            title = "New Category",
            confirmLabel = "Create",
            initialName = "",
            onDismiss = { showCreateCategoryDialog = false },
            onConfirm = { name ->
                showCreateCategoryDialog = false
                viewModel.createCategory(name)
            },
        )
    }

    editingCategory?.let { category ->
        CategoryEditorDialog(
            title = "Rename Category",
            confirmLabel = "Save",
            initialName = category.name,
            onDismiss = { editingCategory = null },
            onConfirm = { name ->
                editingCategory = null
                viewModel.updateCategory(
                    categoryId = category.id,
                    name = name,
                    sortOrder = category.sortOrder,
                    isActive = category.isActive,
                )
            },
        )
    }

    deletingCategory?.let { category ->
        AlertDialog(
            onDismissRequest = { deletingCategory = null },
            containerColor = ChowDashColors.CardSurface,
            title = {
                Text(
                    text = "Delete \"${category.name}\"?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
            },
            text = {
                Text(
                    text = "Dishes in this category will not be deleted — they will move to Uncategorized.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingCategory = null
                        viewModel.deleteCategory(category.id)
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
                TextButton(onClick = { deletingCategory = null }) {
                    Text("Cancel", color = ChowDashColors.MutedInk)
                }
            },
        )
    }
}

@Composable
private fun MenuHeader(
    storeName: String,
    dishCount: Int,
    categoryCount: Int,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Menu Manager",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
            Text(
                text = "$storeName • $dishCount ${if (dishCount == 1) "dish" else "dishes"} • $categoryCount ${if (categoryCount == 1) "category" else "categories"}",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryFilterBar(
    categories: List<MenuCategory>,
    hasUncategorizedItems: Boolean,
    selectedFilter: MenuCategoryFilter,
    onSelectFilter: (MenuCategoryFilter) -> Unit,
    onAddCategoryClick: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "filter_all") {
            FilterChip(
                selected = selectedFilter is MenuCategoryFilter.All,
                onClick = { onSelectFilter(MenuCategoryFilter.All) },
                label = { Text("All") },
                colors = menuFilterChipColors(),
            )
        }

        items(items = categories, key = { "filter_cat_${it.id}" }) { category ->
            FilterChip(
                selected = selectedFilter == MenuCategoryFilter.Category(category.id),
                onClick = { onSelectFilter(MenuCategoryFilter.Category(category.id)) },
                label = { Text(category.name) },
                colors = menuFilterChipColors(),
            )
        }

        if (hasUncategorizedItems) {
            item(key = "filter_uncategorized") {
                FilterChip(
                    selected = selectedFilter is MenuCategoryFilter.Uncategorized,
                    onClick = { onSelectFilter(MenuCategoryFilter.Uncategorized) },
                    label = { Text(VendorMenuUiState.UNCATEGORIZED_TITLE) },
                    colors = menuFilterChipColors(),
                )
            }
        }

        item(key = "add_category_chip") {
            AssistChip(
                onClick = onAddCategoryClick,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = "Category",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = ChowDashColors.CardSurface,
                    labelColor = ChowDashColors.EmberPrimary,
                    leadingIconContentColor = ChowDashColors.EmberPrimary,
                ),
                border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.5f)),
            )
        }
    }
}

@Composable
private fun menuFilterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = ChowDashColors.EmberPrimary,
    selectedLabelColor = ChowDashColors.CardSurface,
    containerColor = ChowDashColors.CardSurface,
    labelColor = ChowDashColors.EspressoInk,
)

@Composable
private fun MenuSectionHeader(
    section: VendorMenuSection,
    isBusy: Boolean,
    onEditCategory: (MenuCategory) -> Unit,
    onDeleteCategory: (MenuCategory) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusPillBadge(
                text = "${section.items.size}",
                containerColor = ChowDashColors.CreamSurfaceVariant,
                contentColor = ChowDashColors.MutedInk,
            )
        }

        val category = section.category
        if (category != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onEditCategory(category) },
                    enabled = !isBusy,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Rename ${category.name}",
                        tint = ChowDashColors.MutedInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { onDeleteCategory(category) },
                    enabled = !isBusy,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete ${category.name}",
                        tint = ChowDashColors.ErrorRed,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VendorDishCard(
    item: MenuItem,
    optionGroupCount: Int,
    isToggling: Boolean,
    onEditClick: () -> Unit,
    onOptionsClick: () -> Unit,
    onToggleAvailability: (Boolean) -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = item.name,
                    placeholder = painterResource(R.drawable.placeholder_food),
                    error = painterResource(R.drawable.placeholder_food),
                    fallback = painterResource(R.drawable.placeholder_food),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(ChowDashShapeTokens.Card),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EspressoInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.isPopular) {
                            StatusPillBadge(
                                text = "Popular",
                                containerColor = ChowDashColors.AmberBadgeBg,
                                contentColor = ChowDashColors.EspressoInk,
                            )
                        }
                    }

                    Text(
                        text = formatPesewas(item.pricePesewas),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberDark,
                    )

                    if (!item.description.isNullOrBlank()) {
                        Text(
                            text = item.description.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onOptionsClick,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = ChowDashColors.EspressoInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (optionGroupCount > 0) "Options ($optionGroupCount)" else "Options",
                        style = MaterialTheme.typography.labelMedium,
                        color = ChowDashColors.EspressoInk,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (item.isAvailable) "Available" else "Sold out",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (item.isAvailable) {
                            ChowDashColors.SuccessGreen
                        } else {
                            ChowDashColors.ErrorRed
                        },
                    )
                    Switch(
                        checked = item.isAvailable,
                        onCheckedChange = onToggleAvailability,
                        enabled = !isToggling,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ChowDashColors.CardSurface,
                            checkedTrackColor = ChowDashColors.SuccessGreen,
                            uncheckedThumbColor = ChowDashColors.CardSurface,
                            uncheckedTrackColor = ChowDashColors.CreamSurfaceVariant,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyMenuState(
    onAddDish: () -> Unit,
    onAddCategory: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.RestaurantMenu,
            contentDescription = null,
            tint = ChowDashColors.MutedInk.copy(alpha = 0.6f),
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Build your campus menu",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ChowDashColors.EspressoInk,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Create categories and add dishes with photos, pricing, and custom option groups.",
            style = MaterialTheme.typography.bodyMedium,
            color = ChowDashColors.MutedInk,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onAddCategory,
                shape = ChowDashShapeTokens.Pill,
            ) {
                Text("+ Category")
            }
            Button(
                onClick = onAddDish,
                shape = ChowDashShapeTokens.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                Text("+ Add Dish")
            }
        }
    }
}

@Composable
private fun CategoryEditorDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChowDashColors.CardSurface,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Category name") },
                placeholder = { Text("e.g. Rice Dishes, Drinks") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.EmberPrimary,
                    contentColor = ChowDashColors.CardSurface,
                ),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ChowDashColors.MutedInk)
            }
        },
    )
}
