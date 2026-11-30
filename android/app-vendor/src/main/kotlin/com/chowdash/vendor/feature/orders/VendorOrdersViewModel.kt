package com.chowdash.vendor.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.VendorOrderTab
import com.chowdash.core.model.toVendorOrderTab
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VendorOrdersUiState(
    val vendor: ManagedVendor,
    val isSuspended: Boolean = !vendor.isActive,
    val isOpen: Boolean = vendor.isOpen,
    val isTogglingOpen: Boolean = false,
    val selectedTab: VendorOrderTab = VendorOrderTab.NEW,
    val newOrders: List<Order> = emptyList(),
    val activeOrders: List<Order> = emptyList(),
    val historyOrders: List<Order> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val busyOrderIds: Set<Long> = emptySet(),
    val errorMessage: String? = null,
    val actionErrorMessage: String? = null,
)

class VendorOrdersViewModel(
    initialVendor: ManagedVendor,
    private val vendorRepository: VendorRepository,
    private val onVendorUpdated: (ManagedVendor) -> Unit = {},
) : ViewModel() {

    private val vendorId: Long = initialVendor.id
    private val ordersById = linkedMapOf<Long, Order>()
    private var hasLoadedOnce = false

    private val _uiState = MutableStateFlow(VendorOrdersUiState(vendor = initialVendor))
    val uiState: StateFlow<VendorOrdersUiState> = _uiState.asStateFlow()

    init {
        refresh(silent = false)
        observeRealtimeOrders()
    }

    fun updateVendor(vendor: ManagedVendor) {
        if (vendor.id != vendorId) return
        _uiState.update { state ->
            state.copy(
                vendor = vendor,
                isSuspended = !vendor.isActive,
                isOpen = if (state.isTogglingOpen) state.isOpen else vendor.isOpen,
            )
        }
    }

    fun selectTab(tab: VendorOrderTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { state ->
                    if (hasLoadedOnce) {
                        state.copy(isRefreshing = true, errorMessage = null)
                    } else {
                        state.copy(isLoading = true, errorMessage = null)
                    }
                }
            }

            vendorRepository.getVendorOrders(vendorId).fold(
                onSuccess = { fetched ->
                    hasLoadedOnce = true
                    ordersById.clear()
                    fetched
                        .filter { it.status.toVendorOrderTab() != null }
                        .forEach { order -> ordersById[order.id] = order }
                    publishOrders(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = null,
                    )
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to load orders. Please try again."
                    _uiState.update { state ->
                        if (silent && hasLoadedOnce) {
                            state.copy(isLoading = false, isRefreshing = false)
                        } else {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = if (hasLoadedOnce) state.errorMessage else message,
                                actionErrorMessage = if (hasLoadedOnce) message else state.actionErrorMessage,
                            )
                        }
                    }
                },
            )
        }
    }

    fun toggleStoreOpen(targetOpen: Boolean) {
        val current = _uiState.value
        if (current.isSuspended || !current.vendor.isActive || current.isTogglingOpen) return

        val previousOpen = current.isOpen
        _uiState.update {
            it.copy(
                isOpen = targetOpen,
                isTogglingOpen = true,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.setVendorOpen(vendorId, targetOpen).fold(
                onSuccess = { updatedVendor ->
                    _uiState.update {
                        it.copy(
                            vendor = updatedVendor,
                            isSuspended = !updatedVendor.isActive,
                            isOpen = updatedVendor.isOpen,
                            isTogglingOpen = false,
                            actionErrorMessage = null,
                        )
                    }
                    onVendorUpdated(updatedVendor)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isOpen = previousOpen,
                            isTogglingOpen = false,
                            actionErrorMessage = error.message ?: "Unable to update store status.",
                        )
                    }
                },
            )
        }
    }

    fun acceptOrder(orderId: Long) {
        runOrderMutation(orderId) {
            vendorRepository.respondToOrder(orderId = orderId, accept = true, reason = null)
        }
    }

    fun rejectOrder(orderId: Long, reason: String?) {
        val cleanedReason = reason?.trim()?.takeIf { it.isNotEmpty() }
        runOrderMutation(orderId) {
            vendorRepository.respondToOrder(orderId = orderId, accept = false, reason = cleanedReason)
        }
    }

    fun advanceOrderStatus(orderId: Long, nextStatus: OrderStatus) {
        runOrderMutation(orderId) {
            vendorRepository.updateOrderStatus(orderId = orderId, nextStatus = nextStatus)
        }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionErrorMessage = null) }
    }

    private fun observeRealtimeOrders() {
        viewModelScope.launch {
            vendorRepository.observeVendorOrders(vendorId)
                .catch { /* Keep queue intact; ON_RESUME and pull-to-refresh recover missed updates. */ }
                .collect { incoming ->
                    if (incoming.vendorId != vendorId) return@collect
                    applyOrderUpdate(incoming)
                }
        }
    }

    private fun runOrderMutation(
        orderId: Long,
        block: suspend () -> Result<Order>,
    ) {
        if (orderId in _uiState.value.busyOrderIds) return
        _uiState.update {
            it.copy(
                busyOrderIds = it.busyOrderIds + orderId,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            block().fold(
                onSuccess = { updatedOrder ->
                    _uiState.update { it.copy(busyOrderIds = it.busyOrderIds - orderId) }
                    applyOrderUpdate(updatedOrder)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            busyOrderIds = it.busyOrderIds - orderId,
                            actionErrorMessage = error.message ?: "Order update failed. Please try again.",
                        )
                    }
                },
            )
        }
    }

    private fun applyOrderUpdate(order: Order) {
        val tab = order.status.toVendorOrderTab()
        if (tab == null) {
            ordersById.remove(order.id)
        } else {
            ordersById[order.id] = order
        }
        publishOrders(
            isLoading = _uiState.value.isLoading,
            isRefreshing = _uiState.value.isRefreshing,
            errorMessage = _uiState.value.errorMessage,
        )
    }

    private fun publishOrders(
        isLoading: Boolean,
        isRefreshing: Boolean,
        errorMessage: String?,
    ) {
        val sorted = ordersById.values.sortedWith(
            compareByDescending<Order> { it.createdAt.orEmpty() }
                .thenByDescending { it.id },
        )
        val newList = mutableListOf<Order>()
        val activeList = mutableListOf<Order>()
        val historyList = mutableListOf<Order>()

        for (order in sorted) {
            when (order.status.toVendorOrderTab()) {
                VendorOrderTab.NEW -> newList += order
                VendorOrderTab.ACTIVE -> activeList += order
                VendorOrderTab.HISTORY -> historyList += order
                null -> Unit
            }
        }

        _uiState.update { state ->
            state.copy(
                newOrders = newList,
                activeOrders = activeList,
                historyOrders = historyList,
                isLoading = isLoading,
                isRefreshing = isRefreshing,
                errorMessage = errorMessage,
            )
        }
    }
}
