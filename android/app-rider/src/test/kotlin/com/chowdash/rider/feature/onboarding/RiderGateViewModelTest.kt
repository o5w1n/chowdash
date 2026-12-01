package com.chowdash.rider.feature.onboarding

import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.rider.fakes.FakeAuthRepository
import com.chowdash.rider.fakes.FakeRiderRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RiderGateViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `unauthenticated user resolves to SignedOut`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val riderRepo = FakeRiderRepository()

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        assertEquals(RiderGateUiState.SignedOut, viewModel.uiState.value)
    }

    @Test
    fun `null rider profile resolves to NoProfile`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        assertEquals(RiderGateUiState.NoProfile, viewModel.uiState.value)
    }

    @Test
    fun `pending rider profile resolves to Pending`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.pendingRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Pending
        assertEquals(RiderTestFixtures.pendingRiderProfile, state.riderProfile)
        assertFalse(state.isRefreshing)
        assertNull(state.errorMessage)
    }

    @Test
    fun `rejected rider profile resolves to Rejected exposing rejectionReason`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.rejectedRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Rejected
        assertEquals(RiderTestFixtures.rejectedRiderProfile, state.riderProfile)
        assertEquals(
            "Please provide a valid Ghana phone number.",
            state.riderProfile.rejectionReason,
        )
        assertFalse(state.isRefreshing)
    }

    @Test
    fun `approved active rider with role rider resolves to Approved with isRestricted false`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.approvedRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Approved
        assertEquals(RiderTestFixtures.approvedRiderProfile, state.riderProfile)
        assertEquals(RiderTestFixtures.riderUserProfile, state.userProfile)
        assertFalse(state.isRestricted)
    }

    @Test
    fun `approved rider with inactive userProfile resolves to Approved with isRestricted true`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.suspendedRiderUserProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.approvedRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Approved
        assertEquals(RiderTestFixtures.approvedRiderProfile, state.riderProfile)
        assertEquals(RiderTestFixtures.suspendedRiderUserProfile, state.userProfile)
        assertTrue(state.isRestricted)
    }

    @Test
    fun `approved rider with non-rider role resolves to Approved with isRestricted true`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.customerRoleProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.approvedRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Approved
        assertEquals(RiderTestFixtures.approvedRiderProfile, state.riderProfile)
        assertEquals(RiderTestFixtures.customerRoleProfile, state.userProfile)
        assertTrue(state.isRestricted)
    }

    @Test
    fun `approved rider with null userProfile resolves to Approved with isRestricted true`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = null,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.approvedRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Approved
        assertEquals(RiderTestFixtures.approvedRiderProfile, state.riderProfile)
        assertNull(state.userProfile)
        assertTrue(state.isRestricted)
    }

    @Test
    fun `approved status with isApproved false remains Pending`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val mismatchedProfile = RiderTestFixtures.approvedRiderProfile.copy(
            approvalStatus = ApprovalStatus.APPROVED,
            isApproved = false,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = mismatchedProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Pending
        assertEquals(mismatchedProfile, state.riderProfile)
    }

    @Test
    fun `refresh re-queries status and transitions from Pending to Approved`() = runTest {
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = RiderTestFixtures.riderUserProfile,
        )
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.pendingRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is RiderGateUiState.Pending)

        riderRepo.riderProfile = RiderTestFixtures.approvedRiderProfile
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Approved
        assertEquals(RiderTestFixtures.approvedRiderProfile, state.riderProfile)
        assertFalse(state.isRestricted)
    }

    @Test
    fun `manual refresh failure preserves inline Pending card with error message`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.pendingRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is RiderGateUiState.Pending)

        riderRepo.getOwnRiderProfileError = AppErrorException(AppError.Network("Temporary network issue"))
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value as RiderGateUiState.Pending
        assertFalse(state.isRefreshing)
        assertEquals("Temporary network issue", state.errorMessage)
    }

    @Test
    fun `signOut calls AuthRepository and transitions to SignedOut`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.pendingRiderProfile
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is RiderGateUiState.Pending)

        viewModel.signOut()
        advanceUntilIdle()

        assertEquals(1, authRepo.signOutCount)
        assertEquals(RiderGateUiState.SignedOut, viewModel.uiState.value)
    }

    @Test
    fun `initial fetch failure surfaces Error state and recovers on refresh`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val riderRepo = FakeRiderRepository().apply {
            getOwnRiderProfileError = AppErrorException(AppError.Network("Network unavailable"))
        }

        val viewModel = RiderGateViewModel(
            authRepository = authRepo,
            riderRepository = riderRepo,
        )
        advanceUntilIdle()

        val errorState = viewModel.uiState.value as RiderGateUiState.Error
        assertEquals("Network unavailable", errorState.message)

        riderRepo.getOwnRiderProfileError = null
        riderRepo.riderProfile = RiderTestFixtures.approvedRiderProfile
        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is RiderGateUiState.Approved)
    }
}
