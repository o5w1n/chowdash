package com.chowdash.vendor.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface VendorOrderDetailEvent {
    data class DialPhone(val phone: String) : VendorOrderDetailEvent
}

data class VendorOrderDetailUiState(
    val orderId: Long,
    val orderWithItems: OrderWithItems? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isActionInProgress: Boolean = false,
    val isContactLoading: Boolean = false,
    val errorMessage: String? = null,
    val actionErrorMessage: String? = null,
    val showPinDialog: Boolean = false,
    val pinInput: String = "",
    val isConfirmingPin: Boolean = false,
    val pinError: String? = null,
    val isPinLocked: Boolean = false,
) {
    val order: Order?
        get() = orderWithItems?.order

    val canCallCustomer: Boolean
        get() = order?.status in ACTIVE_CONTACT_STATUSES

    val canConfirmPickupPin: Boolean
        get() = order?.fulfillmentMode == FulfillmentMode.PICKUP &&
            order?.status == OrderStatus.READY_FOR_PICKUP

    val canRejectOrder: Boolean
        get() = order?.status == OrderStatus.PLACED

    val canCancelOrder: Boolean
        get() = order?.status == OrderStatus.ACCEPTED || order?.status == OrderStatus.PREPARING

    companion object {
        private val ACTIVE_CONTACT_STATUSES = setOf(
            OrderStatus.PLACED,
            OrderStatus.ACCEPTED,
            OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.PICKED_UP,
        )
    }
}

