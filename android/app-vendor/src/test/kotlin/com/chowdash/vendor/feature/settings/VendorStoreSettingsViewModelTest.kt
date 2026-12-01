package com.chowdash.vendor.feature.settings

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.vendor.fakes.FakeAuthRepository
import com.chowdash.vendor.fakes.FakeCatalogRepository
import com.chowdash.vendor.fakes.FakeImageCompressor
import com.chowdash.vendor.fakes.FakeStorageRepository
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
class VendorStoreSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `computes effective commission from vendor commissionBps or falls back to platformSettings defaultCommissionBps`() = runTest {
        val catalogRepo = FakeCatalogRepository().apply {
            platformSettings = VendorTestFixtures.platformSettings.copy(defaultCommissionBps = 1250)
        }
        val vendorWithOverride = VendorTestFixtures.approvedVendor.copy(commissionBps = 1500)
        val vendorWithoutOverride = VendorTestFixtures.approvedVendor.copy(commissionBps = null)

        val vmOverride = VendorStoreSettingsViewModel(
            initialVendor = vendorWithOverride,
            vendorRepository = FakeVendorRepository(),
            catalogRepository = catalogRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
        )
        advanceUntilIdle()

        assertEquals(1500, vmOverride.uiState.value.effectiveCommissionBps)
        assertEquals("15%", vmOverride.uiState.value.effectiveCommissionLabel)

        val vmFallback = VendorStoreSettingsViewModel(
            initialVendor = vendorWithoutOverride,
            vendorRepository = FakeVendorRepository(),
            catalogRepository = catalogRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
        )
        advanceUntilIdle()

