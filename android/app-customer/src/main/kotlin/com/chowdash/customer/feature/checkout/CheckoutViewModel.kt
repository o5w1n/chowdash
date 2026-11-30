package com.chowdash.customer.feature.checkout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.CartPricingSummary
import com.chowdash.core.model.CartState
import com.chowdash.core.model.CreateOrderItemPayload
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.calculateCartSummary
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.model.updateCartItemQuantity
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.CreateOrderRequest
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.PaymentRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import com.chowdash.customer.feature.home.resolveSelectedLocation
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

const val MAX_DELIVERY_NOTES_LENGTH = 240

data class CheckoutUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val vendor: VendorSummary? = null,
    val cart: CartState = CartState(),
    val fulfillmentMode: FulfillmentMode = FulfillmentMode.DELIVERY,
    val zones: List<DeliveryZone> = emptyList(),
    val locationsByZone: Map<DeliveryZone, List<CampusLocation>> = emptyMap(),
    val selectedLocation: CampusLocation? = null,
    val selectedZone: DeliveryZone? = null,
    val isLocationSheetOpen: Boolean = false,
    val deliveryNotes: String = "",
    val contactPhone: String = "",
    val contactPhoneError: String? = null,
    val platformSettings: PlatformSettings? = null,
    val pricing: CartPricingSummary = CartPricingSummary(
        subtotalPesewas = 0,
        deliveryFeePesewas = 0,
        serviceFeePesewas = 0,
        totalPesewas = 0,
        meetsMinOrder = true,
        minOrderGapPesewas = 0,
        isCodEligible = true,
    ),
    val minOrderGapBannerMessage: String? = null,
    val codUnavailableReason: String? = null,
    val selectedPaymentMethod: PaymentMethod = PaymentMethod.MOMO,
    val isSubmitting: Boolean = false,
    val pendingPaystackReference: String? = null,
    val pendingPaystackOrderId: Long? = null,
    val isVerifyingPayment: Boolean = false,
    val isCancellingOrder: Boolean = false,
    val pendingPaymentMessage: String? = null,
) {
    val hasPendingPayment: Boolean
        get() = pendingPaystackOrderId != null

    val canPlaceOrder: Boolean
        get() = if (!isAuthenticated) {
            cart.items.isNotEmpty() && !isLoading && !isSubmitting && !hasPendingPayment
        } else {
            cart.items.isNotEmpty() &&
                !isLoading &&
                !isSubmitting &&
                !hasPendingPayment &&
                platformSettings != null &&
                pricing.meetsMinOrder &&
                (vendor?.isOpen != false)
        }
}

sealed interface CheckoutEffect {
    data class LaunchCustomTab(val authorizationUrl: String) : CheckoutEffect
    data object NavigateToAuth : CheckoutEffect
    data class NavigateToTracking(val orderId: Long) : CheckoutEffect
    data class ShowMessage(val text: String) : CheckoutEffect
}

