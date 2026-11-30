package com.chowdash.vendor.feature.orders

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.vendor.fakes.FakeVendorRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import com.chowdash.vendor.fakes.VendorTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VendorOrderDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads OrderWithItems exposing subtotal commission and net earnings`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.placedOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        val detail = state.orderWithItems
        assertNotNull(detail)
        assertEquals(5000, detail!!.order.subtotalPesewas)
        assertEquals(500, detail.order.commissionPesewas)
        assertEquals(4500, detail.order.vendorNetPesewas)
        assertEquals(1, detail.items.size)
        assertEquals("Extra shito", detail.items.first().item.specialInstructions)
        assertTrue(state.canCallCustomer)
        assertTrue(state.canRejectOrder)
        assertFalse(state.canCancelOrder)
    }

    @Test
    fun `callCustomer emits DialPhone when phone is present and shows friendly error when null`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.placedOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val events = mutableListOf<VendorOrderDetailEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.callCustomer()
        advanceUntilIdle()

        assertEquals(listOf(VendorOrderDetailEvent.DialPhone("0241234567")), events)
        assertNull(viewModel.uiState.value.actionErrorMessage)

        // When phone is null -> shows friendly error and does NOT emit DialPhone
        vendorRepo.activeContactsByOrderId[VendorTestFixtures.placedOrder.id] = ActiveOrderContact(
            orderId = VendorTestFixtures.placedOrder.id,
            firstName = "Kwame",
            phone = null,
        )
        viewModel.callCustomer()
        advanceUntilIdle()

        assertEquals(1, events.size)
        assertNotNull(viewModel.uiState.value.actionErrorMessage)
        job.cancel()
    }

    @Test
    fun `rejectOrder requires non-blank reason and calls respondToOrder false`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.placedOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        // Blank reason blocked locally
        viewModel.rejectOrder("   ")
        advanceUntilIdle()
        assertTrue(vendorRepo.respondToOrderCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.actionErrorMessage)

        // Non-blank reason succeeds
        viewModel.rejectOrder("Item out of stock")
        advanceUntilIdle()
        assertEquals(
            listOf(Triple(VendorTestFixtures.placedOrder.id, false, "Item out of stock")),
            vendorRepo.respondToOrderCalls,
        )
        assertEquals(OrderStatus.CANCELLED, viewModel.uiState.value.order?.status)
    }

    @Test
    fun `cancelOrder requires non-blank reason and calls cancelOrder in PREPARING status`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.preparingOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canCancelOrder)

        // Blank reason blocked
        viewModel.cancelOrder("")
        advanceUntilIdle()
        assertTrue(vendorRepo.cancelOrderCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.actionErrorMessage)

        // Non-blank reason calls cancelOrder
        viewModel.cancelOrder("Kitchen closing")
        advanceUntilIdle()
        assertEquals(
            listOf(VendorTestFixtures.preparingOrder.id to "Kitchen closing"),
            vendorRepo.cancelOrderCalls,
        )
        assertEquals(OrderStatus.CANCELLED, viewModel.uiState.value.order?.status)
    }

    @Test
    fun `pickup PIN validates 4 digits before calling confirmPickupOrder`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.readyPickupOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canConfirmPickupPin)

        viewModel.openPinDialog()
        viewModel.confirmPickup("12")
        advanceUntilIdle()

        assertTrue(vendorRepo.confirmPickupCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.pinError)
        assertTrue(viewModel.uiState.value.showPinDialog)
    }

    @Test
    fun `pickup PIN HTTP 200 with unchanged READY_FOR_PICKUP does NOT confirm and sets inline pinError`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            expectedPickupPin = "4821"
        }
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.readyPickupOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.openPinDialog()
        viewModel.onPinInputChange("9999")
        viewModel.confirmPickup()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(listOf(VendorTestFixtures.readyPickupOrder.id to "9999"), vendorRepo.confirmPickupCalls)
        assertEquals(OrderStatus.READY_FOR_PICKUP, state.order?.status)
        assertTrue(state.showPinDialog)
        assertFalse(state.isPinLocked)
        assertEquals(
            "Incorrect 4-digit pickup code. Ask the customer to check their order screen and try again.",
            state.pinError,
        )
    }

    @Test
    fun `pickup PIN 42501 Unauthorized sets isPinLocked true with admin override guidance`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            confirmPickupOrderError = AppErrorException(
                AppError.Unauthorized(
                    message = "Delivery confirmation locked after too many failed attempts",
                    code = "42501",
                ),
            )
        }
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.readyPickupOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.openPinDialog()
        viewModel.onPinInputChange("0000")
        viewModel.confirmPickup()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isPinLocked)
        assertTrue(state.showPinDialog)
        assertEquals(OrderStatus.READY_FOR_PICKUP, state.order?.status)
        assertEquals(
            "Pickup PIN is locked after too many failed attempts. Contact ChowDash Admin for manual override.",
            state.pinError,
        )
    }

    @Test
    fun `pickup PIN returning DELIVERED confirms order closes dialog and clears pinError`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            expectedPickupPin = "4821"
        }
        val viewModel = VendorOrderDetailViewModel(
            orderId = VendorTestFixtures.readyPickupOrder.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.openPinDialog()
        viewModel.onPinInputChange("4821")
        viewModel.confirmPickup()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(OrderStatus.DELIVERED, state.order?.status)
        assertFalse(state.showPinDialog)
        assertNull(state.pinError)
        assertFalse(state.isPinLocked)
    }
}
