package com.chowdash.customer.feature.store

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.chowdash.core.designsystem.components.FloatingCartBar
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.components.StoreRatingMetaRow
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.formatPesewas
import com.chowdash.customer.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun StoreScreen(
    viewModel: StoreViewModel,
    onBack: () -> Unit,
    onOpenCheckout: () -> Unit,
    onNavigateToAuth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                StoreEffect.RequireAuth -> onNavigateToAuth()
                is StoreEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        StoreScreenContent(
            uiState = uiState,
            onBack = onBack,
            onToggleFavorite = viewModel::toggleFavorite,
            onSelectSection = viewModel::selectSection,
            onItemClick = viewModel::onItemClicked,
            onRetry = viewModel::refresh,
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (uiState.cart.totalItemCount > 0) 84.dp else 16.dp,
                ),
        )

        AnimatedVisibility(
            visible = uiState.cart.totalItemCount > 0,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            FloatingCartBar(
                itemCount = uiState.cart.totalItemCount,
                subtotalPesewas = uiState.cart.subtotalPesewas,
                onClick = onOpenCheckout,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StoreScreenContent(
    uiState: StoreUiState,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectSection: (Int) -> Unit,
    onItemClick: (MenuItem) -> Unit,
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

    val vendor = uiState.vendor
    if (vendor == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StoreTopOverlayBar(
                isFavorite = uiState.isFavorite,
                showFavorite = false,
                onBack = onBack,
                onToggleFavorite = onToggleFavorite,
            )
            ChowDashErrorBanner(
                message = uiState.errorMessage ?: "Could not load this kitchen right now.",
                onRetry = onRetry,
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    val hasErrorBanner = uiState.errorMessage != null
    val hasClosedBanner = !uiState.isStoreOpen
    val stickyTabsListIndex = 2 + (if (hasClosedBanner) 1 else 0) + (if (hasErrorBanner) 1 else 0)

    val sectionHeaderListIndices = remember(uiState.sections, stickyTabsListIndex) {
        var cursor = stickyTabsListIndex + 1
        uiState.sections.map { section ->
            val headerIdx = cursor
            cursor += 1 + section.items.size
            headerIdx
        }
    }

    LaunchedEffect(listState, sectionHeaderListIndices) {
        if (sectionHeaderListIndices.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstVisible ->
                if (isProgrammaticScroll) return@collect
                val matchedIndex = sectionHeaderListIndices.indexOfLast { headerIdx ->
                    headerIdx <= firstVisible + 1
                }.coerceAtLeast(0)
                onSelectSection(matchedIndex)
            }
    }

    val bottomPadding = if (uiState.cart.totalItemCount > 0) 96.dp else 24.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        item(key = "hero_banner") {
            StoreHeroBanner(
                vendor = vendor,
                isFavorite = uiState.isFavorite,
                onBack = onBack,
                onToggleFavorite = onToggleFavorite,
            )
        }

        item(key = "store_header") {
            StoreHeaderInfo(
                vendor = vendor,
                deliveryFeeLabel = uiState.deliveryFeeLabel,
                minOrderLabel = uiState.minOrderLabel,
            )
        }

        if (hasClosedBanner) {
            item(key = "closed_banner") {
                ClosedRightNowBanner(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }

        if (hasErrorBanner) {
            item(key = "error_banner") {
                ChowDashErrorBanner(
                    message = uiState.errorMessage.orEmpty(),
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }

        if (uiState.sections.isNotEmpty()) {
            stickyHeader(key = "section_tabs") {
                StoreSectionTabs(
                    sections = uiState.sections,
                    selectedIndex = uiState.selectedSectionIndex,
                    onSelectTab = { index ->
                        onSelectSection(index)
                        val targetListIndex = sectionHeaderListIndices.getOrNull(index) ?: return@StoreSectionTabs
                        coroutineScope.launch {
                            isProgrammaticScroll = true
                            try {
                                listState.animateScrollToItem(index = targetListIndex)
                            } finally {
                                isProgrammaticScroll = false
                            }
                        }
                    },
                )
            }

            uiState.sections.forEach { section ->
                item(key = "header_${section.id}") {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                    )
                }

                items(
                    items = section.items,
                    key = { menuItem -> "${section.id}_${menuItem.id}" },
                ) { menuItem ->
                    StoreMenuItemCard(
                        item = menuItem,
                        isStoreOpen = uiState.isStoreOpen,
                        onClick = { onItemClick(menuItem) },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
        } else {
            item(key = "empty_menu") {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CardSurface,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = "No menu items listed yet. Check back soon!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreTopOverlayBar(
    isFavorite: Boolean,
    showFavorite: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = ChowDashColors.CardSurface.copy(alpha = 0.94f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = ChowDashColors.EspressoInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (showFavorite) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = ChowDashColors.CardSurface.copy(alpha = 0.94f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                            tint = if (isFavorite) ChowDashColors.EmberPrimary else ChowDashColors.EspressoInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreHeroBanner(
    vendor: VendorSummary,
    isFavorite: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        StoreTopOverlayBar(
            isFavorite = isFavorite,
            showFavorite = true,
            onBack = onBack,
            onToggleFavorite = onToggleFavorite,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun StoreHeaderInfo(
    vendor: VendorSummary,
    deliveryFeeLabel: String,
    minOrderLabel: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = vendor.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = ChowDashColors.EspressoInk,
        )

        val description = vendor.description?.takeIf { it.isNotBlank() }
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }

        StoreRatingMetaRow(
            ratingAvg = vendor.ratingAvg,
            ratingCount = vendor.ratingCount,
            prepMin = vendor.prepTimeMin,
            prepMax = vendor.prepTimeMax,
            feeLabel = deliveryFeeLabel,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = minOrderLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
            val address = vendor.addressNotes?.takeIf { it.isNotBlank() }
            if (address != null) {
                Text(
                    text = "·",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
                Text(
                    text = address,
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ClosedRightNowBanner(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.ErrorRed.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, ChowDashColors.ErrorRed.copy(alpha = 0.30f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = ChowDashColors.ErrorRed,
                modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Closed right now",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.ErrorRed,
                )
                Text(
                    text = "This kitchen is not accepting new orders at the moment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.EspressoInk,
                )
            }
        }
    }
}

@Composable
private fun StoreSectionTabs(
    sections: List<StoreMenuSection>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
) {
    Surface(
        color = ChowDashColors.CreamBackground,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = sections,
                    key = { _, section -> section.id },
                ) { index, section ->
                    val selected = index == selectedIndex
                    Surface(
                        onClick = { onSelectTab(index) },
                        shape = ChowDashShapeTokens.Pill,
                        color = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.CardSurface,
                        border = if (selected) null else BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) ChowDashColors.CardSurface else ChowDashColors.EspressoInk,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
        }
    }
}

@Composable
private fun StoreMenuItemCard(
    item: MenuItem,
    isStoreOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTappable = isStoreOpen && item.isAvailable
    val contentAlpha = if (item.isAvailable) 1f else 0.55f

    Surface(
        onClick = onClick,
        enabled = isTappable,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = modifier
            .fillMaxWidth()
            .alpha(contentAlpha),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                val description = item.description?.takeIf { it.isNotBlank() }
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatPesewas(item.pricePesewas),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberDark,
                    )
                    if (!item.isAvailable) {
                        StatusPillBadge(
                            text = "Sold out",
                            containerColor = ChowDashColors.CreamSurfaceVariant,
                            contentColor = ChowDashColors.MutedInk,
                        )
                    }
                }
            }

            val placeholder = painterResource(R.drawable.placeholder_food)
            AsyncImage(
                model = item.imageUrl?.takeIf { it.isNotBlank() },
                contentDescription = item.name,
                placeholder = placeholder,
                error = placeholder,
                fallback = placeholder,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(84.dp)
                    .clip(ChowDashShapeTokens.Card),
            )
        }
    }
}
