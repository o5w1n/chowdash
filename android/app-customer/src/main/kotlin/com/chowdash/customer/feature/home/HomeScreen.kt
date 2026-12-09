package com.chowdash.customer.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.DeliveryPickupToggle
import com.chowdash.core.designsystem.components.SectionHeader
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.components.StoreRatingMetaRow
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.VendorSummary
import com.chowdash.customer.R
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenBrowse: () -> Unit,
    onOpenVendor: (Long) -> Unit,
    onNavigateToAuth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HomeEffect.RequireAuth -> onNavigateToAuth()
                is HomeEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        HomeScreenContent(
            uiState = uiState,
            onOpenLocationSheet = viewModel::openLocationSheet,
            onFulfillmentModeSelected = viewModel::setFulfillmentMode,
            onOpenBrowse = onOpenBrowse,
            onSelectCategory = viewModel::selectCategory,
            onOpenVendor = onOpenVendor,
            onToggleFavorite = viewModel::toggleFavorite,
            onRetry = viewModel::refresh,
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    if (uiState.isLocationSheetOpen) {
        CampusLocationPickerSheet(
            zones = uiState.zones,
            locationsByZone = uiState.locationsByZone,
            selectedLocationId = uiState.selectedLocation?.id,
            fulfillmentMode = uiState.fulfillmentMode,
            onSelectLocation = viewModel::selectLocation,
            onDismiss = viewModel::dismissLocationSheet,
        )
    }
}

