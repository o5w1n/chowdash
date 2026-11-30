package com.chowdash.customer.feature.chat

import com.chowdash.core.model.OrderMessage
import com.chowdash.core.model.OrderStatus
import com.chowdash.customer.fakes.FakeChatRepository
import com.chowdash.customer.fakes.FakeOrderRepository
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OrderChatViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsHistorySendsMessageAndDeduplicatesRealtimeMessages() = runTest {
        val activeOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PICKED_UP,
            riderId = "rider-1",
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[activeOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = activeOrder)
        }
        val chatRepository = FakeChatRepository()

        val viewModel = OrderChatViewModel(
            orderId = activeOrder.id,
            orderRepository = orderRepository,
            chatRepository = chatRepository,
        )

        val initialState = viewModel.uiState.value
        assertFalse(initialState.isLoading)
        assertFalse(initialState.isReadOnly)
        assertNull(initialState.readOnlyBannerText)
        assertEquals(1, initialState.messages.size)
        assertEquals("Heading to Hostel Block A now", initialState.messages.first().body)

        viewModel.onDraftChange("I am right by the main gate")
        viewModel.sendMessage()

        assertEquals(listOf(activeOrder.id to "I am right by the main gate"), chatRepository.sendMessageCalls)
        assertEquals("", viewModel.uiState.value.draftMessage)
        // FakeChatRepository returns AND emits the sent message; dedupe must keep count at 2.
        assertEquals(2, viewModel.uiState.value.messages.size)

        val riderReply = OrderMessage(
            id = 99L,
            orderId = activeOrder.id,
            senderId = "rider-1",
            senderRole = "rider",
            body = "See you in 1 minute!",
            createdAt = "2026-11-30T18:16:00Z",
        )
        chatRepository.emitIncomingMessage(riderReply)
        chatRepository.emitIncomingMessage(riderReply)

        assertEquals(3, viewModel.uiState.value.messages.size)
        assertEquals("See you in 1 minute!", viewModel.uiState.value.messages.last().body)
    }

    @Test
    fun realtimeDeliveredTransitionSetsReadOnlyPreservesHistoryAndRejectsSendMessage() = runTest {
        val activeOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PICKED_UP,
            riderId = "rider-1",
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[activeOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = activeOrder)
        }
        val chatRepository = FakeChatRepository()

        val viewModel = OrderChatViewModel(
            orderId = activeOrder.id,
            orderRepository = orderRepository,
            chatRepository = chatRepository,
        )
        assertFalse(viewModel.uiState.value.isReadOnly)
        assertEquals(1, viewModel.uiState.value.messages.size)

        orderRepository.emitOrderUpdate(activeOrder.copy(status = OrderStatus.DELIVERED))

        val terminalState = viewModel.uiState.value
        assertTrue(terminalState.isReadOnly)
        assertEquals("Chat closed — order completed/cancelled", terminalState.readOnlyBannerText)
        assertEquals(1, terminalState.messages.size)

        viewModel.onDraftChange("Thanks for the delivery!")
        viewModel.sendMessage()

        assertTrue(chatRepository.sendMessageCalls.isEmpty())
        assertEquals(1, viewModel.uiState.value.messages.size)
    }

    @Test
    fun realtimeCancelledTransitionSetsReadOnlyPreservesHistoryAndRejectsSendMessage() = runTest {
        val activeOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PREPARING,
            riderId = "rider-1",
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[activeOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = activeOrder)
        }
        val chatRepository = FakeChatRepository()

        val viewModel = OrderChatViewModel(
            orderId = activeOrder.id,
            orderRepository = orderRepository,
            chatRepository = chatRepository,
        )
        assertFalse(viewModel.uiState.value.isReadOnly)

        orderRepository.emitOrderUpdate(activeOrder.copy(status = OrderStatus.CANCELLED))

        val terminalState = viewModel.uiState.value
        assertTrue(terminalState.isReadOnly)
        assertEquals("Chat closed — order completed/cancelled", terminalState.readOnlyBannerText)
        assertEquals(1, terminalState.messages.size)

        viewModel.onDraftChange("Hello?")
        viewModel.sendMessage()

        assertTrue(chatRepository.sendMessageCalls.isEmpty())
    }

    @Test
    fun chatIsReadOnlyBeforeRiderAssignmentAndRejectsSendMessage() = runTest {
        val unassignedOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PREPARING,
            riderId = null,
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[unassignedOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = unassignedOrder)
        }
        val chatRepository = FakeChatRepository()

        val viewModel = OrderChatViewModel(
            orderId = unassignedOrder.id,
            orderRepository = orderRepository,
            chatRepository = chatRepository,
        )

        assertTrue(viewModel.uiState.value.isReadOnly)
        viewModel.onDraftChange("Anyone there?")
        viewModel.sendMessage()

        assertTrue(chatRepository.sendMessageCalls.isEmpty())
    }
}
