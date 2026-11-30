package com.chowdash.vendor.feature.orders

import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.VendorOrderTab
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.vendor.fakes.FakeVendorRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import com.chowdash.vendor.fakes.VendorTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VendorOrdersViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `initial load filters out pending_payment and payment_failed and splits tabs`() = runTest {
        val acceptedOrder = VendorTestFixtures.placedOrder.copy(
            id = 710L,
            orderCode = "CD-2026-0710",
            status = OrderStatus.ACCEPTED,
        )
        val pickedUpOrder = VendorTestFixtures.placedOrder.copy(
            id = 711L,
            orderCode = "CD-2026-0711",
            status = OrderStatus.PICKED_UP,
        )
        val cancelledOrder = VendorTestFixtures.placedOrder.copy(
            id = 712L,
            orderCode = "CD-2026-0712",
            status = OrderStatus.CANCELLED,
            cancelReason = "Kitchen closing",
        )
        val vendorRepo = FakeVendorRepository().apply {
            orders = mutableListOf(
                VendorTestFixtures.pendingPaymentOrder,
                VendorTestFixtures.paymentFailedOrder,
                VendorTestFixtures.placedOrder,
                acceptedOrder,
                VendorTestFixtures.preparingOrder,
                VendorTestFixtures.readyPickupOrder,
                pickedUpOrder,
                VendorTestFixtures.deliveredOrder,
                cancelledOrder,
            )
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf(VendorTestFixtures.placedOrder.id), state.newOrders.map { it.id })
        assertEquals(
            setOf(
                acceptedOrder.id,
                VendorTestFixtures.preparingOrder.id,
                VendorTestFixtures.readyPickupOrder.id,
                pickedUpOrder.id,
            ),
            state.activeOrders.map { it.id }.toSet(),
        )
        assertEquals(
            setOf(VendorTestFixtures.deliveredOrder.id, cancelledOrder.id),
            state.historyOrders.map { it.id }.toSet(),
        )
        val allDisplayedIds = (state.newOrders + state.activeOrders + state.historyOrders).map { it.id }
        assertFalse(allDisplayedIds.contains(VendorTestFixtures.pendingPaymentOrder.id))
        assertFalse(allDisplayedIds.contains(VendorTestFixtures.paymentFailedOrder.id))
    }

    @Test
    fun `realtime INSERT with pending_payment is ignored and UPDATE to placed appears in New tab`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            orders = mutableListOf()
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.newOrders.isEmpty())

        // Realtime INSERT with unpaid MoMo order -> must NOT appear
        val unpaidMomo = VendorTestFixtures.pendingPaymentOrder.copy(id = 880L)
        vendorRepo.emitOrder(unpaidMomo)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.newOrders.isEmpty())
        assertTrue(viewModel.uiState.value.activeOrders.isEmpty())
        assertTrue(viewModel.uiState.value.historyOrders.isEmpty())

        // Realtime INSERT with payment_failed -> must NOT appear
        val failedMomo = VendorTestFixtures.paymentFailedOrder.copy(id = 881L)
        vendorRepo.emitOrder(failedMomo)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.newOrders.isEmpty())

        // Realtime UPDATE moves order to PLACED -> immediately appears in New tab
        val paidAndPlaced = unpaidMomo.copy(status = OrderStatus.PLACED)
        vendorRepo.emitOrder(paidAndPlaced)
        advanceUntilIdle()

        assertEquals(listOf(880L), viewModel.uiState.value.newOrders.map { it.id })
    }

    @Test
    fun `toggleStoreOpen optimistically updates isOpen, syncs callback, and rolls back on failure`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val updatedVendors = mutableListOf<ManagedVendor>()

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor.copy(isOpen = true),
            vendorRepository = vendorRepo,
            onVendorUpdated = { updatedVendors += it },
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isOpen)

        // Successful toggle to closed
        viewModel.toggleStoreOpen(false)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isOpen)
        assertEquals(listOf(VendorTestFixtures.approvedVendor.id to false), vendorRepo.setVendorOpenCalls)
        assertEquals(1, updatedVendors.size)
        assertFalse(updatedVendors.first().isOpen)

        // Failed toggle back to open -> rolls back to false with error
        vendorRepo.setVendorOpenError = AppErrorException(AppError.Network("Connection lost"))
        viewModel.toggleStoreOpen(true)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isOpen)
        assertEquals("Connection lost", viewModel.uiState.value.actionErrorMessage)
    }

    @Test
    fun `suspended store sets isSuspended true and disables toggleStoreOpen`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.suspendedVendor)
            orders = mutableListOf()
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.suspendedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSuspended)
        assertFalse(viewModel.uiState.value.isOpen)

        viewModel.toggleStoreOpen(true)
        advanceUntilIdle()

        assertTrue(vendorRepo.setVendorOpenCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isOpen)
    }

    @Test
    fun `acceptOrder and advanceOrderStatus update queues immediately`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            orders = mutableListOf(VendorTestFixtures.placedOrder)
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertEquals(listOf(VendorTestFixtures.placedOrder.id), viewModel.uiState.value.newOrders.map { it.id })

        // Accept order: moves from New -> Active (ACCEPTED)
        viewModel.acceptOrder(VendorTestFixtures.placedOrder.id)
        advanceUntilIdle()

        assertEquals(listOf(Triple(VendorTestFixtures.placedOrder.id, true, null)), vendorRepo.respondToOrderCalls)
        assertTrue(viewModel.uiState.value.newOrders.isEmpty())
        assertEquals(OrderStatus.ACCEPTED, viewModel.uiState.value.activeOrders.first().status)

        // Advance ACCEPTED -> PREPARING -> READY_FOR_PICKUP
        viewModel.advanceOrderStatus(VendorTestFixtures.placedOrder.id, OrderStatus.PREPARING)
        advanceUntilIdle()
        assertEquals(OrderStatus.PREPARING, viewModel.uiState.value.activeOrders.first().status)

        viewModel.advanceOrderStatus(VendorTestFixtures.placedOrder.id, OrderStatus.READY_FOR_PICKUP)
        advanceUntilIdle()
        assertEquals(OrderStatus.READY_FOR_PICKUP, viewModel.uiState.value.activeOrders.first().status)
        assertEquals(
            listOf(
                VendorTestFixtures.placedOrder.id to OrderStatus.PREPARING,
                VendorTestFixtures.placedOrder.id to OrderStatus.READY_FOR_PICKUP,
            ),
            vendorRepo.updateOrderStatusCalls,
        )
    }

    @Test
    fun `rejectOrder moves order to history and selectTab switches active tab`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            orders = mutableListOf(VendorTestFixtures.placedOrder)
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.rejectOrder(VendorTestFixtures.placedOrder.id, "Item out of stock")
        advanceUntilIdle()

        assertEquals(
            listOf(Triple(VendorTestFixtures.placedOrder.id, false, "Item out of stock")),
            vendorRepo.respondToOrderCalls,
        )
        assertTrue(viewModel.uiState.value.newOrders.isEmpty())
        assertEquals(OrderStatus.CANCELLED, viewModel.uiState.value.historyOrders.first().status)

        viewModel.selectTab(VendorOrderTab.HISTORY)
        assertEquals(VendorOrderTab.HISTORY, viewModel.uiState.value.selectedTab)
    }

    @Test
    fun `silent refresh failure preserves existing orders without replacing screen with error`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            orders = mutableListOf(VendorTestFixtures.placedOrder)
        }

        val viewModel = VendorOrdersViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.newOrders.size)

        vendorRepo.getVendorOrdersError = AppErrorException(AppError.Network("Timeout"))
        viewModel.refresh(silent = true)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.newOrders.size)
        assertNotNull(viewModel.uiState.value.newOrders.firstOrNull())
    }
}