class VendorOrderDetailViewModel(
    private val orderId: Long,
    private val vendorRepository: VendorRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VendorOrderDetailUiState(orderId = orderId))
    val uiState: StateFlow<VendorOrderDetailUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VendorOrderDetailEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<VendorOrderDetailEvent> = _events.asSharedFlow()

    init {
        loadOrder(isRefresh = false)
    }

    fun refresh() {
        loadOrder(isRefresh = _uiState.value.orderWithItems != null)
    }

    fun acceptOrder() {
        runOrderMutation {
            vendorRepository.respondToOrder(orderId = orderId, accept = true, reason = null)
        }
    }

    fun rejectOrder(reason: String) {
        val trimmed = reason.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(actionErrorMessage = "Please provide a reason for rejecting this order.") }
            return
        }
        runOrderMutation {
            vendorRepository.respondToOrder(orderId = orderId, accept = false, reason = trimmed)
        }
    }

    fun advanceOrderStatus(nextStatus: OrderStatus) {
        runOrderMutation {
            vendorRepository.updateOrderStatus(orderId = orderId, nextStatus = nextStatus)
        }
    }

    fun cancelOrder(reason: String) {
        val trimmed = reason.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(actionErrorMessage = "Please provide a reason for cancelling this order.") }
            return
        }
        runOrderMutation {
            vendorRepository.cancelOrder(orderId = orderId, reason = trimmed)
        }
    }

    fun callCustomer() {
        val state = _uiState.value
        if (!state.canCallCustomer || state.isContactLoading) return

        _uiState.update { it.copy(isContactLoading = true, actionErrorMessage = null) }
        viewModelScope.launch {
            vendorRepository.getActiveOrderContact(orderId).fold(
                onSuccess = { contact ->
                    val phone = contact.phone?.trim()?.takeIf { it.isNotEmpty() }
                    if (phone == null) {
                        _uiState.update {
                            it.copy(
                                isContactLoading = false,
                                actionErrorMessage = "Customer phone number is not available for this order.",
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isContactLoading = false, actionErrorMessage = null) }
                        _events.emit(VendorOrderDetailEvent.DialPhone(phone))
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isContactLoading = false,
                            actionErrorMessage = error.message ?: "Unable to fetch customer contact.",
                        )
                    }
                },
            )
        }
    }

    fun openPinDialog() {
        if (!_uiState.value.canConfirmPickupPin) return
        _uiState.update {
            it.copy(
                showPinDialog = true,
                pinInput = "",
                pinError = if (it.isPinLocked) PIN_LOCKED_MESSAGE else null,
            )
        }
    }

    fun dismissPinDialog() {
        if (_uiState.value.isConfirmingPin) return
        _uiState.update {
            it.copy(
                showPinDialog = false,
                pinError = if (it.isPinLocked) it.pinError else null,
            )
        }
    }

    fun onPinInputChange(value: String) {
        val filtered = value.filter(Char::isDigit).take(4)
        _uiState.update { state ->
            state.copy(
                pinInput = filtered,
                pinError = if (state.isPinLocked) state.pinError else null,
            )
        }
    }

    fun confirmPickup(code: String = _uiState.value.pinInput) {
        val current = _uiState.value
        if (current.isConfirmingPin || current.isPinLocked) return

        val trimmed = code.trim()
        if (trimmed.length != 4 || !trimmed.all(Char::isDigit)) {
            _uiState.update {
                it.copy(pinError = "Enter a valid 4-digit pickup code.")
            }
            return
        }

        _uiState.update {
            it.copy(
                pinInput = trimmed,
                isConfirmingPin = true,
                pinError = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.confirmPickupOrder(orderId = orderId, customerCode = trimmed).fold(
                onSuccess = { returnedOrder ->
                    if (returnedOrder.status == OrderStatus.DELIVERED) {
                        _uiState.update { state ->
                            state.copy(
                                orderWithItems = state.orderWithItems?.copy(order = returnedOrder),
                                showPinDialog = false,
                                pinInput = "",
                                isConfirmingPin = false,
                                pinError = null,
                                isPinLocked = false,
                            )
                        }
                    } else {
                        // Phase 1 RPC returns HTTP 200 with unchanged READY_FOR_PICKUP on wrong PIN attempts 1-5
                        _uiState.update { state ->
                            state.copy(
                                orderWithItems = state.orderWithItems?.copy(order = returnedOrder),
                                showPinDialog = true,
                                isConfirmingPin = false,
                                pinError = WRONG_PIN_MESSAGE,
                            )
                        }
                    }
                },
                onFailure = { error ->
                    val appError = (error as? AppErrorException)?.error
                    val isLocked = appError is AppError.Unauthorized && appError.code == "42501"
                    _uiState.update { state ->
                        state.copy(
                            showPinDialog = true,
                            isConfirmingPin = false,
                            isPinLocked = isLocked || state.isPinLocked,
                            pinError = if (isLocked) {
                                PIN_LOCKED_MESSAGE
                            } else {
                                error.message ?: "Unable to verify pickup code. Please try again."
                            },
                        )
                    }
                },
            )
        }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionErrorMessage = null) }
    }

    private fun loadOrder(isRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { state ->
                if (isRefresh) {
                    state.copy(isRefreshing = true, actionErrorMessage = null)
                } else {
                    state.copy(isLoading = true, errorMessage = null)
                }
            }

            vendorRepository.getVendorOrderWithItems(orderId).fold(
                onSuccess = { detail ->
                    _uiState.update {
                        it.copy(
                            orderWithItems = detail,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to load order details."
                    _uiState.update { state ->
                        if (isRefresh && state.orderWithItems != null) {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                actionErrorMessage = message,
                            )
                        } else {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = message,
                            )
                        }
                    }
                },
            )
        }
    }

    private fun runOrderMutation(block: suspend () -> Result<Order>) {
        if (_uiState.value.isActionInProgress) return
        _uiState.update { it.copy(isActionInProgress = true, actionErrorMessage = null) }

        viewModelScope.launch {
            block().fold(
                onSuccess = { updatedOrder ->
                    _uiState.update { state ->
                        state.copy(
                            orderWithItems = state.orderWithItems?.copy(order = updatedOrder),
                            isActionInProgress = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            actionErrorMessage = error.message ?: "Order update failed. Please try again.",
                        )
                    }
                },
            )
        }
    }

    companion object {
        const val WRONG_PIN_MESSAGE =
            "Incorrect 4-digit pickup code. Ask the customer to check their order screen and try again."
        const val PIN_LOCKED_MESSAGE =
            "Pickup PIN is locked after too many failed attempts. Contact ChowDash Admin for manual override."
    }
}
