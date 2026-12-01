package com.chowdash.rider.feature.onboarding

import com.chowdash.core.model.VehicleType
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.rider.fakes.FakeAuthRepository
import com.chowdash.rider.fakes.FakeRiderRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
class RiderApplicationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `pre-fills phone from AuthRepository getProfile for new application`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile.copy(phone = "0244556677"),
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = false,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoadingInitial)
        assertFalse(state.isReapplication)
        assertEquals("0244556677", state.phone)
        assertEquals(VehicleType.MOTORBIKE, state.vehicleType)
        assertEquals("", state.plateNumber)
        assertNull(state.previousRejectionReason)
    }

    @Test
    fun `pre-fills vehicleType plateNumber and rejectionReason when prefillExisting is true`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile.copy(phone = "0244556677"),
        )
        val existingRejected = RiderTestFixtures.rejectedRiderProfile.copy(
            vehicleType = VehicleType.CAR,
            plateNumber = "GE-9090-24",
            rejectionReason = "Please provide a valid Ghana phone number.",
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = existingRejected
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = true,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoadingInitial)
        assertTrue(state.isReapplication)
        assertEquals(VehicleType.CAR, state.vehicleType)
        assertEquals("GE-9090-24", state.plateNumber)
        assertEquals("0244556677", state.phone)
        assertEquals("Please provide a valid Ghana phone number.", state.previousRejectionReason)
    }

    @Test
    fun `submit validates non-blank phone before calling repository`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile.copy(phone = ""),
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = false,
        )
        advanceUntilIdle()

        viewModel.onVehicleTypeSelected(VehicleType.BICYCLE)
        viewModel.onPhoneChange("   ")
        viewModel.submit()
        advanceUntilIdle()

        assertTrue(riderRepo.applyRequests.isEmpty())
        assertNotNull(viewModel.uiState.value.phoneError)
        assertFalse(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun `submit normalizes blank plate to null and emits NavigateToGate on success`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = false,
        )
        advanceUntilIdle()

        var emittedEvent: RiderApplicationEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onVehicleTypeSelected(VehicleType.FOOT)
        viewModel.onPlateNumberChange("   ")
        viewModel.onPhoneChange(" 0241112233 ")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, riderRepo.applyRequests.size)
        val request = riderRepo.applyRequests.first()
        assertEquals(VehicleType.FOOT, request.vehicleType)
        assertNull(request.plateNumber)
        assertEquals("0241112233", request.phone)
        assertEquals(RiderApplicationEvent.NavigateToGate, emittedEvent)
        assertFalse(viewModel.uiState.value.isSubmitting)
        assertNull(viewModel.uiState.value.generalError)
        collectJob.cancel()
    }

    @Test
    fun `submit surfaces server error without clearing form fields`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
            applyAsRiderError = AppErrorException(AppError.Validation("Invalid phone format"))
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = false,
        )
        advanceUntilIdle()

        viewModel.onVehicleTypeSelected(VehicleType.MOTORBIKE)
        viewModel.onPlateNumberChange("GW-1234-24")
        viewModel.onPhoneChange("0244556677")
        viewModel.submit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Invalid phone format", state.generalError)
        assertEquals(VehicleType.MOTORBIKE, state.vehicleType)
        assertEquals("GW-1234-24", state.plateNumber)
        assertEquals("0244556677", state.phone)
        assertFalse(state.isSubmitting)
    }

    @Test
    fun `signOut calls AuthRepository`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }

        val viewModel = RiderApplicationViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
            prefillExisting = false,
        )
        advanceUntilIdle()

        viewModel.signOut()
        advanceUntilIdle()

        assertEquals(1, authRepo.signOutCount)
    }
}
