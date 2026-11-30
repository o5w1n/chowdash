package com.chowdash.customer.feature.checkout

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.DeliveryPickupToggle
import com.chowdash.core.designsystem.components.SectionHeader
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.CartLineItem
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.formatPesewas
import com.chowdash.customer.feature.home.CampusLocationPickerSheet
import kotlinx.coroutines.launch

@Composable
fun CheckoutScreen(
    viewModel: CheckoutViewModel,
    onBack: () -> Unit,
    onNavigateToAuth: () -> Unit,
    onNavigateToTracking: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onCheckoutResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is CheckoutEffect.LaunchCustomTab -> {
                    runCatching {
                        PaystackLauncher.launch(context, effect.authorizationUrl)
                    }.onFailure {
                        launch {
                            snackbarHostState.showSnackbar(
                                "Could not open Paystack checkout in browser. Tap Retry or Verify below.",
                            )
                        }
                    }
                }
                CheckoutEffect.NavigateToAuth -> onNavigateToAuth()
                is CheckoutEffect.NavigateToTracking -> onNavigateToTracking(effect.orderId)
                is CheckoutEffect.ShowMessage -> {
                    launch {
                        snackbarHostState.showSnackbar(effect.text)
                    }
                }
            }
        }
    }

    CheckoutScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onIncrementItem = viewModel::incrementItem,
        onDecrementItem = viewModel::decrementItem,
        onRemoveItem = viewModel::removeItem,
        onClearCart = viewModel::clearCart,
        onSelectFulfillmentMode = viewModel::selectFulfillmentMode,
        onOpenLocationSheet = viewModel::openLocationSheet,
        onUpdateDeliveryNotes = viewModel::updateDeliveryNotes,
        onUpdateContactPhone = viewModel::updateContactPhone,
        onSelectPaymentMethod = viewModel::selectPaymentMethod,
        onPlaceOrder = viewModel::placeOrder,
        onVerifyPendingPayment = viewModel::verifyPendingPayment,
        onRetryPendingPayment = viewModel::retryPendingPayment,
        onCancelPendingOrder = viewModel::cancelPendingOrder,
        modifier = modifier,
    )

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
private fun CheckoutScreenContent(
    uiState: CheckoutUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onIncrementItem: (String) -> Unit,
    onDecrementItem: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onSelectFulfillmentMode: (FulfillmentMode) -> Unit,
    onOpenLocationSheet: () -> Unit,
    onUpdateDeliveryNotes: (String) -> Unit,
    onUpdateContactPhone: (String) -> Unit,
    onSelectPaymentMethod: (PaymentMethod) -> Unit,
    onPlaceOrder: () -> Unit,
    onVerifyPendingPayment: () -> Unit,
    onRetryPendingPayment: () -> Unit,
    onCancelPendingOrder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
        containerColor = ChowDashColors.CreamBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CheckoutTopBar(
                vendorName = uiState.cart.vendorName ?: uiState.vendor?.name,
                onBack = onBack,
            )
        },
        bottomBar = {
            if (!uiState.isLoading && !uiState.hasPendingPayment && uiState.cart.items.isNotEmpty()) {
                CheckoutBottomBar(
                    isAuthenticated = uiState.isAuthenticated,
                    totalPesewas = uiState.pricing.totalPesewas,
                    canPlaceOrder = uiState.canPlaceOrder,
                    isSubmitting = uiState.isSubmitting,
                    onClick = onPlaceOrder,
                )
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                }
            }

            uiState.hasPendingPayment -> {
                PendingPaymentVerificationView(
                    uiState = uiState,
                    onVerify = onVerifyPendingPayment,
                    onRetryPayment = onRetryPendingPayment,
                    onCancelOrder = onCancelPendingOrder,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }

            uiState.cart.items.isEmpty() -> {
                EmptyCartView(
                    errorMessage = uiState.errorMessage,
                    onRetry = onRetry,
                    onBrowse = onBack,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (uiState.errorMessage != null) {
                        item(key = "error_banner") {
                            ChowDashErrorBanner(
                                message = uiState.errorMessage,
                                onRetry = if (uiState.platformSettings == null) onRetry else null,
                            )
                        }
                    }

                    if (uiState.vendor?.isOpen == false) {
                        item(key = "closed_banner") {
                            ChowDashErrorBanner(
                                message = "This kitchen is closed right now and cannot accept new orders.",
                            )
                        }
                    }

                    if (uiState.minOrderGapBannerMessage != null) {
                        item(key = "min_order_gap") {
                            MinOrderGapBanner(message = uiState.minOrderGapBannerMessage)
                        }
                    }

                    item(key = "cart_header") {
                        SectionHeader(
                            title = "Your Items (${uiState.cart.totalItemCount})",
                            actionLabel = "Clear",
                            onActionClick = onClearCart,
                        )
                    }

                    items(
                        items = uiState.cart.items,
                        key = { item -> item.lineKey },
                    ) { item ->
                        CheckoutCartItemRow(
                            item = item,
                            onIncrement = { onIncrementItem(item.lineKey) },
                            onDecrement = { onDecrementItem(item.lineKey) },
                            onRemove = { onRemoveItem(item.lineKey) },
                        )
                    }

                    item(key = "fulfillment_location") {
                        FulfillmentAndLocationCard(
                            uiState = uiState,
                            onSelectFulfillmentMode = onSelectFulfillmentMode,
                            onOpenLocationSheet = onOpenLocationSheet,
                            onUpdateDeliveryNotes = onUpdateDeliveryNotes,
                        )
                    }

                    item(key = "contact_phone") {
                        ContactPhoneCard(
                            contactPhone = uiState.contactPhone,
                            contactPhoneError = uiState.contactPhoneError,
                            onUpdateContactPhone = onUpdateContactPhone,
                        )
                    }

                    item(key = "payment_method") {
                        PaymentMethodSection(
                            selectedPaymentMethod = uiState.selectedPaymentMethod,
                            isCodEligible = uiState.pricing.isCodEligible,
                            codUnavailableReason = uiState.codUnavailableReason,
                            onSelectPaymentMethod = onSelectPaymentMethod,
                        )
                    }

                    item(key = "fee_breakdown") {
                        FeeBreakdownCard(
                            fulfillmentMode = uiState.fulfillmentMode,
                            subtotalPesewas = uiState.pricing.subtotalPesewas,
                            deliveryFeePesewas = uiState.pricing.deliveryFeePesewas,
                            serviceFeePesewas = uiState.pricing.serviceFeePesewas,
                            totalPesewas = uiState.pricing.totalPesewas,
                        )
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutTopBar(
    vendorName: String?,
    onBack: () -> Unit,
) {
    Surface(
        color = ChowDashColors.CreamBackground,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = ChowDashColors.EspressoInk,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Checkout",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    if (!vendorName.isNullOrBlank()) {
                        Text(
                            text = vendorName,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
        }
    }
}

@Composable
private fun CheckoutBottomBar(
    isAuthenticated: Boolean,
    totalPesewas: Int,
    canPlaceOrder: Boolean,
    isSubmitting: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            ChowDashPrimaryButton(
                text = if (isAuthenticated) {
                    "Place Order · ${formatPesewas(totalPesewas)}"
                } else {
                    "Continue to checkout"
                },
                onClick = onClick,
                enabled = canPlaceOrder,
                loading = isSubmitting,
            )
        }
    }
}

@Composable
private fun MinOrderGapBanner(
    message: String,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = ChowDashColors.EmberDark,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = ChowDashColors.EspressoInk,
            )
        }
    }
}

