package com.chowdash.vendor.feature.onboarding

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.vendor.fakes.FakeAuthRepository
import com.chowdash.vendor.fakes.FakeCatalogRepository
import com.chowdash.vendor.fakes.FakeVendorRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import com.chowdash.vendor.fakes.VendorTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VendorGateViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `unauthenticated user resolves to SignedOut`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val vendorRepo = FakeVendorRepository()

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        assertEquals(VendorGateUiState.SignedOut, viewModel.uiState.value)
    }

    @Test
    fun `empty managed vendors resolves to NoStore`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors.clear()
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        assertEquals(VendorGateUiState.NoStore, viewModel.uiState.value)
    }

    @Test
    fun `pending vendor resolves to Pending with campus location name`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.pendingVendor)
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Pending
        assertEquals(VendorTestFixtures.pendingVendor, state.vendor)
        assertEquals("Cafeteria Pavilion", state.campusLocationName)
        assertFalse(state.isRefreshing)
    }

    @Test
    fun `rejected vendor resolves to Rejected exposing rejectionReason`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.rejectedVendor)
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Rejected
        assertEquals(VendorTestFixtures.rejectedVendor, state.vendor)
        assertEquals(
            "Please clarify your campus stall location.",
            state.vendor.rejectionReason,
        )
    }

    @Test
    fun `approved active vendor resolves to Approved with isSuspended false`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.approvedVendor)
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Approved
        assertEquals(VendorTestFixtures.approvedVendor, state.vendor)
        assertFalse(state.isSuspended)
    }

    @Test
    fun `approved inactive vendor resolves to Approved with isSuspended true`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.suspendedVendor)
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Approved
        assertEquals(VendorTestFixtures.suspendedVendor, state.vendor)
        assertTrue(state.isSuspended)
    }

    @Test
    fun `ranks approved active vendor above newer pending and rejected rows`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(
                VendorTestFixtures.rejectedVendor,
                VendorTestFixtures.pendingVendor,
                VendorTestFixtures.suspendedVendor,
                VendorTestFixtures.approvedVendor,
            )
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Approved
        assertEquals(VendorTestFixtures.approvedVendor.id, state.vendor.id)
        assertFalse(state.isSuspended)
    }

    @Test
    fun `refresh re-queries status and transitions from Pending to Approved`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.pendingVendor)
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is VendorGateUiState.Pending)

        vendorRepo.managedVendors = mutableListOf(VendorTestFixtures.approvedVendor)
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value as VendorGateUiState.Approved
        assertEquals(VendorTestFixtures.approvedVendor, state.vendor)
        assertFalse(state.isSuspended)
    }

    @Test
    fun `signOut calls AuthRepository and transitions to SignedOut`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.pendingVendor)
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is VendorGateUiState.Pending)

        viewModel.signOut()
        advanceUntilIdle()

        assertEquals(1, authRepo.signOutCount)
        assertEquals(VendorGateUiState.SignedOut, viewModel.uiState.value)
    }

    @Test
    fun `getManagedVendors failure surfaces Error state and recovers on refresh`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val vendorRepo = FakeVendorRepository().apply {
            getManagedVendorsError = AppErrorException(AppError.Network("Network unavailable"))
        }

        val viewModel = VendorGateViewModel(
            authRepository = authRepo,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val errorState = viewModel.uiState.value as VendorGateUiState.Error
        assertEquals("Network unavailable", errorState.message)

        vendorRepo.getManagedVendorsError = null
        vendorRepo.managedVendors = mutableListOf(VendorTestFixtures.approvedVendor)
        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is VendorGateUiState.Approved)
    }
}