        assertEquals(1250, vmFallback.uiState.value.effectiveCommissionBps)
        assertEquals("12.5%", vmFallback.uiState.value.effectiveCommissionLabel)
        assertEquals(VendorTestFixtures.campusLocations.size, vmFallback.uiState.value.campusLocations.size)
    }

    @Test
    fun `validates name non-blank, minOrder via parseCediInputToPesewas, prepTimeMin gte 0, and prepTimeMax gte prepTimeMin`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorStoreSettingsViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
            catalogRepository = FakeCatalogRepository(),
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
        )
        advanceUntilIdle()

        // Blank name
        viewModel.onNameChange("   ")
        viewModel.save()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.nameError)
        assertTrue(vendorRepo.profilePatches.isEmpty())

        // Invalid minOrder inputs
        viewModel.onNameChange("Mama Efua Kitchen")
        for (badMinOrder in listOf("", "-5", "12.345", "abc")) {
            viewModel.onMinOrderInputChange(badMinOrder)
            viewModel.save()
            advanceUntilIdle()
            assertNotNull("Expected minOrderError for '$badMinOrder'", viewModel.uiState.value.minOrderError)
            assertTrue(vendorRepo.profilePatches.isEmpty())
        }

        // Negative prepTimeMin
        viewModel.onMinOrderInputChange("25.50")
        viewModel.onPrepTimeMinInputChange("-1")
        viewModel.save()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.prepTimeMinError)
        assertTrue(vendorRepo.profilePatches.isEmpty())

        // prepTimeMax < prepTimeMin
        viewModel.onPrepTimeMinInputChange("20")
        viewModel.onPrepTimeMaxInputChange("15")
        viewModel.save()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.prepTimeMaxError)
        assertTrue(vendorRepo.profilePatches.isEmpty())

        // Valid inputs save cleanly
        viewModel.onPrepTimeMaxInputChange("35")
        viewModel.save()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.nameError)
        assertNull(viewModel.uiState.value.minOrderError)
        assertNull(viewModel.uiState.value.prepTimeMinError)
        assertNull(viewModel.uiState.value.prepTimeMaxError)
        assertEquals(1, vendorRepo.profilePatches.size)
        val (_, patch) = vendorRepo.profilePatches.single()
        assertEquals(2550, patch.minOrderPesewas)
        assertEquals(20, patch.prepTimeMin)
        assertEquals(35, patch.prepTimeMax)
    }

    @Test
    fun `uploads cover and logo photos via ImageCompressor and StorageRepository and updates store profile`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val storageRepo = FakeStorageRepository()
        val compressor = FakeImageCompressor()
        var syncedVendor = VendorTestFixtures.approvedVendor

        val viewModel = VendorStoreSettingsViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = vendorRepo,
            catalogRepository = FakeCatalogRepository(),
            storageRepository = storageRepo,
            imageCompressor = compressor,
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
            onVendorUpdated = { syncedVendor = it },
        )
        advanceUntilIdle()

        val events = mutableListOf<VendorStoreSettingsEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.uploadCoverPhoto("content://media/picker/cover1")
        advanceUntilIdle()
        viewModel.uploadLogoPhoto("content://media/picker/logo1")
        advanceUntilIdle()

        assertEquals(2, compressor.calls.size)
        assertEquals(2, storageRepo.uploadCalls.size)
        val coverPath = storageRepo.uploadCalls[0].relativePath
        val logoPath = storageRepo.uploadCalls[1].relativePath
        assertTrue("Expected cover_<uuid>.jpg, got $coverPath", coverPath.startsWith("cover_") && coverPath.endsWith(".jpg"))
        assertTrue("Expected logo_<uuid>.jpg, got $logoPath", logoPath.startsWith("logo_") && logoPath.endsWith(".jpg"))

        val expectedCoverUrl = "${storageRepo.baseUrl}/vendors/${VendorTestFixtures.approvedVendor.id}/$coverPath"
        val expectedLogoUrl = "${storageRepo.baseUrl}/vendors/${VendorTestFixtures.approvedVendor.id}/$logoPath"
        assertEquals(expectedCoverUrl, viewModel.uiState.value.coverImageUrl)
        assertEquals(expectedLogoUrl, viewModel.uiState.value.logoImageUrl)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf(VendorStoreSettingsEvent.Saved), events)
        assertEquals(expectedCoverUrl, syncedVendor.coverImageUrl)
        assertEquals(expectedLogoUrl, syncedVendor.logoImageUrl)
        job.cancel()
    }

    @Test
    fun `disables Open Closed switch when vendor isActive is false and supports optimistic toggle with rollback when active`() = runTest {
        val suspendedRepo = FakeVendorRepository().apply {
            managedVendors = mutableListOf(VendorTestFixtures.suspendedVendor)
        }
        val suspendedVm = VendorStoreSettingsViewModel(
            initialVendor = VendorTestFixtures.suspendedVendor,
            vendorRepository = suspendedRepo,
            catalogRepository = FakeCatalogRepository(),
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
        )
        advanceUntilIdle()

        assertTrue(suspendedVm.uiState.value.isSuspended)
        suspendedVm.toggleStoreOpen(true)
        advanceUntilIdle()
        assertFalse(suspendedVm.uiState.value.isOpen)
        assertTrue(suspendedRepo.setVendorOpenCalls.isEmpty())

        // Active vendor rollback on failure
        val activeRepo = FakeVendorRepository().apply {
            setVendorOpenError = AppErrorException(AppError.Network("Offline"))
        }
        var updatedOpen = true
        val activeVm = VendorStoreSettingsViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = activeRepo,
            catalogRepository = FakeCatalogRepository(),
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
            onVendorUpdated = { updatedOpen = it.isOpen },
        )
        advanceUntilIdle()

        activeVm.toggleStoreOpen(false)
        advanceUntilIdle()
        assertTrue("Expected rollback to true", activeVm.uiState.value.isOpen)
        assertNotNull(activeVm.uiState.value.errorMessage)
        assertTrue(updatedOpen)

        // Succeeds when network recovers
        activeRepo.setVendorOpenError = null
        activeVm.toggleStoreOpen(false)
        advanceUntilIdle()
        assertFalse(activeVm.uiState.value.isOpen)
        assertFalse(updatedOpen)
    }

    @Test
    fun `signOut calls AuthRepository signOut and emits SignedOut`() = runTest {
        val authRepo = FakeAuthRepository(AuthSessionState.AUTHENTICATED)
        val viewModel = VendorStoreSettingsViewModel(
            initialVendor = VendorTestFixtures.approvedVendor,
            vendorRepository = FakeVendorRepository(),
            catalogRepository = FakeCatalogRepository(),
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
            authRepository = authRepo,
        )
        advanceUntilIdle()

        val events = mutableListOf<VendorStoreSettingsEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.signOut()
        advanceUntilIdle()

        assertEquals(1, authRepo.signOutCount)
        assertEquals(listOf(VendorStoreSettingsEvent.SignedOut), events)
        job.cancel()
    }
}
