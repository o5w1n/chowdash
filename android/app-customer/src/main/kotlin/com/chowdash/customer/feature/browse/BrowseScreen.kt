package com.chowdash.customer.feature.browse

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.components.StoreRatingMetaRow
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.customer.R
import com.chowdash.customer.feature.home.CategoryChipsRow

@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    onOpenVendor: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BrowseScreenContent(
        uiState = uiState,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSelectCategory = viewModel::selectCategory,
        onToggleOpenNow = viewModel::toggleOpenNow,
        onToggleLowestFee = viewModel::toggleLowestFee,
        onOpenVendor = onOpenVendor,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
private fun BrowseScreenContent(
    uiState: BrowseUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onToggleOpenNow: () -> Unit,
    onToggleLowestFee: () -> Unit,
    onOpenVendor: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Browse Kitchens",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search kitchens, tags, or dishes...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ChowDashColors.MutedInk,
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                                tint = ChowDashColors.MutedInk,
                            )
                        }
                    }
                },
                singleLine = true,
                shape = ChowDashShapeTokens.Pill,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ChowDashColors.CardSurface,
                    unfocusedContainerColor = ChowDashColors.CardSurface,
                    focusedBorderColor = ChowDashColors.EmberPrimary,
                    unfocusedBorderColor = ChowDashColors.CreamSurfaceVariant,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        CategoryChipsRow(
            categories = uiState.categories,
            selectedCategory = uiState.selectedCategory,
            onSelectCategory = onSelectCategory,
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "open_now") {
                QuickFilterChip(
                    label = "Open now",
                    selected = uiState.openNowOnly,
                    onClick = onToggleOpenNow,
                )
            }
            item(key = "lowest_fee") {
                QuickFilterChip(
                    label = "Lowest fee",
                    selected = uiState.lowestFeeFirst,
                    onClick = onToggleLowestFee,
                )
            }
        }

        if (uiState.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.errorMessage != null) {
                item(key = "error") {
                    ChowDashErrorBanner(
                        message = uiState.errorMessage,
                        onRetry = onRetry,
                    )
                }
            }

            if (uiState.results.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        shape = ChowDashShapeTokens.Card,
                        color = ChowDashColors.CardSurface,
                        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No matching kitchens or dishes found. Try clearing filters or searching another term.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ChowDashColors.MutedInk,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(
                    items = uiState.results,
                    key = { it.vendor.id },
                ) { item ->
                    BrowseVendorRowCard(
                        item = item,
                        fulfillmentMode = uiState.fulfillmentMode,
                        onClick = { onOpenVendor(item.vendor.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Pill,
        color = if (selected) ChowDashColors.AmberBadgeBg else ChowDashColors.CardSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.CreamSurfaceVariant,
        ),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = ChowDashColors.EspressoInk,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BrowseVendorRowCard(
    item: BrowseVendorItem,
    fulfillmentMode: FulfillmentMode,
    onClick: () -> Unit,
) {
    val vendor = item.vendor
    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val placeholder = painterResource(R.drawable.placeholder_food)
            AsyncImage(
                model = vendor.coverImageUrl?.takeIf { it.isNotBlank() },
                contentDescription = vendor.name,
                placeholder = placeholder,
                error = placeholder,
                fallback = placeholder,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(84.dp)
                    .clip(ChowDashShapeTokens.Card),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = vendor.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!vendor.isOpen) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusPillBadge(
                            text = "Closed",
                            containerColor = ChowDashColors.CreamSurfaceVariant,
                            contentColor = ChowDashColors.MutedInk,
                        )
                    } else if (fulfillmentMode == FulfillmentMode.PICKUP || item.deliveryFeePesewas == 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusPillBadge(
                            text = if (fulfillmentMode == FulfillmentMode.PICKUP) "Pickup" else "Free",
                            containerColor = ChowDashColors.AmberBadgeBg,
                            contentColor = ChowDashColors.EspressoInk,
                        )
                    }
                }

                if (vendor.categoryTags.isNotEmpty()) {
                    Text(
                        text = vendor.categoryTags.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.matchingDishNames.isNotEmpty()) {
                    Text(
                        text = "Matches: ${item.matchingDishNames.take(3).joinToString(", ")}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ChowDashColors.EmberDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                StoreRatingMetaRow(
                    ratingAvg = vendor.ratingAvg,
                    ratingCount = vendor.ratingCount,
                    prepMin = vendor.prepTimeMin,
                    prepMax = vendor.prepTimeMax,
                    feeLabel = item.deliveryFeeLabel,
                )
            }
        }
    }
}
