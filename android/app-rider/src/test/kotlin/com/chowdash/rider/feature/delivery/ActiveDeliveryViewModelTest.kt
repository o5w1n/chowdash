package com.chowdash.rider.feature.delivery

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.rider.fakes.FakeCatalogRepository
import com.chowdash.rider.fakes.FakeLocationTracker
import com.chowdash.rider.fakes.FakeOrderRepository
import com.chowdash.rider.fakes.FakeRiderImageCompressor
import com.chowdash.rider.fakes.FakeRiderRepository
import com.chowdash.rider.fakes.FakeStorageRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
import com.chowdash.rider.location.RiderCoordinate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
class ActiveDeliveryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads active order including PLACED hydrates items vendor and dropoff and sets canChat false`() = runTest {
        val placedOrder = RiderTestFixtures.activeReadyOrder.copy(
            id = 810L,
            orderCode = "CD-2026-0810",
            status = OrderStatus.PLACED,
        )
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = placedOrder
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[placedOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = placedOrder,
            )
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = createViewModel(
            riderRepo = riderRepo,
            orderRepo = orderRepo,
            catalogRepo = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(placedOrder, state.activeOrder)
        assertEquals(1, state.orderItems.size)
        assertEquals("Party Jollof", state.orderItems.single().item.itemName)
        assertEquals("Mama Efua Kitchen", state.vendorName)
        assertEquals("Cafeteria Pavilion Bay 2", state.vendorAddressNotes)
        assertEquals(5.6915, state.vendorCoordinate?.lat ?: 0.0, 0.0001)
        assertEquals("Hostel Block A", state.dropoffName)
        assertEquals("Main gate reception", state.dropoffLandmark)
        assertEquals(5.6924, state.dropoffCoordinate?.lat ?: 0.0, 0.0001)
        assertFalse(state.canChat)
        assertFalse(state.canUnclaim)
        assertFalse(state.canMarkPickedUp)
    }

    @Test
    fun `handles deactivated vendor gracefully when catalog vendors omits order vendor`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        val orderRepo = FakeOrderRepository()
        val catalogRepo = FakeCatalogRepository().apply {
            vendors = emptyList()
        }

        val viewModel = createViewModel(
            riderRepo = riderRepo,
            orderRepo = orderRepo,
            catalogRepo = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(activeOrder, state.activeOrder)
        assertEquals("Mama Efua Kitchen", state.vendorName)
        assertNull(state.vendorAddressNotes)
        assertEquals(5.6915, state.vendorCoordinate?.lat ?: 0.0, 0.0001)
        assertNull(state.errorMessage)
    }

    @Test
    fun `canChat is false in ACCEPTED and true in PREPARING READY_FOR_PICKUP and PICKED_UP`() = runTest {
        val acceptedOrder = RiderTestFixtures.activeReadyOrder.copy(status = OrderStatus.ACCEPTED)
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = acceptedOrder
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[acceptedOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = acceptedOrder,
            )
        }

        val viewModel = createViewModel(riderRepo = riderRepo, orderRepo = orderRepo)
        runCurrent()

        assertFalse(viewModel.uiState.value.canChat)

        val preparingOrder = acceptedOrder.copy(status = OrderStatus.PREPARING)
        riderRepo.activeAssignedOrder = preparingOrder
        riderRepo.emitOrderEvent(preparingOrder)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canChat)

        val readyOrder = acceptedOrder.copy(status = OrderStatus.READY_FOR_PICKUP)
        riderRepo.activeAssignedOrder = readyOrder
        riderRepo.emitOrderEvent(readyOrder)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canChat)

        val pickedUpOrder = acceptedOrder.copy(status = OrderStatus.PICKED_UP)
        riderRepo.activeAssignedOrder = pickedUpOrder
        riderRepo.emitOrderEvent(pickedUpOrder)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canChat)
    }

    @Test
    fun `unclaimDelivery clears active order stops location broadcast and does not show cancellation notice`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        val viewModel = createViewModel(riderRepo = riderRepo)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.canUnclaim)

        viewModel.unclaimDelivery("Flat tyre near campus gate")
        advanceUntilIdle()

        assertEquals(listOf(activeOrder.id to "Flat tyre near campus gate"), riderRepo.unclaimCalls)
        assertTrue(riderRepo.stoppedBroadcastOrderIds.contains(activeOrder.id))
        assertNull(viewModel.uiState.value.activeOrder)
        assertNull(viewModel.uiState.value.cancellationNotice)
    }

    @Test
    fun `markPickedUp transitions READY_FOR_PICKUP to PICKED_UP`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        val viewModel = createViewModel(riderRepo = riderRepo)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.canMarkPickedUp)

        viewModel.markPickedUp()
        advanceUntilIdle()

        assertEquals(listOf(activeOrder.id), riderRepo.markPickedUpCalls)
        assertEquals(OrderStatus.PICKED_UP, viewModel.uiState.value.activeOrder?.status)
        assertTrue(viewModel.uiState.value.isPickedUp)
        assertTrue(viewModel.uiState.value.canChat)
    }

    @Test
    fun `uploadProofPhoto is blocked before PICKED_UP and uploads to orderId uuid jpg when PICKED_UP`() = runTest {
        val readyOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = readyOrder
        }
        val storageRepo = FakeStorageRepository()
        val compressor = FakeRiderImageCompressor()

        val viewModel = createViewModel(
            riderRepo = riderRepo,
            storageRepo = storageRepo,
            compressor = compressor,
        )
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof-early.jpg")
        advanceUntilIdle()

        assertTrue(compressor.compressedUris.isEmpty())
        assertTrue(storageRepo.uploadedDeliveryProofs.isEmpty())
        assertNull(viewModel.uiState.value.uploadedPhotoPath)
        assertNotNull(viewModel.uiState.value.actionErrorMessage)

        // Transition to PICKED_UP and upload again
        viewModel.markPickedUp()
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof-picked-up.jpg")
        advanceUntilIdle()

        assertEquals(listOf("content://chowdash/proof-picked-up.jpg"), compressor.compressedUris)
        assertEquals(1, storageRepo.uploadedDeliveryProofs.size)
        val (uploadedOrderId, fileName, _) = storageRepo.uploadedDeliveryProofs.single()
        assertEquals(readyOrder.id, uploadedOrderId)
        assertTrue(fileName.endsWith(".jpg"))
        val expectedPath = "${readyOrder.id}/$fileName"
        assertEquals(expectedPath, viewModel.uiState.value.uploadedPhotoPath)
        assertEquals("content://chowdash/proof-picked-up.jpg", viewModel.uiState.value.localPhotoUri)
    }

    @Test
    fun `confirmDelivery requires both uploaded photo and 4-digit numeric PIN`() = runTest {
        val pickedUpOrder = RiderTestFixtures.activePickedUpCodOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = pickedUpOrder
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[pickedUpOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = pickedUpOrder,
            )
        }
        val viewModel = createViewModel(riderRepo = riderRepo, orderRepo = orderRepo)
        advanceUntilIdle()

        // Missing photo & invalid PIN
        viewModel.onPinChange("12")
        viewModel.confirmDelivery()
        advanceUntilIdle()
        assertTrue(riderRepo.confirmDeliveryCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.actionErrorMessage)

        // Upload photo, but PIN is still incomplete
        viewModel.uploadProofPhoto("content://chowdash/proof.jpg")
        advanceUntilIdle()
        viewModel.onPinChange("48a2") // filters non-digits -> "482"
        assertEquals("482", viewModel.uiState.value.pinInput)
        assertFalse(viewModel.uiState.value.canConfirmDelivery)

        viewModel.confirmDelivery()
        advanceUntilIdle()
        assertTrue(riderRepo.confirmDeliveryCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.pinError)
    }

    @Test
    fun `confirmDelivery HTTP 200 with unchanged PICKED_UP status shows inline pinError without completing`() = runTest {
        val pickedUpOrder = RiderTestFixtures.activePickedUpCodOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = pickedUpOrder
            expectedDeliveryPin = "4821"
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[pickedUpOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = pickedUpOrder,
            )
        }
        val viewModel = createViewModel(riderRepo = riderRepo, orderRepo = orderRepo)
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof.jpg")
        advanceUntilIdle()
        viewModel.onPinChange("9999")
        viewModel.confirmDelivery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, riderRepo.confirmDeliveryCalls.size)
        assertEquals(pickedUpOrder.id, state.activeOrder?.id)
        assertEquals(OrderStatus.PICKED_UP, state.activeOrder?.status)
        assertNull(state.completedSummary)
        assertFalse(state.isPinLocked)
        assertEquals(
            "Incorrect 4-digit customer PIN. Ask the customer to check their order screen and try again.",
            state.pinError,
        )
    }

    @Test
    fun `confirmDelivery 42501 with locked message sets isPinLocked true`() = runTest {
        val pickedUpOrder = RiderTestFixtures.activePickedUpCodOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = pickedUpOrder
            confirmDeliveryWithProofError = AppErrorException(
                AppError.Unauthorized(
                    message = "Delivery PIN is locked after too many failed attempts.",
                    code = "42501",
                ),
            )
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[pickedUpOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = pickedUpOrder,
            )
        }
        val viewModel = createViewModel(riderRepo = riderRepo, orderRepo = orderRepo)
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof.jpg")
        advanceUntilIdle()
        viewModel.onPinChange("0000")
        viewModel.confirmDelivery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isPinLocked)
        assertEquals(
            "Delivery PIN is locked after too many failed attempts. Contact ChowDash Admin for manual override.",
            state.pinError,
        )
        assertNull(state.completedSummary)
    }

    @Test
    fun `confirmDelivery non-locked 42501 does not set isPinLocked and triggers reconciliation refresh`() = runTest {
        val pickedUpOrder = RiderTestFixtures.activePickedUpCodOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = pickedUpOrder
            confirmDeliveryResultOverride = { _, _, _ ->
                // Simulate order reassigned away on backend before RPC ran
                activeAssignedOrder = null
                Result.failure(
                    AppErrorException(
                        AppError.Unauthorized(
                            message = "Order is not assigned to the current rider.",
                            code = "42501",
                        ),
                    ),
                )
            }
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[pickedUpOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = pickedUpOrder,
            )
        }
        val viewModel = createViewModel(riderRepo = riderRepo, orderRepo = orderRepo)
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof.jpg")
        advanceUntilIdle()
        viewModel.onPinChange("4821")
        viewModel.confirmDelivery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isPinLocked)
        assertEquals("Order is not assigned to the current rider.", state.actionErrorMessage)
        assertNull(state.activeOrder)
        assertEquals("This order was cancelled or reassigned", state.cancellationNotice)
    }

    @Test
    fun `confirmDelivery DELIVERED refreshes rider profile stops broadcast and sets completedSummary`() = runTest {
        val pickedUpCodOrder = RiderTestFixtures.activePickedUpCodOrder
        val updatedProfile = RiderTestFixtures.approvedRiderProfile.copy(
            cashOnHandPesewas = RiderTestFixtures.approvedRiderProfile.cashOnHandPesewas + pickedUpCodOrder.totalPesewas,
        )
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = pickedUpCodOrder
            expectedDeliveryPin = "4821"
            riderProfile = updatedProfile
        }
        val orderRepo = FakeOrderRepository().apply {
            orderWithItemsById[pickedUpCodOrder.id] = RiderTestFixtures.sampleOrderWithItems.copy(
                order = pickedUpCodOrder,
            )
        }
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = createViewModel(
            riderRepo = riderRepo,
            orderRepo = orderRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()

        viewModel.uploadProofPhoto("content://chowdash/proof-delivered.jpg")
        advanceUntilIdle()
        viewModel.onPinChange("4821")
        viewModel.confirmDelivery()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.activeOrder)
        assertTrue(riderRepo.stoppedBroadcastOrderIds.contains(pickedUpCodOrder.id))
        assertEquals(listOf(updatedProfile), syncedProfiles)
        val summary = state.completedSummary
        assertNotNull(summary)
        assertEquals(pickedUpCodOrder.id, summary?.orderId)
        assertEquals(pickedUpCodOrder.orderCode, summary?.orderCode)
        assertEquals(pickedUpCodOrder.riderPayoutPesewas, summary?.earnedPayoutPesewas)
        assertEquals(pickedUpCodOrder.totalPesewas, summary?.codCollectedPesewas)
        assertNull(state.cancellationNotice)
    }

    @Test
    fun `refresh returning null while active order was loaded sets cancellationNotice and stops broadcast`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        val viewModel = createViewModel(riderRepo = riderRepo)
        advanceUntilIdle()

        assertEquals(activeOrder, viewModel.uiState.value.activeOrder)

        // Simulate vendor/admin cancellation clearing rider_id = NULL on backend
        riderRepo.activeAssignedOrder = null
        viewModel.refresh(silent = true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.activeOrder)
        assertTrue(riderRepo.stoppedBroadcastOrderIds.contains(activeOrder.id))
        assertEquals("This order was cancelled or reassigned", state.cancellationNotice)
    }

    @Test
    fun `callCustomer emits DialPhone when phone exists and shows error when missing`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        val viewModel = createViewModel(riderRepo = riderRepo)
        advanceUntilIdle()

        var receivedEvent: ActiveDeliveryEvent? = null
        val collectJob = launch {
            receivedEvent = viewModel.events.first()
        }
        runCurrent()

        viewModel.callCustomer()
        advanceUntilIdle()
        collectJob.join()

        assertEquals(ActiveDeliveryEvent.DialPhone("0241234567"), receivedEvent)

        // Blank phone case
        riderRepo.activeContactsByOrderId[activeOrder.id] = ActiveOrderContact(
            orderId = activeOrder.id,
            firstName = "Ama",
            phone = "   ",
        )
        viewModel.callCustomer()
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.actionErrorMessage)
    }

    @Test
    fun `onLocationUpdate and simulateCampusStep broadcast location and throttle 5s DB snapshots`() = runTest {
        val activeOrder = RiderTestFixtures.activeReadyOrder
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = activeOrder
        }
        var currentTimeMs = 1_000_000L
        val viewModel = createViewModel(
            riderRepo = riderRepo,
            clockMs = { currentTimeMs },
        )
        advanceUntilIdle()

        // First GPS update -> broadcasts AND writes snapshot
        viewModel.onLocationUpdate(
            RiderCoordinate(lat = 5.6916, lng = -0.2074, heading = 45.0, timestampMs = currentTimeMs),
        )
        advanceUntilIdle()
        assertEquals(1, riderRepo.broadcastLocationCalls.size)
        assertEquals(1, riderRepo.locationSnapshotCalls.size)

        // Second GPS update 2s later -> broadcasts, but snapshot is throttled
        currentTimeMs += 2_000L
        viewModel.onLocationUpdate(
            RiderCoordinate(lat = 5.6918, lng = -0.2071, heading = 48.0, timestampMs = currentTimeMs),
        )
        advanceUntilIdle()
        assertEquals(2, riderRepo.broadcastLocationCalls.size)
        assertEquals(1, riderRepo.locationSnapshotCalls.size)

        // Debug simulateCampusStep 5s later -> steps 25% closer to drop-off, broadcasts AND writes snapshot
        currentTimeMs += 5_000L
        val previousLat = viewModel.uiState.value.riderCoordinate!!.lat
        val dropoffLat = viewModel.uiState.value.dropoffCoordinate!!.lat
        viewModel.simulateCampusStep()
        advanceUntilIdle()

        val steppedCoord = viewModel.uiState.value.riderCoordinate!!
        val expectedLat = previousLat + (dropoffLat - previousLat) * 0.25
        assertEquals(expectedLat, steppedCoord.lat, 0.00001)
        assertEquals(3, riderRepo.broadcastLocationCalls.size)
        assertEquals(2, riderRepo.locationSnapshotCalls.size)
    }

    private fun createViewModel(
        riderRepo: FakeRiderRepository = FakeRiderRepository(),
        orderRepo: FakeOrderRepository = FakeOrderRepository(),
        catalogRepo: FakeCatalogRepository = FakeCatalogRepository(),
        storageRepo: FakeStorageRepository = FakeStorageRepository(),
        compressor: FakeRiderImageCompressor = FakeRiderImageCompressor(),
        locationTracker: FakeLocationTracker = FakeLocationTracker(),
        onRiderProfileUpdated: (RiderProfile) -> Unit = {},
        clockMs: () -> Long = { 1_700_000_000_000L },
    ): ActiveDeliveryViewModel = ActiveDeliveryViewModel(
        riderRepository = riderRepo,
        orderRepository = orderRepo,
        catalogRepository = catalogRepo,
        storageRepository = storageRepo,
        imageCompressor = compressor,
        locationTracker = locationTracker,
        onRiderProfileUpdated = onRiderProfileUpdated,
        clockMs = clockMs,
    )
}
