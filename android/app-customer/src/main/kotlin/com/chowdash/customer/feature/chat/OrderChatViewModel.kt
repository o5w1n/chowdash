package com.chowdash.customer.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderMessage
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.supabase.ChatRepository
import com.chowdash.core.supabase.OrderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val CHAT_CLOSED_BANNER = "Chat closed — order completed/cancelled"
private const val CHAT_WAITING_RIDER_BANNER = "Chat opens once a rider is assigned to your order."
private const val CHAT_WAITING_PREP_BANNER = "Chat opens once your order is being prepared."

data class OrderChatUiState(
    val orderId: Long,
    val orderCode: String = "",
    val orderStatus: OrderStatus? = null,
    val riderId: String? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val messages: List<OrderMessage> = emptyList(),
    val draftMessage: String = "",
    val isSending: Boolean = false,
    val isReadOnly: Boolean = true,
    val readOnlyBannerText: String? = null,
)

class OrderChatViewModel(
    private val orderId: Long,
    private val orderRepository: OrderRepository,
    private val chatRepository: ChatRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrderChatUiState(orderId = orderId))
    val uiState: StateFlow<OrderChatUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            loadInitialChat()
        }
        viewModelScope.launch {
            orderRepository.observeOrder(orderId)
                .catch { /* Non-fatal stream drop */ }
                .collect { updatedOrder ->
                    applyOrderState(updatedOrder)
                }
        }
        viewModelScope.launch {
            chatRepository.observeOrderMessages(orderId)
                .catch { /* Non-fatal stream drop */ }
                .collect { incoming ->
                    if (incoming.orderId == orderId) {
                        mergeMessage(incoming)
                    }
                }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            loadInitialChat()
        }
    }

    fun onDraftChange(value: String) {
        _uiState.update { it.copy(draftMessage = value, errorMessage = null) }
    }

    fun sendMessage() {
        val current = _uiState.value
        if (current.isReadOnly || current.isSending) return
        val body = current.draftMessage.trim()
        if (body.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSending = true, errorMessage = null) }
            chatRepository.sendOrderMessage(orderId = orderId, body = body)
                .onSuccess { sent ->
                    _uiState.update { state ->
                        state.copy(
                            isSending = false,
                            draftMessage = "",
                            messages = dedupeAndSort(state.messages + sent),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        state.copy(
                            isSending = false,
                            errorMessage = error.message ?: "Could not send message. Please try again.",
                        )
                    }
                }
        }
    }

    private suspend fun loadInitialChat() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        coroutineScope {
            val orderDeferred = async { orderRepository.getOrderWithItems(orderId) }
            val messagesDeferred = async { chatRepository.getOrderMessages(orderId) }

            val orderResult = orderDeferred.await()
            val messagesResult = messagesDeferred.await()

            val order = orderResult.getOrNull()?.order
            val loadedMessages = messagesResult.getOrNull()
            val error = orderResult.exceptionOrNull() ?: messagesResult.exceptionOrNull()

            _uiState.update { current ->
                val mergedMessages = if (loadedMessages != null) {
                    dedupeAndSort(current.messages + loadedMessages)
                } else {
                    current.messages
                }
                val (readOnly, banner) = computeReadOnlyState(
                    status = order?.status ?: current.orderStatus,
                    riderId = order?.riderId ?: current.riderId,
                )
                current.copy(
                    orderCode = order?.orderCode ?: current.orderCode,
                    orderStatus = order?.status ?: current.orderStatus,
                    riderId = order?.riderId ?: current.riderId,
                    isLoading = false,
                    errorMessage = error?.message,
                    messages = mergedMessages,
                    isReadOnly = readOnly,
                    readOnlyBannerText = banner,
                )
            }
        }
    }

    private fun applyOrderState(order: Order) {
        val (readOnly, banner) = computeReadOnlyState(
            status = order.status,
            riderId = order.riderId,
        )
        _uiState.update { current ->
            current.copy(
                orderCode = order.orderCode,
                orderStatus = order.status,
                riderId = order.riderId,
                isReadOnly = readOnly,
                readOnlyBannerText = banner,
            )
        }
    }

    private fun mergeMessage(message: OrderMessage) {
        _uiState.update { current ->
            if (current.messages.any { it.id == message.id }) {
                current
            } else {
                current.copy(messages = dedupeAndSort(current.messages + message))
            }
        }
    }

    private fun computeReadOnlyState(
        status: OrderStatus?,
        riderId: String?,
    ): Pair<Boolean, String?> = when {
        status == null -> true to null
        status.isTerminal() -> true to CHAT_CLOSED_BANNER
        riderId.isNullOrBlank() -> true to CHAT_WAITING_RIDER_BANNER
        !status.isChatWritable() -> true to CHAT_WAITING_PREP_BANNER
        else -> false to null
    }

    private fun dedupeAndSort(items: List<OrderMessage>): List<OrderMessage> =
        items.associateBy { it.id }
            .values
            .sortedWith(compareBy<OrderMessage> { it.createdAt }.thenBy { it.id })
}
