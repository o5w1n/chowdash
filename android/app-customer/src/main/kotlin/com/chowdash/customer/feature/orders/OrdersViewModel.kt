package com.chowdash.customer.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.OrderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OrdersTab {
    ACTIVE,
    PAST,
}

data class CustomerOrderSummary(
    val order: Order,
    val vendorName: String,
    val isReviewed: Boolean,
) {
    val isRateable: Boolean
        get() = order.status == OrderStatus.DELIVERED && !isReviewed
}

data class OrdersUiState(
    val isLoading: Boolean = true,
    val isAuthenticated: Boolean = false,
    val selectedTab: OrdersTab = OrdersTab.ACTIVE,
    val activeOrders: List<CustomerOrderSummary> = emptyList(),
    val pastOrders: List<CustomerOrderSummary> = emptyList(),
    val reviewTarget: CustomerOrderSummary? = null,
    val isSubmittingReview: Boolean = false,
    val reviewErrorMessage: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

class OrdersViewModel(
    private val authRepository: AuthRepository,
    private val orderRepository: OrderRepository,
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrdersUiState())
    val uiState: StateFlow<OrdersUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.sessionStatus.collectLatest { status ->
                when (status) {
                    AuthSessionState.INITIALIZING -> {
                        _uiState.update { it.copy(isLoading = true) }
                    }
                    AuthSessionState.UNAUTHENTICATED -> {
                        _uiState.update {
                            OrdersUiState(
                                isLoading = false,
                                isAuthenticated = false,
                            )
                        }
                    }
                    AuthSessionState.AUTHENTICATED -> {
                        loadOrders()
                    }
                }
            }
        }
    }

    fun refresh() {
        if (!_uiState.value.isAuthenticated) return
        viewModelScope.launch {
            loadOrders()
        }
    }

    fun selectTab(tab: OrdersTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openReviewSheet(summary: CustomerOrderSummary) {
        if (!summary.isRateable) return
        _uiState.update {
            it.copy(
                reviewTarget = summary,
                reviewErrorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun dismissReviewSheet() {
        _uiState.update {
            it.copy(
                reviewTarget = null,
                reviewErrorMessage = null,
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun submitReview(rating: Int, comment: String?) {
        val target = _uiState.value.reviewTarget ?: return
        if (_uiState.value.isSubmittingReview) return
        if (rating !in 1..5) {
            _uiState.update {
                it.copy(reviewErrorMessage = "Please select a rating between 1 and 5 stars.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingReview = true, reviewErrorMessage = null) }
            val cleanedComment = comment?.trim()?.takeIf { it.isNotEmpty() }
            orderRepository.submitReview(
                orderId = target.order.id,
                vendorId = target.order.vendorId,
                rating = rating,
                comment = cleanedComment,
            ).onSuccess {
                _uiState.update { state ->
                    state.copy(
                        isSubmittingReview = false,
                        reviewTarget = null,
                        reviewErrorMessage = null,
                        statusMessage = "Thanks for rating ${target.vendorName}!",
                        pastOrders = state.pastOrders.map { item ->
                            if (item.order.id == target.order.id) {
                                item.copy(isReviewed = true)
                            } else {
                                item
                            }
                        },
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmittingReview = false,
                        reviewErrorMessage = error.message ?: "Could not submit your review.",
                    )
                }
            }
        }
    }

    private suspend fun loadOrders() {
        _uiState.update { it.copy(isLoading = true, isAuthenticated = true, errorMessage = null) }

        coroutineScope {
            val ordersDeferred = async { orderRepository.getCustomerOrders() }
            val reviewedDeferred = async { orderRepository.getReviewedOrderIds() }
            val vendorsDeferred = async { catalogRepository.getVendors() }

            val ordersResult = ordersDeferred.await()
            val reviewedResult = reviewedDeferred.await()
            val vendorsResult = vendorsDeferred.await()

            ordersResult.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isAuthenticated = true,
                        errorMessage = error.message ?: "Could not load your orders.",
                    )
                }
                return@coroutineScope
            }

            val vendorNameById = vendorsResult.getOrDefault(emptyList())
                .associate { it.id to it.name }
            val reviewedIds = reviewedResult.getOrDefault(emptySet())
            val sortedOrders = ordersResult.getOrDefault(emptyList())
                .sortedWith(
                    compareByDescending<Order> { it.createdAt ?: it.placedAt ?: "" }
                        .thenByDescending { it.id },
                )

            val summaries = sortedOrders.map { order ->
                CustomerOrderSummary(
                    order = order,
                    vendorName = vendorNameById[order.vendorId] ?: "Vendor #${order.vendorId}",
                    isReviewed = order.id in reviewedIds,
                )
            }

            val active = summaries.filter { !it.order.status.isTerminal() }
            val past = summaries.filter { it.order.status.isTerminal() }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isAuthenticated = true,
                    activeOrders = active,
                    pastOrders = past,
                    errorMessage = null,
                )
            }
        }
    }
}
