package com.chowdash.customer.feature.tracking

import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
import com.chowdash.customer.fakes.FakeOrderRepository
import com.chowdash.customer.fakes.FakePaymentRepository
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OrderTrackingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun initialLoadDisplaysPinCoordinatesAndActiveRiderCard() = runTest {
        val orderRepository = FakeOrderRepository()
        val paymentRepository = FakePaymentRepository()
        val preferencesStore = FakeCustomerPreferencesStore()

        val viewModel = OrderTrackingViewModel(
            orderId = TestFixtures.sampleOrder.id,
            orderRepository = orderRepository,
            paymentRepository = paymentRepository,
            preferencesStore = preferencesStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals("CD-2026-0700", state.order?.orderCode)
        assertEquals("Aunty Bee Kitchen", state.vendorName)
        assertEquals("4821", state.deliveryCode)
        assertTrue(state.showPinBanner)
        assertTrue(state.showActiveRiderCard)
        assertEquals(MapPoint(5.7598, -0.1733), state.vendorCoordinate)
        assertEquals(MapPoint(5.7601, -0.1731), state.destinationCoordinate)
        assertEquals(MapPoint(5.7599, -0.1730), state.riderCoordinate)
    }

    @Test
    fun realtimeOrderProgressionAdvancesAcrossFiveStepsAndLiveLocationUpdatesWhileActive() = runTest {
        val placedOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PLACED,
            riderId = null,
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[placedOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = placedOrder)
            trackingDetailsById[placedOrder.id] = TestFixtures.sampleTrackingDetails.copy(
                status = OrderStatus.PLACED,
                riderAssigned = false,
                currentLat = null,
                currentLng = null,
            )
        }
        val viewModel = OrderTrackingViewModel(
            orderId = placedOrder.id,
            orderRepository = orderRepository,
            paymentRepository = FakePaymentRepository(),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        assertEquals(0, viewModel.uiState.value.order?.status?.toCustomerStepperIndex())
        assertTrue(viewModel.uiState.value.showPinBanner)
        assertFalse(viewModel.uiState.value.showActiveRiderCard)

        orderRepository.emitOrderUpdate(placedOrder.copy(status = OrderStatus.ACCEPTED))
        assertEquals(1, viewModel.uiState.value.order?.status?.toCustomerStepperIndex())

        orderRepository.emitOrderUpdate(placedOrder.copy(status = OrderStatus.PREPARING))
        assertEquals(2, viewModel.uiState.value.order?.status?.toCustomerStepperIndex())

        orderRepository.trackingDetailsById[placedOrder.id] = TestFixtures.sampleTrackingDetails.copy(
            status = OrderStatus.PICKED_UP,
            riderAssigned = true,
        )
        orderRepository.emitOrderUpdate(placedOrder.copy(status = OrderStatus.PICKED_UP, riderId = "rider-1"))
        assertEquals(3, viewModel.uiState.value.order?.status?.toCustomerStepperIndex())
        assertTrue(viewModel.uiState.value.showActiveRiderCard)

        orderRepository.emitRiderLocation(
            RiderLocationEvent(
                lat = 5.6925,
                lng = -0.2065,
                heading = 120.0,
                timestampMs = 1_733_000_000_000L,
            ),
        )
        assertEquals(MapPoint(5.6925, -0.2065), viewModel.uiState.value.riderCoordinate)

        orderRepository.emitOrderUpdate(placedOrder.copy(status = OrderStatus.DELIVERED, riderId = "rider-1"))
        val terminalState = viewModel.uiState.value
        assertEquals(4, terminalState.order?.status?.toCustomerStepperIndex())
        assertFalse(terminalState.showPinBanner)
        assertNull(terminalState.riderCoordinate)
        assertFalse(terminalState.showActiveRiderCard)
        assertTrue(terminalState.canRate)

        // Subsequent rider broadcasts after terminal state must be ignored.
        orderRepository.emitRiderLocation(
            RiderLocationEvent(
                lat = 5.6930,
                lng = -0.2060,
                heading = 90.0,
                timestampMs = 1_733_000_010_000L,
            ),
        )
        assertNull(viewModel.uiState.value.riderCoordinate)
    }

    @Test
    fun terminalCancelledTransitionHidesPinClearsRiderCoordinateAndHidesActiveRiderCard() = runTest {
        val orderRepository = FakeOrderRepository()
        val viewModel = OrderTrackingViewModel(
            orderId = TestFixtures.sampleOrder.id,
            orderRepository = orderRepository,
            paymentRepository = FakePaymentRepository(),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        assertTrue(viewModel.uiState.value.showPinBanner)
        assertNotNull(viewModel.uiState.value.riderCoordinate)
        assertTrue(viewModel.uiState.value.showActiveRiderCard)

        orderRepository.emitOrderUpdate(
            TestFixtures.sampleOrder.copy(
                status = OrderStatus.CANCELLED,
                cancelReason = "Customer requested cancellation",
            ),
        )

        val state = viewModel.uiState.value
        assertEquals(OrderStatus.CANCELLED, state.order?.status)
        assertFalse(state.showPinBanner)
        assertNull(state.riderCoordinate)
        assertFalse(state.showActiveRiderCard)
        assertFalse(state.canRate)
    }

    @Test
    fun pickupModeOmitsDestinationCoordinateAndUsesCounterPinCopy() = runTest {
        val pickupOrder = TestFixtures.sampleOrder.copy(
            fulfillmentMode = FulfillmentMode.PICKUP,
            deliveryLocationName = null,
            deliveryLat = null,
            deliveryLng = null,
            status = OrderStatus.READY_FOR_PICKUP,
        )
        val orderRepository = FakeOrderRepository().apply {
            orderWithItemsById[pickupOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = pickupOrder)
            trackingDetailsById[pickupOrder.id] = TestFixtures.sampleTrackingDetails.copy(
                fulfillmentMode = FulfillmentMode.PICKUP,
                status = OrderStatus.READY_FOR_PICKUP,
                riderAssigned = false,
                currentLat = null,
                currentLng = null,
            )
        }
        val viewModel = OrderTrackingViewModel(
            orderId = pickupOrder.id,
            orderRepository = orderRepository,
            paymentRepository = FakePaymentRepository(),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        val state = viewModel.uiState.value
        assertEquals(FulfillmentMode.PICKUP, state.order?.fulfillmentMode)
        assertNull(state.destinationCoordinate)
        assertEquals(MapPoint(5.7598, -0.1733), state.vendorCoordinate)
        assertTrue(state.showPinBanner)
        assertEquals("Show this code at the counter", state.pinPromptCopy)
    }

    @Test
    fun cancelOrderCancelsWhenInCancellableStatus() = runTest {
        val placedOrder = TestFixtures.sampleOrder.copy(status = OrderStatus.PLACED)
        val orderRepository = FakeOrderRepository().apply {
            orders = mutableListOf(placedOrder)
            orderWithItemsById[placedOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = placedOrder)
        }
        val viewModel = OrderTrackingViewModel(
            orderId = placedOrder.id,
            orderRepository = orderRepository,
            paymentRepository = FakePaymentRepository(),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        assertTrue(viewModel.uiState.value.canCancel)
        viewModel.cancelOrder("Changed my mind")

        assertEquals(listOf(placedOrder.id to "Changed my mind"), orderRepository.cancelOrderCalls)
        assertEquals(OrderStatus.CANCELLED, viewModel.uiState.value.order?.status)
        assertFalse(viewModel.uiState.value.showPinBanner)
        assertNull(viewModel.uiState.value.riderCoordinate)
        assertFalse(viewModel.uiState.value.showActiveRiderCard)
    }

    @Test
    fun payNowInitializesPaystackAndVerifyPaymentMarksOrderPaid() = runTest {
        val pendingOrder = TestFixtures.sampleOrder.copy(
            status = OrderStatus.PENDING_PAYMENT,
            paymentMethod = PaymentMethod.MOMO,
            paymentStatus = PaymentStatus.PENDING,
        )
        val orderRepository = FakeOrderRepository().apply {
            orders = mutableListOf(pendingOrder)
            orderWithItemsById[pendingOrder.id] = TestFixtures.sampleOrderWithItems.copy(order = pendingOrder)
        }
        val paymentRepository = FakePaymentRepository().apply {
            verifyResult = verifyResult.copy(
                verified = true,
                status = "success",
                order = pendingOrder.copy(
                    status = OrderStatus.PLACED,
                    paymentStatus = PaymentStatus.PAID,
                ),
            )
        }
        val preferencesStore = FakeCustomerPreferencesStore()

        val viewModel = OrderTrackingViewModel(
            orderId = pendingOrder.id,
            orderRepository = orderRepository,
            paymentRepository = paymentRepository,
            preferencesStore = preferencesStore,
        )

        assertTrue(viewModel.uiState.value.canPayNow)

        val launchedEffect = async { viewModel.effects.first() }
        viewModel.payNow()

        assertEquals(listOf(pendingOrder.id), paymentRepository.initializedOrderIds)
        assertEquals("ref_test_123", preferencesStore.current.pendingPaystackReference)
        assertEquals(pendingOrder.id, preferencesStore.current.pendingPaystackOrderId)
        assertEquals(
            OrderTrackingEffect.LaunchCustomTab("https://checkout.paystack.com/test123"),
            launchedEffect.await(),
        )

        viewModel.onPaystackCallbackReference("ref_test_123")

        assertEquals(listOf("ref_test_123"), paymentRepository.verifiedReferences)
        assertEquals(OrderStatus.PLACED, viewModel.uiState.value.order?.status)
        assertEquals(PaymentStatus.PAID, viewModel.uiState.value.order?.paymentStatus)
        assertFalse(viewModel.uiState.value.canPayNow)
        assertNull(preferencesStore.current.pendingPaystackReference)
        assertNull(preferencesStore.current.pendingPaystackOrderId)
    }
}
