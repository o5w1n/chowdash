package com.chowdash.customer.feature.account

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.customer.fakes.FakeAuthRepository
import com.chowdash.customer.fakes.FakeCatalogRepository
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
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
class AccountViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `unauthenticated session yields unauthenticated state`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = AccountViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isAuthenticated)
        assertNull(state.profile)
        assertTrue(state.favoriteVendors.isEmpty())
    }

    @Test
    fun `authenticated session loads profile, campus locations, and favorite vendors`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = AccountViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.isAuthenticated)
        assertEquals(TestFixtures.userProfile, state.profile)
        assertEquals("Kwame Mensah", state.fullNameInput)
        assertEquals("0241234567", state.phoneInput)
        assertEquals(1L, state.selectedDefaultLocationId)
        assertEquals(TestFixtures.campusLocations, state.campusLocations)
        assertEquals(listOf(TestFixtures.auntyBeeVendor), state.favoriteVendors)
    }

    @Test
    fun `saveProfile updates profile and selected default location in preferences`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = AccountViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        viewModel.onFullNameChange("Kwame K. Mensah")
        viewModel.onPhoneChange("0551112222")
        viewModel.onDefaultLocationSelected(3L)
        viewModel.saveProfile()

        assertEquals(1, authRepo.updateProfileCalls.size)
        val call = authRepo.updateProfileCalls.first()
        assertEquals("Kwame K. Mensah", call.fullName)
        assertEquals("0551112222", call.phone)
        assertEquals(3L, call.defaultLocationId)

        val state = viewModel.uiState.value
        assertFalse(state.isSaving)
        assertEquals("Kwame K. Mensah", state.profile?.fullName)
        assertEquals("0551112222", state.profile?.phone)
        assertEquals(3L, state.profile?.defaultLocationId)
        assertEquals(3L, prefsStore.current.selectedLocationId)
        assertNull(state.errorMessage)
    }

    @Test
    fun `saveProfile surfaces repository error while preserving user inputs`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED).apply {
            updateProfileError = AppErrorException(AppError.Network("Network timeout"))
        }
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = AccountViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        viewModel.onFullNameChange("Updated Name")
        viewModel.saveProfile()

        val state = viewModel.uiState.value
        assertFalse(state.isSaving)
        assertEquals("Network timeout", state.errorMessage)
        assertEquals("Updated Name", state.fullNameInput)
    }

    @Test
    fun `signOut calls repository and transitions to unauthenticated state`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = AccountViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        viewModel.signOut()

        assertEquals(1, authRepo.signOutCount)
        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertNull(viewModel.uiState.value.profile)
    }
}
