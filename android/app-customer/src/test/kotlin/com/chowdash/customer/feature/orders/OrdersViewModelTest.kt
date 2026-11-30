package com.chowdash.customer.feature.orders

import com.chowdash.core.model.OrderStatus
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.customer.fakes.FakeAuthRepository
import com.chowdash.customer.fakes.FakeCatalogRepository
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
class OrdersViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun unauthenticatedSessionShowsSignedOutState() = runTest {
        val authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val viewModel = OrdersViewModel(
            authRepository = authRepository,
            orderRepository = FakeOrderRepository(),
            catalogRepository = FakeCatalogRepository(),
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isAuthenticated)
        assertTrue(state.activeOrders.isEmpty())
        assertTrue(state.pastOrders.isEmpty())
    }

    @Test
    fun separatesActiveAndPastOrdersSortedByCreatedAtDescAndMarksRateableDeliveredOrders() = runTest {
        val olderActive = TestFixtures.sampleOrder.copy(
            id = 701L,
            orderCode = "CD-2026-0701",
            vendorId = 10L,
            status = OrderStatus.PREPARING,
            createdAt = "2026-11-30T17:00:00Z",
        )
        val newerActive = TestFixtures.sampleOrder.copy(
            id = 702L,
            orderCode = "CD-2026-0702",
            vendorId = 20L,
            status = OrderStatus.PICKED_UP,
            createdAt = "2026-11-30T18:30:00Z",
        )
        val unreviewedDelivered = TestFixtures.sampleOrder.copy(
            id = 703L,
            orderCode = "CD-2026-0703",
            vendorId = 10L,
            status = OrderStatus.DELIVERED,
            createdAt = "2026-11-29T19:00:00Z",
        )
        val reviewedDelivered = TestFixtures.sampleOrder.copy(
            id = 704L,
            orderCode = "CD-2026-0704",
            vendorId = 20L,
            status = OrderStatus.DELIVERED,
            createdAt = "2026-11-28T14:00:00Z",
        )
        val cancelledPast = TestFixtures.sampleOrder.copy(
            id = 705L,
            orderCode = "CD-2026-0705",
            vendorId = 10L,
            status = OrderStatus.CANCELLED,
            createdAt = "2026-11-30T12:00:00Z",
        )

        val orderRepository = FakeOrderRepository().apply {
            orders = mutableListOf(
                olderActive,
                reviewedDelivered,
                unreviewedDelivered,
                newerActive,
                cancelledPast,
            )
            reviewedOrderIds.add(reviewedDelivered.id)
        }
        val viewModel = OrdersViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            orderRepository = orderRepository,
            catalogRepository = FakeCatalogRepository(),
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.isAuthenticated)
        assertEquals(listOf(702L, 701L), state.activeOrders.map { it.order.id })
        assertEquals("Campus Grill", state.activeOrders.first().vendorName)
        assertEquals(listOf(705L, 703L, 704L), state.pastOrders.map { it.order.id })

        val byId = state.pastOrders.associateBy { it.order.id }
        assertFalse(byId.getValue(705L).isRateable)
        assertTrue(byId.getValue(703L).isRateable)
        assertFalse(byId.getValue(704L).isRateable)
    }

    @Test
    fun submitReviewPostsRatingAndHidesRateBadgeAfterward() = runTest {
        val deliveredOrder = TestFixtures.sampleOrder.copy(
            id = 801L,
            orderCode = "CD-2026-0801",
            vendorId = 10L,
            status = OrderStatus.DELIVERED,
            createdAt = "2026-11-30T16:00:00Z",
        )
        val orderRepository = FakeOrderRepository().apply {
            orders = mutableListOf(deliveredOrder)
        }
        val viewModel = OrdersViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            orderRepository = orderRepository,
            catalogRepository = FakeCatalogRepository(),
        )

        val rateableTarget = viewModel.uiState.value.pastOrders.single()
        assertTrue(rateableTarget.isRateable)

        viewModel.openReviewSheet(rateableTarget)
        assertEquals(deliveredOrder.id, viewModel.uiState.value.reviewTarget?.order?.id)

        viewModel.submitReview(rating = 5, comment = "Hot jollof, super fast rider!")

        assertEquals(1, orderRepository.submitReviewCalls.size)
        val call = orderRepository.submitReviewCalls.single()
        assertEquals(801L, call.orderId)
        assertEquals(10L, call.vendorId)
        assertEquals(5, call.rating)
        assertEquals("Hot jollof, super fast rider!", call.comment)

        val updated = viewModel.uiState.value.pastOrders.single()
        assertTrue(updated.isReviewed)
        assertFalse(updated.isRateable)
        assertNull(viewModel.uiState.value.reviewTarget)
    }
}