@Composable
private fun CheckoutCartItemRow(
    item: CartLineItem,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onRemove: () -> Unit,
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
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = item.itemName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    if (item.options.isNotEmpty()) {
                        val optionsText = item.options.joinToString(", ") { opt ->
                            if (opt.priceDeltaPesewas > 0) {
                                "${opt.optionName} (+${formatPesewas(opt.priceDeltaPesewas)})"
                            } else {
                                opt.optionName
                            }
                        }
                        Text(
                            text = optionsText,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                    val note = item.specialInstructions?.takeIf { it.isNotBlank() }
                    if (note != null) {
                        Text(
                            text = "Note: $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatPesewas(item.lineTotalPesewas),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${formatPesewas(item.unitPricePesewas)} each",
                    style = MaterialTheme.typography.labelMedium,
                    color = ChowDashColors.MutedInk,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove ${item.itemName}",
                            tint = ChowDashColors.MutedInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Surface(
                        shape = ChowDashShapeTokens.Pill,
                        color = ChowDashColors.CreamBackground,
                        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onDecrement,
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Remove,
                                    contentDescription = "Decrease quantity",
                                    tint = ChowDashColors.EspressoInk,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = item.quantity.toString(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ChowDashColors.EspressoInk,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            IconButton(
                                onClick = onIncrement,
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Increase quantity",
                                    tint = ChowDashColors.EmberPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FulfillmentAndLocationCard(
    uiState: CheckoutUiState,
    onSelectFulfillmentMode: (FulfillmentMode) -> Unit,
    onOpenLocationSheet: () -> Unit,
    onUpdateDeliveryNotes: (String) -> Unit,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = "Delivery or Pickup")

            DeliveryPickupToggle(
                selected = uiState.fulfillmentMode,
                onSelect = onSelectFulfillmentMode,
            )

            if (uiState.fulfillmentMode == FulfillmentMode.DELIVERY) {
                Surface(
                    onClick = onOpenLocationSheet,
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
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = uiState.selectedLocation?.name ?: "Choose campus drop-off point",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = ChowDashColors.EspressoInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detailText = buildString {
                                uiState.selectedZone?.name?.let { append(it) }
                                uiState.selectedLocation?.landmarkNotes?.takeIf { it.isNotBlank() }?.let { landmark ->
                                    if (isNotEmpty()) append(" · ")
                                    append(landmark)
                                }
                            }
                            if (detailText.isNotEmpty()) {
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ChowDashColors.MutedInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ChowDashColors.EmberDark,
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.deliveryNotes,
                    onValueChange = onUpdateDeliveryNotes,
                    label = { Text("Delivery instructions (optional)") },
                    placeholder = { Text("Room number, hall gate, or landmark") },
                    supportingText = {
                        Text("${uiState.deliveryNotes.length}/$MAX_DELIVERY_NOTES_LENGTH")
                    },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CreamBackground,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storefront,
                            contentDescription = null,
                            tint = ChowDashColors.EmberPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Self-pickup at ${uiState.vendor?.name ?: "kitchen"}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ChowDashColors.EspressoInk,
                            )
                            Text(
                                text = uiState.vendor?.addressNotes?.takeIf { it.isNotBlank() }
                                    ?: "Collect directly from the vendor counter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ChowDashColors.MutedInk,
                            )
                        }
                        StatusPillBadge(
                            text = "Free",
                            containerColor = ChowDashColors.SuccessGreen.copy(alpha = 0.14f),
                            contentColor = ChowDashColors.SuccessGreen,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactPhoneCard(
    contactPhone: String,
    contactPhoneError: String?,
    onUpdateContactPhone: (String) -> Unit,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(title = "Contact Phone")
            OutlinedTextField(
                value = contactPhone,
                onValueChange = onUpdateContactPhone,
                label = { Text("Phone number *") },
                placeholder = { Text("0241234567") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Phone,
                        contentDescription = null,
                        tint = ChowDashColors.MutedInk,
                    )
                },
                isError = contactPhoneError != null,
                supportingText = {
                    Text(
                        text = contactPhoneError ?: "Used by your kitchen or rider to reach you on campus",
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PaymentMethodSection(
    selectedPaymentMethod: PaymentMethod,
    isCodEligible: Boolean,
    codUnavailableReason: String?,
    onSelectPaymentMethod: (PaymentMethod) -> Unit,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(title = "Payment Method")

            PaymentOptionCard(
                title = "MTN MoMo",
                subtitle = "Pay securely with Mobile Money via Paystack",
                icon = Icons.Outlined.PhoneAndroid,
                selected = selectedPaymentMethod == PaymentMethod.MOMO,
                enabled = true,
                onClick = { onSelectPaymentMethod(PaymentMethod.MOMO) },
            )

            PaymentOptionCard(
                title = "Cash on Delivery",
                subtitle = if (isCodEligible) {
                    "Pay cash when your order arrives"
                } else {
                    codUnavailableReason ?: "COD available up to GH₵ 100.00"
                },
                icon = Icons.Outlined.Payments,
                selected = selectedPaymentMethod == PaymentMethod.COD,
                enabled = isCodEligible,
                subtitleError = !isCodEligible,
                onClick = { onSelectPaymentMethod(PaymentMethod.COD) },
            )
        }
    }
}

@Composable
private fun PaymentOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    enabled: Boolean,
    subtitleError: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ChowDashShapeTokens.Card,
        color = if (selected) ChowDashColors.EmberPrimary.copy(alpha = 0.06f) else ChowDashColors.CreamBackground,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.CreamSurfaceVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .alpha(if (enabled) 1f else 0.55f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.MutedInk,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (subtitleError) ChowDashColors.ErrorRed else ChowDashColors.MutedInk,
                )
            }
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (selected) "Selected" else null,
                tint = if (selected) ChowDashColors.EmberPrimary else ChowDashColors.MutedInk,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun FeeBreakdownCard(
    fulfillmentMode: FulfillmentMode,
    subtotalPesewas: Int,
    deliveryFeePesewas: Int,
    serviceFeePesewas: Int,
    totalPesewas: Int,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(title = "Order Summary")

            FeeRow(label = "Subtotal", value = formatPesewas(subtotalPesewas))
            FeeRow(
                label = "Delivery fee",
                value = if (fulfillmentMode == FulfillmentMode.PICKUP || deliveryFeePesewas == 0) {
                    "Free"
                } else {
                    formatPesewas(deliveryFeePesewas)
                },
            )
            FeeRow(label = "Service fee", value = formatPesewas(serviceFeePesewas))

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Total",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = formatPesewas(totalPesewas),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EmberDark,
                )
            }
        }
    }
}

@Composable
private fun FeeRow(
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

@Composable
private fun EmptyCartView(
    errorMessage: String?,
    onRetry: () -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (errorMessage != null) {
                ChowDashErrorBanner(
                    message = errorMessage,
                    onRetry = onRetry,
                )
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
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingBag,
                        contentDescription = null,
                        tint = ChowDashColors.EmberPrimary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = "Your cart is empty",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = "Add dishes from a campus kitchen to place your order.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ChowDashPrimaryButton(
                        text = "Browse Kitchens",
                        onClick = onBrowse,
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingPaymentVerificationView(
    uiState: CheckoutUiState,
    onVerify: () -> Unit,
    onRetryPayment: () -> Unit,
    onCancelOrder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = uiState.isVerifyingPayment || uiState.isCancellingOrder || uiState.isSubmitting
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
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
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = ChowDashColors.EmberPrimary.copy(alpha = 0.12f),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.PhoneAndroid,
                            contentDescription = null,
                            tint = ChowDashColors.EmberPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Text(
                    text = "Awaiting MTN MoMo Payment",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )

                val orderLabel = uiState.pendingPaystackOrderId?.let { "Order #$it" }.orEmpty()
                val refLabel = uiState.pendingPaystackReference?.let { "Ref: $it" }.orEmpty()
                val meta = listOf(orderLabel, refLabel).filter { it.isNotEmpty() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    StatusPillBadge(text = meta)
                }

                Text(
                    text = uiState.pendingPaymentMessage
                        ?: "Approve the Mobile Money prompt in Paystack, then verify your payment below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (uiState.pendingPaymentMessage != null) {
                        ChowDashColors.ErrorRed
                    } else {
                        ChowDashColors.MutedInk
                    },
                )

                if (uiState.pendingPaystackReference != null) {
                    ChowDashPrimaryButton(
                        text = "I've completed payment — Verify",
                        onClick = onVerify,
                        enabled = !isBusy,
                        loading = uiState.isVerifyingPayment,
                    )
                }

                OutlinedButton(
                    onClick = onRetryPayment,
                    enabled = !isBusy,
                    shape = ChowDashShapeTokens.Pill,
                    border = BorderStroke(1.dp, ChowDashColors.EmberPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp),
                ) {
                    Text(
                        text = if (uiState.isSubmitting) "Opening Paystack..." else "Retry Payment",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EmberDark,
                    )
                }

                TextButton(
                    onClick = onCancelOrder,
                    enabled = !uiState.isVerifyingPayment && !uiState.isCancellingOrder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = if (uiState.isCancellingOrder) "Cancelling Order..." else "Cancel Order",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.ErrorRed,
                    )
                }
            }
        }
    }
}