@Composable
private fun HomeScreenContent(
    uiState: HomeUiState,
    onOpenLocationSheet: () -> Unit,
    onFulfillmentModeSelected: (FulfillmentMode) -> Unit,
    onOpenBrowse: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onOpenVendor: (Long) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onRetry: () -> Unit,
) {
    if (uiState.isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
        }
        return
    }

    val popularPairs = remember(uiState.popularVendors) {
        uiState.popularVendors.chunked(2)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "top_bar") {
            HomeTopBar(
                selectedLocation = uiState.selectedLocation,
                fulfillmentMode = uiState.fulfillmentMode,
                onOpenLocationSheet = onOpenLocationSheet,
                onFulfillmentModeSelected = onFulfillmentModeSelected,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        item(key = "greeting") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Akwaaba! \uD83D\uDC4B",
                    style = MaterialTheme.typography.titleMedium,
                    color = ChowDashColors.MutedInk,
                )
                Text(
                    text = "What are you craving today?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = ChowDashColors.EspressoInk,
                )
            }
        }

        item(key = "hero_banner") {
            HomeHeroBanner(
                onOrderNow = onOpenBrowse,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        item(key = "search_trigger") {
            HomeSearchBarTrigger(
                onClick = onOpenBrowse,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        item(key = "category_chips") {
            CategoryChipsRow(
                categories = uiState.categories,
                selectedCategory = uiState.selectedCategory,
                onSelectCategory = onSelectCategory,
            )
        }

        if (uiState.errorMessage != null) {
            item(key = "error_banner") {
                ChowDashErrorBanner(
                    message = uiState.errorMessage,
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        if (uiState.featuredVendors.isNotEmpty()) {
            item(key = "featured_header") {
                SectionHeader(
                    title = "Featured",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            item(key = "featured_carousel") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(
                        items = uiState.featuredVendors,
                        key = { it.id },
                    ) { vendor ->
                        FeaturedVendorCard(
                            vendor = vendor,
                            isFavorite = vendor.id in uiState.favoriteVendorIds,
                            fulfillmentMode = uiState.fulfillmentMode,
                            deliveryFeePesewas = uiState.displayedDeliveryFeePesewas,
                            deliveryFeeLabel = uiState.displayedDeliveryFeeLabel,
                            onClick = { onOpenVendor(vendor.id) },
                            onToggleFavorite = { onToggleFavorite(vendor.id) },
                        )
                    }
                }
            }
        }

        // Popular lists only kitchens not already shown under Featured, so no
        // store appears twice. The section is hidden when nothing is left.
        if (popularPairs.isNotEmpty()) {
            item(key = "popular_header") {
                SectionHeader(
                    title = if (uiState.featuredVendors.isEmpty()) "Popular near you" else "More kitchens",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        if (popularPairs.isEmpty() && uiState.featuredVendors.isEmpty()) {
            item(key = "empty_vendors") {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CardSurface,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Text(
                        text = if (uiState.selectedCategory == "All") {
                            "No kitchens available right now. Check back soon!"
                        } else {
                            "No kitchens match \"${uiState.selectedCategory}\" right now."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else if (popularPairs.isNotEmpty()) {
            items(
                items = popularPairs,
                key = { row -> row.joinToString("-") { it.id.toString() } },
            ) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { vendor ->
                        PopularVendorGridCard(
                            vendor = vendor,
                            isFavorite = vendor.id in uiState.favoriteVendorIds,
                            fulfillmentMode = uiState.fulfillmentMode,
                            deliveryFeePesewas = uiState.displayedDeliveryFeePesewas,
                            deliveryFeeLabel = uiState.displayedDeliveryFeeLabel,
                            onClick = { onOpenVendor(vendor.id) },
                            onToggleFavorite = { onToggleFavorite(vendor.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    selectedLocation: CampusLocation?,
    fulfillmentMode: FulfillmentMode,
    onOpenLocationSheet: () -> Unit,
    onFulfillmentModeSelected: (FulfillmentMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onOpenLocationSheet,
            shape = ChowDashShapeTokens.Pill,
            color = ChowDashColors.CardSurface,
            border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (fulfillmentMode == FulfillmentMode.PICKUP) {
                            "Pickup near"
                        } else {
                            "Deliver to"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                    )
                    Text(
                        text = selectedLocation?.name ?: "Select campus spot",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Change delivery location",
                    tint = ChowDashColors.EspressoInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DeliveryPickupToggle(
            selected = fulfillmentMode,
            onSelect = onFulfillmentModeSelected,
        )
    }
}

@Composable
private fun HomeSearchBarTrigger(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Pill,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = ChowDashColors.MutedInk,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "Search campus kitchens or dishes...",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CategoryChipsRow(
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = categories,
            key = { it },
        ) { category ->
            val selected = category.equals(selectedCategory, ignoreCase = true)
            Surface(
                onClick = { onSelectCategory(category) },
                shape = ChowDashShapeTokens.Pill,
                color = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.CardSurface,
                border = if (selected) null else BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = category,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) ChowDashColors.CardSurface else ChowDashColors.EspressoInk,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedVendorCard(
    vendor: VendorSummary,
    isFavorite: Boolean,
    fulfillmentMode: FulfillmentMode,
    deliveryFeePesewas: Int,
    deliveryFeeLabel: String,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val badgeText = when {
        !vendor.isOpen -> "Closed"
        fulfillmentMode == FulfillmentMode.PICKUP -> "Pickup · Free"
        deliveryFeePesewas == 0 -> "Free delivery"
        else -> "$deliveryFeeLabel delivery"
    }

    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.width(280.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                val placeholder = painterResource(R.drawable.placeholder_food)
                AsyncImage(
                    model = vendor.coverImageUrl?.takeIf { it.isNotBlank() },
                    contentDescription = vendor.name,
                    placeholder = placeholder,
                    error = placeholder,
                    fallback = placeholder,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                StatusPillBadge(
                    text = badgeText,
                    containerColor = when {
                        !vendor.isOpen -> ChowDashColors.EspressoInk.copy(alpha = 0.8f)
                        fulfillmentMode == FulfillmentMode.PICKUP || deliveryFeePesewas == 0 -> ChowDashColors.AmberBadgeBg
                        else -> ChowDashColors.CardSurface.copy(alpha = 0.94f)
                    },
                    contentColor = if (!vendor.isOpen) ChowDashColors.CardSurface else ChowDashColors.EspressoInk,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                )

                FavoriteHeartOverlayButton(
                    isFavorite = isFavorite,
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = vendor.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (vendor.categoryTags.isNotEmpty()) {
                    Text(
                        text = vendor.categoryTags.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StoreRatingMetaRow(
                    ratingAvg = vendor.ratingAvg,
                    ratingCount = vendor.ratingCount,
                    prepMin = vendor.prepTimeMin,
                    prepMax = vendor.prepTimeMax,
                    feeLabel = deliveryFeeLabel,
                )
            }
        }
    }
}

@Composable
private fun PopularVendorGridCard(
    vendor: VendorSummary,
    isFavorite: Boolean,
    fulfillmentMode: FulfillmentMode,
    deliveryFeePesewas: Int,
    deliveryFeeLabel: String,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeText = when {
        !vendor.isOpen -> "Closed"
        fulfillmentMode == FulfillmentMode.PICKUP -> "Pickup"
        deliveryFeePesewas == 0 -> "Free"
        else -> deliveryFeeLabel
    }

    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = modifier,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
            ) {
                val placeholder = painterResource(R.drawable.placeholder_food)
                AsyncImage(
                    model = vendor.coverImageUrl?.takeIf { it.isNotBlank() },
                    contentDescription = vendor.name,
                    placeholder = placeholder,
                    error = placeholder,
                    fallback = placeholder,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                StatusPillBadge(
                    text = badgeText,
                    containerColor = when {
                        !vendor.isOpen -> ChowDashColors.EspressoInk.copy(alpha = 0.8f)
                        fulfillmentMode == FulfillmentMode.PICKUP || deliveryFeePesewas == 0 -> ChowDashColors.AmberBadgeBg
                        else -> ChowDashColors.CardSurface.copy(alpha = 0.94f)
                    },
                    contentColor = if (!vendor.isOpen) ChowDashColors.CardSurface else ChowDashColors.EspressoInk,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                )

                FavoriteHeartOverlayButton(
                    isFavorite = isFavorite,
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = vendor.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    val ratingLabel = if (vendor.ratingCount > 0) {
                        String.format(Locale.US, "%.1f", vendor.ratingAvg)
                    } else {
                        "New"
                    }
                    Text(
                        text = "$ratingLabel · ${vendor.prepTimeMin}-${vendor.prepTimeMax}m",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteHeartOverlayButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = ChowDashColors.CardSurface.copy(alpha = 0.92f),
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                    tint = if (isFavorite) ChowDashColors.EmberPrimary else ChowDashColors.EspressoInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeHeroBanner(
    onOrderNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(ChowDashShapeTokens.Card),
    ) {
        Image(
            painter = painterResource(R.drawable.home_banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ChowDashColors.EmberDark,
                        0.45f to ChowDashColors.EmberPrimary.copy(alpha = 0.85f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = Color.White.copy(alpha = 0.2f),
                ) {
                    Text(
                        text = "\uD83D\uDD25 Campus favourites",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = "Hot Ghanaian meals\nin about 25 minutes",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                )
            }
            Surface(
                onClick = onOrderNow,
                shape = ChowDashShapeTokens.Pill,
                color = Color.White,
            ) {
                Text(
                    text = "Order now",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EmberDark,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }
}
