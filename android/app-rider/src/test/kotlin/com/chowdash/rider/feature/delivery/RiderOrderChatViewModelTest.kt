package com.chowdash.rider.feature.delivery

import com.chowdash.core.model.OrderMessage
import com.chowdash.rider.fakes.FakeChatRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RiderOrderChatViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads message history and sends message when chat is writable`() = runTest {
        val orderId = 803L
        val existing = OrderMessage(
            id = 1L,
            orderId = orderId,
            senderId = "cust-1",
            senderRole = "customer",
            body = "Please call when you reach Hostel Block A.",
            createdAt = "2026-12-01T11:20:00Z",
        )
        val chatRepo = FakeChatRepository().apply {
            messagesByOrderId[orderId] = mutableListOf(existing)
        }

        val viewModel = RiderOrderChatViewModel(
            orderId = orderId,
            isChatWritable = true,
            chatRepository = chatRepo,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.isChatWritable)
        assertNull(viewModel.uiState.value.readOnlyBannerText)
        assertEquals(listOf(existing), viewModel.uiState.value.messages)

        viewModel.onDraftChange("On my way now!")
        viewModel.sendMessage()
        advanceUntilIdle()

        assertEquals(listOf(orderId to "On my way now!"), chatRepo.sentMessages)
        assertEquals("", viewModel.uiState.value.draftMessage)
        assertEquals(2, viewModel.uiState.value.messages.size)
        assertEquals("On my way now!", viewModel.uiState.value.messages.last().body)
    }

    @Test
    fun `blocks sending and exposes read-only banner when isChatWritable is false`() = runTest {
        val orderId = 810L
        val chatRepo = FakeChatRepository()

        val viewModel = RiderOrderChatViewModel(
            orderId = orderId,
            isChatWritable = false,
            chatRepository = chatRepo,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isChatWritable)
        assertNotNull(viewModel.uiState.value.readOnlyBannerText)

        viewModel.onDraftChange("Hello customer")
        viewModel.sendMessage()
        advanceUntilIdle()

        assertTrue(chatRepo.sentMessages.isEmpty())
        assertTrue(viewModel.uiState.value.messages.isEmpty())
    }

    @Test
    fun `appends realtime incoming messages for this order without duplicates`() = runTest {
        val orderId = 803L
        val chatRepo = FakeChatRepository()

        val viewModel = RiderOrderChatViewModel(
            orderId = orderId,
            isChatWritable = true,
            chatRepository = chatRepo,
        )
        runCurrent()

        val incoming = OrderMessage(
            id = 55L,
            orderId = orderId,
            senderId = "cust-1",
            senderRole = "customer",
            body = "I am waiting at the gate.",
            createdAt = "2026-12-01T11:25:00Z",
        )
        val otherOrderMessage = OrderMessage(
            id = 56L,
            orderId = 999L,
            senderId = "cust-2",
            senderRole = "customer",
            body = "Wrong order",
            createdAt = "2026-12-01T11:26:00Z",
        )
        val riderSelfMessage = OrderMessage(
            id = 55L, // duplicate id
            orderId = orderId,
            senderId = RiderTestFixtures.RIDER_UID,
            senderRole = "rider",
            body = "Duplicate should be ignored",
            createdAt = "2026-12-01T11:25:00Z",
        )

        chatRepo.emitIncomingMessage(incoming)
        chatRepo.emitIncomingMessage(otherOrderMessage)
        chatRepo.emitIncomingMessage(riderSelfMessage)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.messages.size)
        assertEquals(incoming, viewModel.uiState.value.messages.single())
    }
}
