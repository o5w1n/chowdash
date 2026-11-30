package com.chowdash.customer.feature.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderTrackingDetails
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.PaymentRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class OrderTrackingUiState(
    val orderId: Long,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val order: Order? = null,
    val vendorName: String? = null,
    val items: List<OrderItemWithOptions> = emptyList(),
    val deliveryCode: String? = null,
    val trackingDetails: OrderTrackingDetails? = null,
    val vendorCoordinate: MapPoint? = null,
    val destinationCoordinate: MapPoint? = null,
    val riderCoordinate: MapPoint? = null,
    val showPinBanner: Boolean = false,
    val showActiveRiderCard: Boolean = false,
    val hasSubmittedReview: Boolean = false,
    val isOrderSummaryExpanded: Boolean = false,
    val isHelpDialogOpen: Boolean = false,
    val isReviewSheetOpen: Boolean = false,
    val isCancelling: Boolean = false,
    val isInitializingPayment: Boolean = false,
    val isVerifyingPayment: Boolean = false,
    val pendingPaystackReference: String? = null,
    val pendingPaymentMessage: String? = null,
    val isSubmittingReview: Boolean = false,
    val reviewErrorMessage: String? = null,
) {
    val canPayNow: Boolean
        get() = order?.status == OrderStatus.PENDING_PAYMENT || order?.status == OrderStatus.PAYMENT_FAILED

    val canCancel: Boolean
        get() = order?.status?.canCustomerCancel() == true && !isCancelling

    val canRate: Boolean
        get() = order?.status == OrderStatus.DELIVERED && !hasSubmittedReview

    val pinPromptCopy: String
        get() = when (order?.fulfillmentMode) {
            FulfillmentMode.PICKUP -> "Show this code at the counter"
            else -> "Share this code with your rider at handoff"
        }

    val headlineStatus: String
        get() {
            val currentOrder = order ?: return "Loading order..."
            return when (currentOrder.status) {
                OrderStatus.PENDING_PAYMENT -> "Awaiting Mobile Money payment"
                OrderStatus.PAYMENT_FAILED -> "Payment did not go through"
                OrderStatus.PLACED -> "Order received"
                OrderStatus.ACCEPTED -> "Kitchen confirmed your order"
                OrderStatus.PREPARING -> "Preparing your food"
                OrderStatus.READY_FOR_PICKUP -> if (currentOrder.fulfillmentMode == FulfillmentMode.PICKUP) {
                    "Ready for counter pickup"
                } else {
                    "Ready for rider pickup"
                }
                OrderStatus.PICKED_UP -> if (currentOrder.fulfillmentMode == FulfillmentMode.PICKUP) {
                    "Order picked up"
                } else {
                    "Your rider is on the way"
                }
                OrderStatus.DELIVERED -> if (currentOrder.fulfillmentMode == FulfillmentMode.PICKUP) {
                    "Order completed"
                } else {
                    "Order delivered"
                }
                OrderStatus.CANCELLED -> "Order cancelled"
            }
        }
}

sealed interface OrderTrackingEffect {
    data class LaunchCustomTab(val authorizationUrl: String) : OrderTrackingEffect
    data class ShowMessage(val text: String) : OrderTrackingEffect
}

