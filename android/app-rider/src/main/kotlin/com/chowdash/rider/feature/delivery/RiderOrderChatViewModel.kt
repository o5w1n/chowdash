package com.chowdash.rider.feature.delivery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.OrderMessage
import com.chowdash.core.supabase.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val RIDER_CHAT_READ_ONLY_BANNER =
    "Chat is read-only until the vendor starts preparing this order."

data class RiderOrderChatUiState(
    val orderId: Long,
    val isChatWritable: Boolean,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val messages: List<OrderMessage> = emptyList(),
    val draftMessage: String = "",
    val isSending: Boolean = false,
    val readOnlyBannerText: String? = if (isChatWritable) null else RIDER_CHAT_READ_ONLY_BANNER,
)

class RiderOrderChatViewModel(
    private val orderId: Long,
    private val isChatWritable: Boolean,
    private val chatRepository: ChatRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RiderOrderChatUiState(
            orderId = orderId,
            isChatWritable = isChatWritable,
        ),
    )
    val uiState: StateFlow<RiderOrderChatUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            loadHistory()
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
            loadHistory()
        }
    }

    fun onDraftChange(value: String) {
        _uiState.update { it.copy(draftMessage = value, errorMessage = null) }
    }

    fun sendMessage() {
        val current = _uiState.value
        if (!current.isChatWritable || current.isSending) return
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
                            errorMessage = error.message
                                ?: "Could not send message. Please try again.",
                        )
                    }
                }
        }
    }

    private suspend fun loadHistory() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        chatRepository.getOrderMessages(orderId).fold(
            onSuccess = { loaded ->
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        errorMessage = null,
                        messages = dedupeAndSort(current.messages + loaded),
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Unable to load chat messages.",
                    )
                }
            },
        )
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

    private fun dedupeAndSort(items: List<OrderMessage>): List<OrderMessage> =
        items.associateBy { it.id }
            .values
            .sortedWith(compareBy<OrderMessage> { it.createdAt }.thenBy { it.id })
}