class CheckoutViewModel(
    private val catalogRepository: CatalogRepository,
    private val authRepository: AuthRepository,
    private val orderRepository: OrderRepository,
    private val paymentRepository: PaymentRepository,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private data class Snapshot(
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val isAuthenticated: Boolean = false,
        val profile: UserProfile? = null,
        val platformSettings: PlatformSettings? = null,
        val zones: List<DeliveryZone> = emptyList(),
        val locations: List<CampusLocation> = emptyList(),
        val vendors: List<VendorSummary> = emptyList(),
        val fallbackVendor: VendorSummary? = null,
        val preferences: CustomerLocalPreferences = CustomerLocalPreferences(),
        val hasLoadedPreferences: Boolean = false,
        val pendingVerifyOnPrefsLoad: Boolean = false,
        val isLocationSheetOpen: Boolean = false,
        val deliveryNotes: String = "",
        val contactPhone: String = "",
        val hasEditedContactPhone: Boolean = false,
        val contactPhoneError: String? = null,
        val selectedPaymentMethod: PaymentMethod = PaymentMethod.MOMO,
        val isSubmitting: Boolean = false,
        val pendingOrderIdFallback: Long? = null,
        val isVerifyingPayment: Boolean = false,
        val inFlightVerifyReference: String? = null,
        val lastVerifiedReference: String? = null,
        val isCancellingOrder: Boolean = false,
        val pendingPaymentMessage: String? = null,
    )

    private var snapshot = Snapshot()

    private val _uiState = MutableStateFlow(CheckoutUiState())
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private val _effects = Channel<CheckoutEffect>(Channel.BUFFERED)
    val effects: Flow<CheckoutEffect> = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                val shouldAutoVerify = snapshot.pendingVerifyOnPrefsLoad &&
                    prefs.pendingPaystackReference != null &&
                    prefs.pendingPaystackOrderId != null
                snapshot = snapshot.copy(
                    preferences = prefs,
                    hasLoadedPreferences = true,
                    pendingVerifyOnPrefsLoad = false,
                )
                publishUiState()
                if (shouldAutoVerify) {
                    verifyPendingPayment()
                }
            }
        }

        viewModelScope.launch {
            authRepository.sessionStatus.collectLatest { status ->
                when (status) {
                    AuthSessionState.INITIALIZING -> Unit
                    AuthSessionState.UNAUTHENTICATED -> {
                        snapshot = snapshot.copy(
                            isAuthenticated = false,
                            profile = null,
                            contactPhone = if (snapshot.hasEditedContactPhone) snapshot.contactPhone else "",
                            contactPhoneError = null,
                        )
                        publishUiState()
                    }
                    AuthSessionState.AUTHENTICATED -> {
                        loadUserContext()
                    }
                }
            }
        }

        viewModelScope.launch {
            loadCheckoutData()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            snapshot = snapshot.copy(isLoading = true, errorMessage = null)
            publishUiState()
            loadCheckoutData()
            if (authRepository.currentUserId() != null) {
                loadUserContext()
            }
        }
    }

    fun openLocationSheet() {
        snapshot = snapshot.copy(isLocationSheetOpen = true)
        publishUiState()
    }

    fun dismissLocationSheet() {
        if (!snapshot.isLocationSheetOpen) return
        snapshot = snapshot.copy(isLocationSheetOpen = false)
        publishUiState()
    }

    fun selectLocation(location: CampusLocation) {
        snapshot = snapshot.copy(
            isLocationSheetOpen = false,
            errorMessage = null,
            preferences = snapshot.preferences.copy(selectedLocationId = location.id),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.setSelectedLocationId(location.id)
        }
    }

    fun selectFulfillmentMode(mode: FulfillmentMode) {
        snapshot = snapshot.copy(
            errorMessage = null,
            preferences = snapshot.preferences.copy(fulfillmentMode = mode),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.setFulfillmentMode(mode)
        }
    }

    fun incrementItem(lineKey: String) {
        val currentCart = snapshot.preferences.cart
        val existing = currentCart.items.firstOrNull { it.lineKey == lineKey } ?: return
        val updatedCart = updateCartItemQuantity(currentCart, lineKey, existing.quantity + 1)
        applyCartMutation(updatedCart)
    }

    fun decrementItem(lineKey: String) {
        val currentCart = snapshot.preferences.cart
        val existing = currentCart.items.firstOrNull { it.lineKey == lineKey } ?: return
        val updatedCart = updateCartItemQuantity(currentCart, lineKey, existing.quantity - 1)
        applyCartMutation(updatedCart)
    }

    fun removeItem(lineKey: String) {
        val currentCart = snapshot.preferences.cart
        if (currentCart.items.none { it.lineKey == lineKey }) return
        val updatedCart = updateCartItemQuantity(currentCart, lineKey, 0)
        applyCartMutation(updatedCart)
    }

    fun clearCart() {
        snapshot = snapshot.copy(
            errorMessage = null,
            preferences = snapshot.preferences.copy(cart = CartState()),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.clearCart()
        }
    }

    fun updateDeliveryNotes(notes: String) {
        val capped = notes.take(MAX_DELIVERY_NOTES_LENGTH)
        if (capped == snapshot.deliveryNotes) return
        snapshot = snapshot.copy(
            deliveryNotes = capped,
            errorMessage = null,
        )
        publishUiState()
    }

    fun updateContactPhone(phone: String) {
        snapshot = snapshot.copy(
            contactPhone = phone,
            hasEditedContactPhone = true,
            contactPhoneError = null,
            errorMessage = null,
        )
        publishUiState()
    }

    fun selectPaymentMethod(method: PaymentMethod) {
        if (method == PaymentMethod.COD && !_uiState.value.pricing.isCodEligible) {
            return
        }
        snapshot = snapshot.copy(
            selectedPaymentMethod = method,
            errorMessage = null,
        )
        publishUiState()
    }

    fun placeOrder() {
        val currentState = _uiState.value
        if (currentState.isSubmitting || currentState.hasPendingPayment) return
        if (currentState.cart.items.isEmpty()) return

        viewModelScope.launch {
            if (authRepository.currentUserId() == null) {
                _effects.send(CheckoutEffect.NavigateToAuth)
                return@launch
            }

            val latestState = _uiState.value
            val vendorId = latestState.cart.vendorId ?: return@launch
            if (latestState.platformSettings == null) {
                snapshot = snapshot.copy(errorMessage = "Checkout settings are still loading. Please retry.")
                publishUiState()
                return@launch
            }
            if (latestState.vendor?.isOpen == false) {
                snapshot = snapshot.copy(errorMessage = "This kitchen is closed right now.")
                publishUiState()
                return@launch
            }
            if (!latestState.pricing.meetsMinOrder) {
                snapshot = snapshot.copy(
                    errorMessage = latestState.minOrderGapBannerMessage
                        ?: "Add ${formatPesewas(latestState.pricing.minOrderGapPesewas)} more to meet minimum",
                )
                publishUiState()
                return@launch
            }

            val fulfillmentMode = latestState.fulfillmentMode
            val selectedLocation = latestState.selectedLocation
            if (fulfillmentMode == FulfillmentMode.DELIVERY && selectedLocation == null) {
                snapshot = snapshot.copy(errorMessage = "Please choose a campus drop-off point.")
                publishUiState()
                return@launch
            }

            val trimmedPhone = snapshot.contactPhone.trim()
            if (trimmedPhone.isEmpty()) {
                snapshot = snapshot.copy(
                    contactPhoneError = "Contact phone number is required.",
                    errorMessage = "Please enter a contact phone number.",
                )
                publishUiState()
                return@launch
            }

            val paymentMethod = if (latestState.selectedPaymentMethod == PaymentMethod.COD &&
                !latestState.pricing.isCodEligible
            ) {
                snapshot = snapshot.copy(selectedPaymentMethod = PaymentMethod.MOMO)
                publishUiState()
                return@launch
            } else {
                latestState.selectedPaymentMethod
            }

            snapshot = snapshot.copy(
                isSubmitting = true,
                errorMessage = null,
                contactPhoneError = null,
            )
            publishUiState()

            val request = CreateOrderRequest(
                vendorId = vendorId,
                fulfillmentMode = fulfillmentMode,
                paymentMethod = paymentMethod,
                campusLocationId = if (fulfillmentMode == FulfillmentMode.DELIVERY) selectedLocation?.id else null,
                deliveryNotes = snapshot.deliveryNotes.trim().takeIf { it.isNotEmpty() },
                contactPhone = trimmedPhone,
                items = latestState.cart.items.map { item ->
                    CreateOrderItemPayload(
                        menuItemId = item.menuItemId,
                        quantity = item.quantity,
                        optionIds = item.options.map { it.optionId },
                        specialInstructions = item.specialInstructions,
                    )
                },
            )

            val orderResult = orderRepository.createOrder(request).getOrElse { error ->
                snapshot = snapshot.copy(
                    isSubmitting = false,
                    errorMessage = error.message ?: "Could not place your order. Please try again.",
                )
                publishUiState()
                return@launch
            }

            // Clear cart only after createOrder succeeds
            snapshot = snapshot.copy(
                preferences = snapshot.preferences.copy(cart = CartState()),
            )
            preferencesStore.clearCart()

            if (paymentMethod == PaymentMethod.COD) {
                snapshot = snapshot.copy(isSubmitting = false)
                publishUiState()
                _effects.send(CheckoutEffect.NavigateToTracking(orderResult.orderId))
                return@launch
            }

            initializeAndLaunchPaystack(orderId = orderResult.orderId)
        }
    }

    fun onCheckoutResumed() {
        if (!snapshot.hasLoadedPreferences) {
            snapshot = snapshot.copy(pendingVerifyOnPrefsLoad = true)
            return
        }
        val hasPending = snapshot.preferences.pendingPaystackReference != null &&
            snapshot.preferences.pendingPaystackOrderId != null
        if (hasPending) {
            verifyPendingPayment()
        }
    }

    fun onPaystackCallbackReference(reference: String) {
        val cleanRef = reference.trim()
        if (cleanRef.isEmpty()) return
        if (snapshot.lastVerifiedReference == cleanRef) return
        if (snapshot.isVerifyingPayment && snapshot.inFlightVerifyReference == cleanRef) return
        if (snapshot.isCancellingOrder) return
        if (
            snapshot.hasLoadedPreferences &&
            snapshot.preferences.pendingPaystackReference == null &&
            snapshot.pendingOrderIdFallback == null
        ) {
            return
        }

        val fallbackOrderId = snapshot.preferences.pendingPaystackOrderId ?: snapshot.pendingOrderIdFallback
        viewModelScope.launch {
            verifyReference(
                reference = cleanRef,
                fallbackOrderId = fallbackOrderId,
            )
        }
    }

    fun verifyPendingPayment() {
        val reference = snapshot.preferences.pendingPaystackReference ?: return
        val orderId = snapshot.preferences.pendingPaystackOrderId ?: snapshot.pendingOrderIdFallback
        if (snapshot.isVerifyingPayment || snapshot.isCancellingOrder) return

        viewModelScope.launch {
            verifyReference(
                reference = reference,
                fallbackOrderId = orderId,
            )
        }
    }

    fun retryPendingPayment() {
        val orderId = snapshot.preferences.pendingPaystackOrderId ?: snapshot.pendingOrderIdFallback ?: return
        if (snapshot.isVerifyingPayment || snapshot.isCancellingOrder || snapshot.isSubmitting) return

        viewModelScope.launch {
            initializeAndLaunchPaystack(orderId = orderId)
        }
    }

    fun cancelPendingOrder() {
        val orderId = snapshot.preferences.pendingPaystackOrderId ?: snapshot.pendingOrderIdFallback ?: return
        if (snapshot.isVerifyingPayment || snapshot.isCancellingOrder) return

        viewModelScope.launch {
            snapshot = snapshot.copy(
                isCancellingOrder = true,
                pendingPaymentMessage = null,
            )
            publishUiState()

            orderRepository.cancelOrder(
                orderId = orderId,
                reason = "Cancelled during mobile money checkout",
            ).fold(
                onSuccess = {
                    preferencesStore.clearPendingPaystack()
                    snapshot = snapshot.copy(
                        isCancellingOrder = false,
                        pendingOrderIdFallback = null,
                        pendingPaymentMessage = null,
                        errorMessage = null,
                        preferences = snapshot.preferences.copy(
                            pendingPaystackReference = null,
                            pendingPaystackOrderId = null,
                        ),
                    )
                    publishUiState()
                    _effects.send(CheckoutEffect.ShowMessage("Order cancelled."))
                },
                onFailure = { error ->
                    snapshot = snapshot.copy(
                        isCancellingOrder = false,
                        pendingPaymentMessage = error.message
                            ?: "Could not cancel order right now. Please try again.",
                    )
                    publishUiState()
                },
            )
        }
    }

    private suspend fun initializeAndLaunchPaystack(orderId: Long) {
        snapshot = snapshot.copy(
            isSubmitting = true,
            pendingOrderIdFallback = orderId,
            pendingPaymentMessage = null,
            errorMessage = null,
        )
        publishUiState()

        val initResult = paymentRepository.initializePaystack(orderId).getOrElse { error ->
            snapshot = snapshot.copy(
                isSubmitting = false,
                pendingOrderIdFallback = orderId,
                pendingPaymentMessage = error.message
                    ?: "Could not start Mobile Money payment. Please retry or cancel order.",
            )
            publishUiState()
            return
        }

        // Persist pending reference & orderId before emitting the Custom Tab launch URL
        preferencesStore.setPendingPaystack(
            reference = initResult.reference,
            orderId = orderId,
        )
        snapshot = snapshot.copy(
            isSubmitting = false,
            pendingOrderIdFallback = orderId,
            pendingPaymentMessage = null,
            lastVerifiedReference = null,
            preferences = snapshot.preferences.copy(
                pendingPaystackReference = initResult.reference,
                pendingPaystackOrderId = orderId,
            ),
        )
        publishUiState()
        _effects.send(CheckoutEffect.LaunchCustomTab(initResult.authorizationUrl))
    }

    private suspend fun verifyReference(
        reference: String,
        fallbackOrderId: Long?,
    ) {
        snapshot = snapshot.copy(
            isVerifyingPayment = true,
            inFlightVerifyReference = reference,
            pendingPaymentMessage = null,
        )
        publishUiState()

        val result = paymentRepository.verifyPaystack(reference).getOrElse { error ->
            snapshot = snapshot.copy(
                isVerifyingPayment = false,
                inFlightVerifyReference = null,
                pendingPaymentMessage = error.message ?: "Could not verify payment right now. Please try again.",
            )
            publishUiState()
            return
        }

        val isPaid = result.verified || result.order?.paymentStatus == PaymentStatus.PAID
        if (isPaid) {
            val targetOrderId = result.order?.id ?: fallbackOrderId
            preferencesStore.clearPendingPaystack()
            snapshot = snapshot.copy(
                isVerifyingPayment = false,
                inFlightVerifyReference = null,
                lastVerifiedReference = reference,
                pendingOrderIdFallback = null,
                pendingPaymentMessage = null,
                errorMessage = null,
                preferences = snapshot.preferences.copy(
                    pendingPaystackReference = null,
                    pendingPaystackOrderId = null,
                ),
            )
            publishUiState()
            if (targetOrderId != null) {
                _effects.send(CheckoutEffect.NavigateToTracking(targetOrderId))
            }
        } else {
            val statusLabel = result.status.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
            snapshot = snapshot.copy(
                isVerifyingPayment = false,
                inFlightVerifyReference = null,
                pendingPaymentMessage = "Payment not confirmed yet$statusLabel. Complete your MoMo prompt and tap Verify.",
            )
            publishUiState()
        }
    }

    private fun applyCartMutation(updatedCart: CartState) {
        snapshot = snapshot.copy(
            errorMessage = null,
            preferences = snapshot.preferences.copy(cart = updatedCart),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.saveCart(updatedCart)
        }
    }

    private suspend fun loadCheckoutData() {
        val bundle = coroutineScope {
            val settingsDeferred = async { catalogRepository.getPlatformSettings() }
            val zonesDeferred = async { catalogRepository.getDeliveryZones() }
            val locationsDeferred = async { catalogRepository.getCampusLocations() }
            val vendorsDeferred = async { catalogRepository.getVendors() }
            CheckoutLoadBundle(
                settings = settingsDeferred.await(),
                zones = zonesDeferred.await(),
                locations = locationsDeferred.await(),
                vendors = vendorsDeferred.await(),
            )
        }

        val vendors = bundle.vendors.getOrNull() ?: snapshot.vendors
        val cartVendorId = snapshot.preferences.cart.vendorId
        val fallbackVendor = if (cartVendorId != null && vendors.none { it.id == cartVendorId }) {
            catalogRepository.getVendorDetail(cartVendorId).getOrNull()?.vendor ?: snapshot.fallbackVendor
        } else {
            snapshot.fallbackVendor
        }

        val firstError = bundle.settings.exceptionOrNull()
            ?: bundle.zones.exceptionOrNull()
            ?: bundle.locations.exceptionOrNull()
            ?: bundle.vendors.exceptionOrNull()

        snapshot = snapshot.copy(
            isLoading = false,
            errorMessage = firstError?.message,
            platformSettings = bundle.settings.getOrNull() ?: snapshot.platformSettings,
            zones = bundle.zones.getOrNull() ?: snapshot.zones,
            locations = bundle.locations.getOrNull() ?: snapshot.locations,
            vendors = vendors,
            fallbackVendor = fallbackVendor,
        )
        publishUiState()
    }

    private suspend fun loadUserContext() {
        val profile = authRepository.getProfile().getOrNull() ?: snapshot.profile
        val prefillPhone = profile?.phone?.trim().orEmpty()
        val resolvedPhone = if (!snapshot.hasEditedContactPhone &&
            snapshot.contactPhone.isBlank() &&
            prefillPhone.isNotEmpty()
        ) {
            prefillPhone
        } else {
            snapshot.contactPhone
        }
        snapshot = snapshot.copy(
            isAuthenticated = true,
            profile = profile,
            contactPhone = resolvedPhone,
            contactPhoneError = if (resolvedPhone.isNotBlank()) null else snapshot.contactPhoneError,
        )
        publishUiState()
    }

    private fun publishUiState() {
        val activeZones = snapshot.zones
            .filter { it.isActive }
            .sortedWith(compareBy<DeliveryZone> { it.sortOrder }.thenBy { it.id })
        val activeZoneIds = activeZones.mapTo(hashSetOf()) { it.id }
        val activeLocations = snapshot.locations
            .filter { it.isActive && it.zoneId in activeZoneIds }
            .sortedWith(compareBy<CampusLocation> { it.sortOrder }.thenBy { it.name })

        val locationsByZone = linkedMapOf<DeliveryZone, List<CampusLocation>>().apply {
            for (zone in activeZones) {
                val zoneLocations = activeLocations.filter { it.zoneId == zone.id }
                if (zoneLocations.isNotEmpty()) {
                    put(zone, zoneLocations)
                }
            }
        }

        val selectedLocation = resolveSelectedLocation(
            activeLocations = activeLocations,
            activeZones = activeZones,
            preferredLocationId = snapshot.preferences.selectedLocationId,
            profileDefaultLocationId = if (snapshot.isAuthenticated) snapshot.profile?.defaultLocationId else null,
        )
        val selectedZone = selectedLocation?.let { loc ->
            activeZones.firstOrNull { it.id == loc.zoneId }
        }

        val cart = snapshot.preferences.cart
        val vendor = cart.vendorId?.let { vid ->
            snapshot.vendors.firstOrNull { it.id == vid }
                ?: snapshot.fallbackVendor?.takeIf { it.id == vid }
        }

        val settings = snapshot.platformSettings
        val fulfillmentMode = snapshot.preferences.fulfillmentMode
        val pricing = calculateCartSummary(
            cart = cart,
            deliveryFeePesewas = selectedZone?.deliveryFeePesewas ?: 0,
            serviceFeePesewas = settings?.serviceFeePesewas ?: 0,
            minOrderPesewas = vendor?.minOrderPesewas ?: 0,
            maxCodOrderPesewas = settings?.maxCodOrderPesewas ?: 0,
            fulfillmentMode = fulfillmentMode,
        )

        val effectivePaymentMethod = if (snapshot.selectedPaymentMethod == PaymentMethod.COD &&
            !pricing.isCodEligible
        ) {
            PaymentMethod.MOMO
        } else {
            snapshot.selectedPaymentMethod
        }
        if (effectivePaymentMethod != snapshot.selectedPaymentMethod) {
            snapshot = snapshot.copy(selectedPaymentMethod = effectivePaymentMethod)
        }

        val minOrderGapBanner = if (cart.items.isNotEmpty() && !pricing.meetsMinOrder) {
            "Add ${formatPesewas(pricing.minOrderGapPesewas)} more to meet minimum"
        } else {
            null
        }

        val codUnavailableReason = if (settings != null && !pricing.isCodEligible) {
            "COD available up to ${formatPesewas(settings.maxCodOrderPesewas)}"
        } else {
            null
        }

        _uiState.value = CheckoutUiState(
            isLoading = snapshot.isLoading && settings == null && activeZones.isEmpty(),
            errorMessage = snapshot.errorMessage,
            isAuthenticated = snapshot.isAuthenticated,
            vendor = vendor,
            cart = cart,
            fulfillmentMode = fulfillmentMode,
            zones = activeZones,
            locationsByZone = locationsByZone,
            selectedLocation = selectedLocation,
            selectedZone = selectedZone,
            isLocationSheetOpen = snapshot.isLocationSheetOpen,
            deliveryNotes = snapshot.deliveryNotes,
            contactPhone = snapshot.contactPhone,
            contactPhoneError = snapshot.contactPhoneError,
            platformSettings = settings,
            pricing = pricing,
            minOrderGapBannerMessage = minOrderGapBanner,
            codUnavailableReason = codUnavailableReason,
            selectedPaymentMethod = effectivePaymentMethod,
            isSubmitting = snapshot.isSubmitting,
            pendingPaystackReference = snapshot.preferences.pendingPaystackReference,
            pendingPaystackOrderId = snapshot.preferences.pendingPaystackOrderId ?: snapshot.pendingOrderIdFallback,
            isVerifyingPayment = snapshot.isVerifyingPayment,
            isCancellingOrder = snapshot.isCancellingOrder,
            pendingPaymentMessage = snapshot.pendingPaymentMessage,
        )
    }

    private data class CheckoutLoadBundle(
        val settings: Result<PlatformSettings>,
        val zones: Result<List<DeliveryZone>>,
        val locations: Result<List<CampusLocation>>,
        val vendors: Result<List<VendorSummary>>,
    )
}
