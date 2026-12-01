package com.chowdash.rider.feature.profile

import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.VehicleType
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.rider.fakes.FakeAuthRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RiderProfileViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads account info, email, approval status, and COD limit`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(RiderTestFixtures.RIDER_EMAIL, state.email)
        assertEquals("Kwesi Boateng", state.userProfile?.fullName)
        assertEquals("0244556677", state.userProfile?.phone)
        assertEquals(ApprovalStatus.APPROVED, state.riderProfile.approvalStatus)
        assertEquals(VehicleType.MOTORBIKE, state.selectedVehicleType)
        assertEquals("GW-4421-24", state.plateNumberInput)
        assertEquals(12000, state.cashOnHandPesewas)
        assertEquals(30000, state.riderCashLimitPesewas)
        assertFalse(state.isCodLimitReached)
        assertFalse(state.isRestricted)
    }

    @Test
    fun `updates vehicle type and normalizes blank plate number to null while notifying callback`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()
        syncedProfiles.clear()

        viewModel.onVehicleTypeSelected(VehicleType.BICYCLE)
        viewModel.onPlateNumberChange("   ")
        viewModel.saveVehicle()
        advanceUntilIdle()

        assertEquals(listOf(VehicleType.BICYCLE to null), riderRepo.updateVehicleCalls)
        val state = viewModel.uiState.value
        assertFalse(state.isSavingVehicle)
        assertNull(state.errorMessage)
        assertEquals(VehicleType.BICYCLE, state.riderProfile.vehicleType)
        assertNull(state.riderProfile.plateNumber)
        assertEquals("", state.plateNumberInput)
        assertEquals("Vehicle details updated.", state.saveSuccessMessage)
        assertEquals(1, syncedProfiles.size)
        assertEquals(VehicleType.BICYCLE, syncedProfiles.single().vehicleType)
        assertNull(syncedProfiles.single().plateNumber)
    }

    @Test
    fun `toggles online with optimistic update and rolls back on failure`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()
        syncedProfiles.clear()

        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertEquals(listOf(true), riderRepo.setOnlineCalls)
        assertTrue(viewModel.uiState.value.isOnline)
        assertEquals(1, syncedProfiles.size)
        assertTrue(syncedProfiles.single().isOnline)

        // Now fail toggling offline and confirm rollback
        riderRepo.setRiderOnlineError = AppErrorException(AppError.Network("Connection dropped."))
        viewModel.toggleOnline(false)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isOnline)
        assertFalse(viewModel.uiState.value.isTogglingOnline)
        assertEquals("Connection dropped.", viewModel.uiState.value.errorMessage)
        assertEquals(1, syncedProfiles.size)
    }

    @Test
    fun `blocks online toggle when rider account is restricted`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.suspendedRiderUserProfile,
        )

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.suspendedRiderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isRestricted)
        viewModel.toggleOnline(true)
        advanceUntilIdle()

        assertTrue(riderRepo.setOnlineCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isOnline)
    }

    @Test
    fun `syncProfiles reflects external online toggle from jobs tab`() = runTest {
        val offlineProfile = RiderTestFixtures.approvedRiderProfile.copy(isOnline = false)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = offlineProfile
        }
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = offlineProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
        )
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isOnline)

        val onlineProfile = offlineProfile.copy(isOnline = true, cashOnHandPesewas = 31000)
        viewModel.syncProfiles(onlineProfile, RiderTestFixtures.riderUserProfile)

        assertTrue(viewModel.uiState.value.isOnline)
        assertEquals(31000, viewModel.uiState.value.cashOnHandPesewas)
        assertTrue(viewModel.uiState.value.isCodLimitReached)
    }

    @Test
    fun `signOut calls authRepository signOut and emits SignedOut event`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)

        val viewModel = RiderProfileViewModel(
            initialRiderProfile = RiderTestFixtures.approvedRiderProfile,
            initialUserProfile = RiderTestFixtures.riderUserProfile,
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
        )
        advanceUntilIdle()

        var receivedEvent: RiderProfileEvent? = null
        val collectorJob = launch {
            receivedEvent = viewModel.events.first()
        }
        runCurrent()

        viewModel.signOut()
        advanceUntilIdle()
        collectorJob.join()

        assertEquals(1, authRepo.signOutCount)
        assertEquals(RiderProfileEvent.SignedOut, receivedEvent)
    }
}
