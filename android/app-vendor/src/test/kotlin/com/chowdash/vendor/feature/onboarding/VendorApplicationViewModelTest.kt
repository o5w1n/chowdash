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
class VendorApplicationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `new application pre-fills contact phone from profile and loads campus locations`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val vendorRepo = FakeVendorRepository().apply { managedVendors.clear() }

        val viewModel = VendorApplicationViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            vendorRepository = vendorRepo,
            prefillVendorId = null,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoadingInitial)
        assertFalse(state.isReapplication)
        assertEquals(VendorTestFixtures.vendorUserProfile.phone, state.phone)
        assertEquals(VendorTestFixtures.campusLocations, state.campusLocations)
    }

    @Test
    fun `auto-generates slug from store name until user manually edits slug`() = runTest {
        val viewModel = VendorApplicationViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            catalogRepository = FakeCatalogRepository(),
            vendorRepository = FakeVendorRepository(),
        )
        advanceUntilIdle()

        viewModel.onNameChange("Mama Efua's Kitchen!")
        assertEquals("mama-efuas-kitchen", viewModel.uiState.value.slug)
        assertFalse(viewModel.uiState.value.isSlugManuallyEdited)

        viewModel.onSlugChange("custom-efua-spot")
        assertTrue(viewModel.uiState.value.isSlugManuallyEdited)
        assertEquals("custom-efua-spot", viewModel.uiState.value.slug)

        viewModel.onNameChange("Renamed Kitchen")
        assertEquals("custom-efua-spot", viewModel.uiState.value.slug)
    }

    @Test
    fun `validates blank name, slug, and phone before submitting`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorApplicationViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            catalogRepository = FakeCatalogRepository(),
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.onPhoneChange("   ")
        viewModel.submit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.nameError)
        assertNotNull(state.slugError)
        assertNotNull(state.phoneError)
        assertTrue(vendorRepo.applyRequests.isEmpty())
    }

    @Test
    fun `prefillVendorId loads rejected vendor details with fresh slug suffix`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val vendorRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.rejectedVendor)
        }

        val viewModel = VendorApplicationViewModel(
            authRepository = authRepo,
            catalogRepository = catalogRepo,
            vendorRepository = vendorRepo,
            prefillVendorId = VendorTestFixtures.rejectedVendor.id,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isReapplication)
        assertEquals(VendorTestFixtures.rejectedVendor.name, state.name)
        assertEquals("night-bites-grill-2", state.slug)
        assertEquals(VendorTestFixtures.rejectedVendor.description, state.description)
        assertEquals(VendorTestFixtures.rejectedVendor.categoryTags, state.selectedTags)
        assertEquals(VendorTestFixtures.rejectedVendor.campusLocationId, state.selectedCampusLocationId)
        assertEquals(VendorTestFixtures.rejectedVendor.addressNotes, state.addressNotes)
        assertEquals(VendorTestFixtures.vendorUserProfile.phone, state.phone)
    }

    @Test
    fun `duplicate slug 23505 maps to inline slugError without clearing form`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            applyAsVendorError = AppErrorException(
                AppError.Validation(
                    message = "duplicate key value violates unique constraint \"vendors_slug_key\"",
                    code = "23505",
                ),
            )
        }
        val viewModel = VendorApplicationViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            catalogRepository = FakeCatalogRepository(),
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.onNameChange("Campus Grill")
        viewModel.onDescriptionChange("Charcoal grilled chicken")
        viewModel.toggleCategoryTag("Grills & Shawarma")
        viewModel.onCampusLocationSelected(2L)
        viewModel.onAddressNotesChange("Near Student Center")
        viewModel.onPhoneChange("0244998877")

        viewModel.submit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(VendorApplicationViewModel.DUPLICATE_SLUG_ERROR, state.slugError)
        assertNull(state.generalError)
        assertFalse(state.isSubmitting)
        // Form fields must remain intact
        assertEquals("Campus Grill", state.name)
        assertEquals("campus-grill", state.slug)
        assertEquals("Charcoal grilled chicken", state.description)
        assertEquals(listOf("Grills & Shawarma"), state.selectedTags)
        assertEquals(2L, state.selectedCampusLocationId)
        assertEquals("Near Student Center", state.addressNotes)
        assertEquals("0244998877", state.phone)
    }

    @Test
    fun `successful submission sends request and emits NavigateToGate`() = runTest {
        val vendorRepo = FakeVendorRepository().apply { managedVendors.clear() }
        val viewModel = VendorApplicationViewModel(
            authRepository = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED),
            catalogRepository = FakeCatalogRepository(),
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        var emittedEvent: VendorApplicationEvent? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            emittedEvent = viewModel.events.first()
        }

        viewModel.onNameChange("  Aunty Ama Waakye  ")
        viewModel.onDescriptionChange("Authentic campus waakye")
        viewModel.toggleCategoryTag("Local Dishes")
        viewModel.onCustomTagInputChange("Waakye")
        viewModel.addCustomTag()
        viewModel.onCampusLocationSelected(3L)
        viewModel.onAddressNotesChange("Cafeteria Bay 4")
        viewModel.onPhoneChange("0244112233")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, vendorRepo.applyRequests.size)
        val submitted = vendorRepo.applyRequests.first()
        assertEquals("Aunty Ama Waakye", submitted.name)
        assertEquals("aunty-ama-waakye", submitted.slug)
        assertEquals("Authentic campus waakye", submitted.description)
        assertEquals(listOf("Local Dishes", "Waakye"), submitted.categoryTags)
        assertEquals(3L, submitted.campusLocationId)
        assertEquals("Cafeteria Bay 4", submitted.addressNotes)
        assertEquals("0244112233", submitted.phone)
        assertEquals(VendorApplicationEvent.NavigateToGate, emittedEvent)
        assertFalse(viewModel.uiState.value.isSubmitting)
        collectJob.cancel()
    }
}
