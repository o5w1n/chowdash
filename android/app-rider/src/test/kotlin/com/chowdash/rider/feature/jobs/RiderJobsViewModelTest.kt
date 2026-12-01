package com.chowdash.rider.feature.jobs

import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.rider.fakes.FakeCatalogRepository
import com.chowdash.rider.fakes.FakeRiderRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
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
class RiderJobsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `offline rider hides open pool and toggling online fetches jobs and syncs profile`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isOnline)
        assertTrue(viewModel.uiState.value.openJobs.isEmpty())

        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertEquals(listOf(true), riderRepo.setOnlineCalls)
        assertTrue(viewModel.uiState.value.isOnline)
        assertEquals(2, viewModel.uiState.value.openJobs.size)
        assertEquals(1, syncedProfiles.size)
        assertTrue(syncedProfiles.single().isOnline)
    }

    @Test
    fun `toggling online rolls back and surfaces error when setRiderOnline fails`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
            setRiderOnlineError = AppErrorException(AppError.Network("Network unavailable."))
        }
        val catalogRepo = FakeCatalogRepository()
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()

        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isOnline)
        assertFalse(viewModel.uiState.value.isTogglingOnline)
        assertTrue(viewModel.uiState.value.openJobs.isEmpty())
        assertEquals("Network unavailable.", viewModel.uiState.value.errorMessage)
        assertTrue(syncedProfiles.isEmpty())
    }

    @Test
    fun `suspended rider sets isRestricted true and toggleOnline is a no-op`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.suspendedRiderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isRestricted)
        assertTrue(viewModel.uiState.value.openJobs.isEmpty())

        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertTrue(riderRepo.setOnlineCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isOnline)
    }

    @Test
    fun `role-mismatched rider sets isRestricted true and blocks toggleOnline`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.customerRoleProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isRestricted)

        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertTrue(riderRepo.setOnlineCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isOnline)
    }

    @Test
    fun `hydrates vendor name pickup zone and campus dropoff from CatalogRepository`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        val jobs = viewModel.uiState.value.openJobs
        assertEquals(2, jobs.size)

        val momoCard = jobs.first { it.order.id == RiderTestFixtures.openMomoJob.id }
        assertEquals("Mama Efua Kitchen", momoCard.vendorName)
        assertEquals("Cafeteria Pavilion", momoCard.pickupZoneName)
        assertEquals("Cafeteria Pavilion Bay 2", momoCard.pickupNotes)
        assertEquals("Hostel Block A", momoCard.dropoffName)
        assertEquals("Main gate reception", momoCard.dropoffLandmark)

        val codCard = jobs.first { it.order.id == RiderTestFixtures.openCodJob.id }
        assertEquals("Student Center Terrace", codCard.dropoffName)
        assertEquals("Upper courtyard", codCard.dropoffLandmark)
    }

    @Test
    fun `COD limit reached sets isCodBlocked and blocks COD claim while allowing MoMo claim`() = runTest {
        val atLimitProfile = RiderTestFixtures.approvedRiderProfile.copy(
            cashOnHandPesewas = RiderTestFixtures.platformSettings.riderCashLimitPesewas,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = atLimitProfile
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = atLimitProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isCodBlocked)
        assertFalse(state.canClaimJob(RiderTestFixtures.openCodJob))
        assertTrue(state.canClaimJob(RiderTestFixtures.openMomoJob))

        // Attempting to claim COD job is blocked client-side
        viewModel.claimJob(RiderTestFixtures.openCodJob.id)
        advanceUntilIdle()

        assertTrue(riderRepo.claimCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.actionMessage)

        // Claiming MoMo job succeeds and emits NavigateToActiveDelivery
        var receivedEvent: RiderJobsEvent? = null
        val collectJob = launch {
            receivedEvent = viewModel.events.first()
        }
        runCurrent()
        viewModel.claimJob(RiderTestFixtures.openMomoJob.id)
        advanceUntilIdle()
        collectJob.cancel()

        assertEquals(listOf(RiderTestFixtures.openMomoJob.id), riderRepo.claimCalls)
        assertEquals(RiderJobsEvent.NavigateToActiveDelivery, receivedEvent)
        assertEquals(RiderTestFixtures.openMomoJob.id, viewModel.uiState.value.activeOrder?.id)
    }

    @Test
    fun `existing active order including admin pre-assigned PLACED blocks claiming second job`() = runTest {
        val preAssignedPlacedOrder = RiderTestFixtures.activeReadyOrder.copy(
            id = 899L,
            orderCode = "CD-2026-0899",
            status = OrderStatus.PLACED,
        )
        val riderRepo = FakeRiderRepository().apply {
            activeAssignedOrder = preAssignedPlacedOrder
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertEquals(preAssignedPlacedOrder, viewModel.uiState.value.activeOrder)
        assertFalse(viewModel.uiState.value.canClaimJob(RiderTestFixtures.openMomoJob))

        viewModel.claimJob(RiderTestFixtures.openMomoJob.id)
        advanceUntilIdle()

        assertTrue(riderRepo.claimCalls.isEmpty())
        assertNotNull(viewModel.uiState.value.actionMessage)
    }

    @Test
    fun `realtime INSERT and UPDATE adds claimable delivery jobs and removes non-claimable ones`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            openDeliveryJobs = mutableListOf(RiderTestFixtures.openMomoJob)
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertEquals(listOf(RiderTestFixtures.openMomoJob.id), viewModel.uiState.value.openJobs.map { it.order.id })

        // New claimable order arrives via Realtime
        val newJob = RiderTestFixtures.openCodJob.copy(
            id = 810L,
            orderCode = "CD-2026-0810",
            paymentMethod = PaymentMethod.MOMO,
            status = OrderStatus.PREPARING,
        )
        riderRepo.emitOrderEvent(newJob)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.openJobs.any { it.order.id == 810L })

        // Existing open order becomes non-claimable (cancelled)
        riderRepo.emitOrderEvent(RiderTestFixtures.openMomoJob.copy(status = OrderStatus.CANCELLED))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.openJobs.any { it.order.id == RiderTestFixtures.openMomoJob.id })
        assertEquals(listOf(810L), viewModel.uiState.value.openJobs.map { it.order.id })
    }

    @Test
    fun `22023 race failure on claimDeliveryJob surfaces friendly message and refreshes open pool`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            claimDeliveryJobError = AppErrorException(
                AppError.Validation("Order is no longer available to claim.", code = "22023"),
            )
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        // Simulate competing rider removing openMomoJob from server pool before refresh
        riderRepo.openDeliveryJobs.removeAll { it.id == RiderTestFixtures.openMomoJob.id }

        viewModel.claimJob(RiderTestFixtures.openMomoJob.id)
        advanceUntilIdle()

        assertEquals(
            "Another rider just claimed this delivery",
            viewModel.uiState.value.actionMessage,
        )
        assertNull(viewModel.uiState.value.claimingOrderId)
        assertFalse(viewModel.uiState.value.openJobs.any { it.order.id == RiderTestFixtures.openMomoJob.id })
        assertEquals(listOf(RiderTestFixtures.openCodJob.id), viewModel.uiState.value.openJobs.map { it.order.id })
    }

    @Test
    fun `refresh updates rider cashOnHandPesewas and notifies onRiderProfileUpdated`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderJobsViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isCodBlocked)

        val updatedProfile = RiderTestFixtures.approvedRiderProfile.copy(cashOnHandPesewas = 32000)
        riderRepo.riderProfile = updatedProfile

        viewModel.refresh(silent = false)
        advanceUntilIdle()

        assertEquals(32000, viewModel.uiState.value.cashOnHandPesewas)
        assertTrue(viewModel.uiState.value.isCodBlocked)
        assertEquals(listOf(updatedProfile), syncedProfiles)
    }
}