class OrderTrackingViewModel(
    private val orderId: Long,
    private val orderRepository: OrderRepository,
    private val paymentRepository: PaymentRepository,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private data class Snapshot(
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val order: Order? = null,
        val vendorName: String? = null,
        val vendorCoordinate: MapPoint? = null,
        val items: List<OrderItemWithOptions> = emptyList(),
        val deliveryCode: String? = null,
        val trackingDetails: OrderTrackingDetails? = null,
        val riderCoordinate: MapPoint? = null,
        val hasSubmittedReview: Boolean = false,
        val isOrderSummaryExpanded: Boolean = false,
        val isHelpDialogOpen: Boolean = false,
        val isReviewSheetOpen: Boolean = false,
        val isCancelling: Boolean = false,
        val isInitializingPayment: Boolean = false,
        val isVerifyingPayment: Boolean = false,
        val inFlightVerifyReference: String? = null,
        val preferences: CustomerLocalPreferences = CustomerLocalPreferences(),
        val pendingPaymentMessage: String? = null,
        val isSubmittingReview: Boolean = false,
        val reviewErrorMessage: String? = null,
    )

    private var snapshot = Snapshot()

    private val _uiState = MutableStateFlow(OrderTrackingUiState(orderId = orderId))
    val uiState: StateFlow<OrderTrackingUiState> = _uiState.asStateFlow()

    private val _effects = Channel<OrderTrackingEffect>(Channel.BUFFERED)
    val effects: Flow<OrderTrackingEffect> = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                snapshot = snapshot.copy(preferences = prefs)
                publishUiState()
            }
        }
        viewModelScope.launch {
            loadInitialData()
        }
        viewModelScope.launch {
            orderRepository.observeOrder(orderId)
                .catch { /* Realtime stream reconnects or user can pull refresh */ }
                .collect { updatedOrder ->
                    onRealtimeOrderUpdate(updatedOrder)
                }
        }
        viewModelScope.launch {
            orderRepository.observeRiderLocation(orderId)
                .catch { /* Broadcast errors are non-fatal */ }
                .collect { event ->
                    val currentStatus = snapshot.order?.status
                    if (currentStatus != null && currentStatus.isTerminal()) {
                        if (snapshot.riderCoordinate != null) {
                            snapshot = snapshot.copy(riderCoordinate = null)
                            publishUiState()
                        }
                        return@collect
                    }
                    snapshot = snapshot.copy(
                        riderCoordinate = MapPoint(lat = event.lat, lng = event.lng),
                    )
                    publishUiState()
                }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            loadInitialData()
        }
    }

    fun toggleOrderSummary() {
        snapshot = snapshot.copy(isOrderSummaryExpanded = !snapshot.isOrderSummaryExpanded)
        publishUiState()
    }

    fun openHelpDialog() {
        snapshot = snapshot.copy(isHelpDialogOpen = true)
        publishUiState()
    }

    fun dismissHelpDialog() {
        snapshot = snapshot.copy(isHelpDialogOpen = false)
        publishUiState()
    }

    fun openReviewSheet() {
        if (!_uiState.value.canRate) return
        snapshot = snapshot.copy(isReviewSheetOpen = true, reviewErrorMessage = null)
        publishUiState()
    }

    fun dismissReviewSheet() {
        snapshot = snapshot.copy(isReviewSheetOpen = false, reviewErrorMessage = null)
        publishUiState()
    }

    fun submitReview(rating: Int, comment: String?) {
        val currentOrder = snapshot.order ?: return
        if (currentOrder.status != OrderStatus.DELIVERED || snapshot.hasSubmittedReview || snapshot.isSubmittingReview) {
            return
        }
        if (rating !in 1..5) {
            snapshot = snapshot.copy(reviewErrorMessage = "Please select a rating between 1 and 5 stars.")
            publishUiState()
            return
        }
        viewModelScope.launch {
            snapshot = snapshot.copy(isSubmittingReview = true, reviewErrorMessage = null)
            publishUiState()

            val cleanedComment = comment?.trim()?.takeIf { it.isNotEmpty() }
            orderRepository.submitReview(
                orderId = currentOrder.id,
                vendorId = currentOrder.vendorId,
                rating = rating,
                comment = cleanedComment,
            ).onSuccess {
                snapshot = snapshot.copy(
                    isSubmittingReview = false,
                    hasSubmittedReview = true,
                    isReviewSheetOpen = false,
                    reviewErrorMessage = null,
                )
                publishUiState()
                _effects.trySend(OrderTrackingEffect.ShowMessage("Thanks for rating your order!"))
            }.onFailure { error ->
                snapshot = snapshot.copy(
                    isSubmittingReview = false,
                    reviewErrorMessage = error.message ?: "Could not submit your review. Please try again.",
                )
                publishUiState()
            }
        }
    }

    fun cancelOrder(reason: String? = null) {
        val currentOrder = snapshot.order ?: return
        if (!currentOrder.status.canCustomerCancel() || snapshot.isCancelling) return

        viewModelScope.launch {
            snapshot = snapshot.copy(isCancelling = true, errorMessage = null)
            publishUiState()

            orderRepository.cancelOrder(orderId = currentOrder.id, reason = reason)
                .onSuccess { cancelledOrder ->
                    if (snapshot.preferences.pendingPaystackOrderId == currentOrder.id) {
                        preferencesStore.clearPendingPaystack()
                    }
                    snapshot = snapshot.copy(
                        isCancelling = false,
                        order = cancelledOrder,
                        riderCoordinate = null,
                        pendingPaymentMessage = null,
                    )
                    publishUiState()
                    _effects.trySend(OrderTrackingEffect.ShowMessage("Order cancelled."))
                }
                .onFailure { error ->
                    snapshot = snapshot.copy(
                        isCancelling = false,
                        errorMessage = error.message ?: "Could not cancel order.",
                    )
                    publishUiState()
                }
        }
    }

    fun payNow() {
        val currentOrder = snapshot.order ?: return
        if (currentOrder.status != OrderStatus.PENDING_PAYMENT &&
            currentOrder.status != OrderStatus.PAYMENT_FAILED
        ) {
            return
        }
        if (snapshot.isInitializingPayment || snapshot.isVerifyingPayment) return

        viewModelScope.launch {
            snapshot = snapshot.copy(
                isInitializingPayment = true,
                errorMessage = null,
                pendingPaymentMessage = null,
            )
            publishUiState()

            paymentRepository.initializePaystack(orderId = currentOrder.id)
                .onSuccess { initResult ->
                    preferencesStore.setPendingPaystack(
                        reference = initResult.reference,
                        orderId = currentOrder.id,
                    )
                    snapshot = snapshot.copy(
                        isInitializingPayment = false,
                        pendingPaymentMessage = "Complete Mobile Money payment in your browser, then return here.",
                    )
                    publishUiState()
                    _effects.trySend(OrderTrackingEffect.LaunchCustomTab(initResult.authorizationUrl))
                }
                .onFailure { error ->
                    snapshot = snapshot.copy(
                        isInitializingPayment = false,
                        errorMessage = error.message ?: "Could not start Mobile Money payment.",
                    )
                    publishUiState()
                }
        }
    }

    fun onTrackingResumed() {
        val pendingRef = currentPendingReferenceForThisOrder() ?: return
        verifyPayment(explicitReference = pendingRef)
    }

    fun onPaystackCallbackReference(reference: String) {
        val trimmed = reference.trim()
        if (trimmed.isEmpty()) return
        val pendingRef = currentPendingReferenceForThisOrder()
        val isUnpaidOrder = snapshot.order?.status == OrderStatus.PENDING_PAYMENT ||
            snapshot.order?.status == OrderStatus.PAYMENT_FAILED
        if (pendingRef == null && !isUnpaidOrder) {
            return
        }
        verifyPayment(explicitReference = trimmed)
    }

    fun verifyPayment(explicitReference: String? = null) {
        val reference = explicitReference?.trim()?.takeIf { it.isNotEmpty() }
            ?: currentPendingReferenceForThisOrder()
            ?: return
        if (snapshot.inFlightVerifyReference == reference || snapshot.isVerifyingPayment) return

        viewModelScope.launch {
            snapshot = snapshot.copy(
                isVerifyingPayment = true,
                inFlightVerifyReference = reference,
                errorMessage = null,
            )
            publishUiState()

            paymentRepository.verifyPaystack(reference)
                .onSuccess { result ->
                    val updatedOrder = result.order
                    val isPaid = result.verified || updatedOrder?.paymentStatus == PaymentStatus.PAID
                    val isFailed = result.status.equals("failed", ignoreCase = true) ||
                        updatedOrder?.paymentStatus == PaymentStatus.FAILED ||
                        updatedOrder?.status == OrderStatus.PAYMENT_FAILED

                    when {
                        isPaid -> {
                            preferencesStore.clearPendingPaystack()
                            val refreshedSecret = if (snapshot.deliveryCode.isNullOrBlank()) {
                                orderRepository.getOrderSecret(orderId).getOrNull()?.deliveryCode
                            } else {
                                snapshot.deliveryCode
                            }
                            snapshot = snapshot.copy(
                                isVerifyingPayment = false,
                                inFlightVerifyReference = null,
                                order = updatedOrder ?: snapshot.order?.copy(
                                    paymentStatus = PaymentStatus.PAID,
                                    status = OrderStatus.PLACED,
                                ),
                                deliveryCode = refreshedSecret,
                                pendingPaymentMessage = null,
                            )
                            publishUiState()
                            _effects.trySend(OrderTrackingEffect.ShowMessage("Payment confirmed!"))
                        }
                        isFailed -> {
                            preferencesStore.clearPendingPaystack()
                            snapshot = snapshot.copy(
                                isVerifyingPayment = false,
                                inFlightVerifyReference = null,
                                order = updatedOrder ?: snapshot.order?.copy(
                                    paymentStatus = PaymentStatus.FAILED,
                                    status = OrderStatus.PAYMENT_FAILED,
                                ),
                                pendingPaymentMessage = "Payment failed. Tap Pay now to try again.",
                            )
                            publishUiState()
                        }
                        else -> {
                            snapshot = snapshot.copy(
                                isVerifyingPayment = false,
                                inFlightVerifyReference = null,
                                order = updatedOrder ?: snapshot.order,
                                pendingPaymentMessage = "Payment is still processing. Tap Verify payment in a moment.",
                            )
                            publishUiState()
                        }
                    }
                }
                .onFailure { error ->
                    snapshot = snapshot.copy(
                        isVerifyingPayment = false,
                        inFlightVerifyReference = null,
                        pendingPaymentMessage = error.message
                            ?: "Could not verify payment right now. Tap Verify payment to retry.",
                    )
                    publishUiState()
                }
        }
    }

    private suspend fun loadInitialData() {
        snapshot = snapshot.copy(isLoading = true, errorMessage = null)
        publishUiState()

        coroutineScope {
            val orderDeferred = async { orderRepository.getOrderWithItems(orderId) }
            val secretDeferred = async { orderRepository.getOrderSecret(orderId) }
            val trackingDeferred = async { orderRepository.getOrderTrackingDetails(orderId) }
            val reviewedDeferred = async { orderRepository.getReviewedOrderIds() }

            val orderResult = orderDeferred.await()
            val secretResult = secretDeferred.await()
            val trackingResult = trackingDeferred.await()
            val reviewedResult = reviewedDeferred.await()

            orderResult.onFailure { error ->
                snapshot = snapshot.copy(
                    isLoading = false,
                    errorMessage = error.message ?: "Unable to load order details.",
                )
                publishUiState()
                return@coroutineScope
            }

            val orderWithItems = orderResult.getOrThrow()
            val order = orderWithItems.order
            val trackingDetails = trackingResult.getOrNull()
            val reviewedIds = reviewedResult.getOrDefault(emptySet())
            val initialRiderCoord = if (!order.status.isTerminal() &&
                trackingDetails?.currentLat != null &&
                trackingDetails.currentLng != null
            ) {
                MapPoint(trackingDetails.currentLat!!, trackingDetails.currentLng!!)
            } else {
                null
            }
            val vendorCoord = if (orderWithItems.vendorLat != null && orderWithItems.vendorLng != null) {
                MapPoint(orderWithItems.vendorLat!!, orderWithItems.vendorLng!!)
            } else {
                null
            }

            snapshot = snapshot.copy(
                isLoading = false,
                errorMessage = null,
                order = order,
                vendorName = orderWithItems.vendorName,
                vendorCoordinate = vendorCoord,
                items = orderWithItems.items,
                deliveryCode = secretResult.getOrNull()?.deliveryCode ?: snapshot.deliveryCode,
                trackingDetails = trackingDetails,
                riderCoordinate = if (order.status.isTerminal()) null else (snapshot.riderCoordinate ?: initialRiderCoord),
                hasSubmittedReview = order.id in reviewedIds,
            )
            publishUiState()
        }
    }

    private suspend fun onRealtimeOrderUpdate(updatedOrder: Order) {
        val previous = snapshot.order
        val isTerminal = updatedOrder.status.isTerminal()
        snapshot = snapshot.copy(
            order = updatedOrder,
            riderCoordinate = if (isTerminal) null else snapshot.riderCoordinate,
        )
        publishUiState()

        if (!isTerminal && updatedOrder.riderId != null && snapshot.trackingDetails?.riderAssigned != true) {
            orderRepository.getOrderTrackingDetails(orderId).onSuccess { details ->
                val latestStatus = snapshot.order?.status
                val coord = if (latestStatus?.isTerminal() != true &&
                    details.currentLat != null &&
                    details.currentLng != null
                ) {
                    MapPoint(details.currentLat!!, details.currentLng!!)
                } else {
                    snapshot.riderCoordinate
                }
                snapshot = snapshot.copy(
                    trackingDetails = details,
                    riderCoordinate = if (latestStatus?.isTerminal() == true) null else coord,
                )
                publishUiState()
            }
        }

        if (!isTerminal && snapshot.deliveryCode.isNullOrBlank() && previous?.status != updatedOrder.status) {
            orderRepository.getOrderSecret(orderId).onSuccess { secret ->
                if (secret != null) {
                    snapshot = snapshot.copy(deliveryCode = secret.deliveryCode)
                    publishUiState()
                }
            }
        }
    }

    private fun currentPendingReferenceForThisOrder(): String? {
        val prefs = snapshot.preferences
        return if (prefs.pendingPaystackOrderId == orderId) {
            prefs.pendingPaystackReference?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }

    private fun publishUiState() {
        val order = snapshot.order
        val isTerminal = order?.status?.isTerminal() == true
        val showPinBanner = order != null &&
            !isTerminal &&
            order.status != OrderStatus.PENDING_PAYMENT &&
            order.status != OrderStatus.PAYMENT_FAILED &&
            !snapshot.deliveryCode.isNullOrBlank()

        val destinationCoordinate = if (
            order != null &&
            order.fulfillmentMode == FulfillmentMode.DELIVERY &&
            order.deliveryLat != null &&
            order.deliveryLng != null
        ) {
            MapPoint(order.deliveryLat!!, order.deliveryLng!!)
        } else {
            null
        }

        val showActiveRiderCard = order != null &&
            !isTerminal &&
            snapshot.trackingDetails?.riderAssigned == true

        _uiState.value = OrderTrackingUiState(
            orderId = orderId,
            isLoading = snapshot.isLoading,
            errorMessage = snapshot.errorMessage,
            order = order,
            vendorName = snapshot.vendorName,
            items = snapshot.items,
            deliveryCode = snapshot.deliveryCode,
            trackingDetails = snapshot.trackingDetails,
            vendorCoordinate = snapshot.vendorCoordinate,
            destinationCoordinate = destinationCoordinate,
            riderCoordinate = if (isTerminal) null else snapshot.riderCoordinate,
            showPinBanner = showPinBanner,
            showActiveRiderCard = showActiveRiderCard,
            hasSubmittedReview = snapshot.hasSubmittedReview,
            isOrderSummaryExpanded = snapshot.isOrderSummaryExpanded,
            isHelpDialogOpen = snapshot.isHelpDialogOpen,
            isReviewSheetOpen = snapshot.isReviewSheetOpen,
            isCancelling = snapshot.isCancelling,
            isInitializingPayment = snapshot.isInitializingPayment,
            isVerifyingPayment = snapshot.isVerifyingPayment,
            pendingPaystackReference = currentPendingReferenceForThisOrder(),
            pendingPaymentMessage = snapshot.pendingPaymentMessage,
            isSubmittingReview = snapshot.isSubmittingReview,
            reviewErrorMessage = snapshot.reviewErrorMessage,
        )
    }
}
