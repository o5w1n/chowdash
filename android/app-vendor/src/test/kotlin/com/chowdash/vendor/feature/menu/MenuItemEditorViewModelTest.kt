package com.chowdash.vendor.feature.menu

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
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
class MenuItemEditorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `edit mode loads existing dish fields formatted with formatPesewasAsCediInput`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = VendorTestFixtures.jollofItem.id,
            vendorRepository = vendorRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.isEditMode)
        assertEquals("Party Jollof", state.name)
        assertEquals("Smoky campus jollof with shito", state.description)
        assertEquals("25.00", state.priceInput)
        assertEquals(VendorTestFixtures.jollofItem.categoryId, state.categoryId)
        assertTrue(state.isPopular)
        assertTrue(state.isAvailable)
        assertEquals(2, state.categories.size)
    }

    @Test
    fun `save validates GH₵ price strictly via parseCediInputToPesewas rejecting invalid negative and 3-decimal strings`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = null,
            vendorRepository = vendorRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
        )
        advanceUntilIdle()

        val events = mutableListOf<MenuItemEditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.onNameChange("Waakye Special")

        for (invalidPrice in listOf("", "-5", "12.345", "abc")) {
            viewModel.onPriceInputChange(invalidPrice)
            viewModel.save()
            advanceUntilIdle()
            assertNotNull("Expected priceError for '$invalidPrice'", viewModel.uiState.value.priceError)
            assertTrue(events.isEmpty())
        }

        // Valid GH₵ input creates the item with exact integer pesewas
        viewModel.onPriceInputChange("35.50")
        viewModel.onCategorySelect(null)
        viewModel.save()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.priceError)
        assertEquals(listOf(MenuItemEditorEvent.Saved), events)
        val created = vendorRepo.menuByVendorId[VendorTestFixtures.approvedVendor.id]!!
            .items
            .firstOrNull { it.name == "Waakye Special" }
        assertNotNull(created)
        assertEquals(3550, created!!.pricePesewas)
        assertNull(created.categoryId)
        job.cancel()
    }

    @Test
    fun `uploadPickedPhoto compresses via ImageCompressor uploads to items uuid jpg and saves returned URL`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val storageRepo = FakeStorageRepository()
        val compressor = FakeImageCompressor()

        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = null,
            vendorRepository = vendorRepo,
            storageRepository = storageRepo,
            imageCompressor = compressor,
        )
        advanceUntilIdle()

        viewModel.uploadPickedPhoto("content://media/picker/0/dish_photo")
        advanceUntilIdle()

        assertEquals(1, compressor.calls.size)
        assertEquals("content://media/picker/0/dish_photo", compressor.calls.first().uriString)
        assertEquals(1, storageRepo.uploadCalls.size)

        val upload = storageRepo.uploadCalls.first()
        assertEquals(VendorTestFixtures.approvedVendor.id, upload.vendorId)
        assertTrue(upload.relativePath.startsWith("items/"))
        assertTrue(upload.relativePath.endsWith(".jpg"))

        val state = viewModel.uiState.value
        assertFalse(state.isUploadingPhoto)
        assertNull(state.photoError)
        assertEquals(
            "https://cdn.chowdash.test/public-assets/vendors/${VendorTestFixtures.approvedVendor.id}/${upload.relativePath}",
            state.imageUrl,
        )
    }

    @Test
    fun `uploadPickedPhoto surfaces error when compression or storage upload fails`() = runTest {
        val compressor = FakeImageCompressor().apply {
            result = Result.failure(IllegalArgumentException("Corrupt image"))
        }
        val storageRepo = FakeStorageRepository()
        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = null,
            vendorRepository = FakeVendorRepository(),
            storageRepository = storageRepo,
            imageCompressor = compressor,
        )
        advanceUntilIdle()

        viewModel.uploadPickedPhoto("content://media/picker/bad")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isUploadingPhoto)
        assertNotNull(viewModel.uiState.value.photoError)
        assertNull(viewModel.uiState.value.imageUrl)
        assertTrue(storageRepo.uploadCalls.isEmpty())
    }

    @Test
    fun `deleteItem on 23503 surfaces friendly guidance without dismissing or removing item`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            deleteMenuItemError = AppErrorException(
                AppError.Validation(
                    message = "Foreign key violation",
                    code = "23503",
                ),
            )
        }
        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = VendorTestFixtures.jollofItem.id,
            vendorRepository = vendorRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
        )
        advanceUntilIdle()

        val events = mutableListOf<MenuItemEditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.deleteItem()
        advanceUntilIdle()

        assertTrue(events.isEmpty())
        assertFalse(viewModel.uiState.value.isDeleting)
        assertEquals(
            "This item is part of past orders and cannot be deleted — mark it Sold out instead.",
            viewModel.uiState.value.deleteErrorMessage,
        )
        assertTrue(
            vendorRepo.menuByVendorId[VendorTestFixtures.approvedVendor.id]!!
                .items
                .any { it.id == VendorTestFixtures.jollofItem.id },
        )
        job.cancel()
    }

    @Test
    fun `deleteItem succeeds and emits Deleted event when dish is unused`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = MenuItemEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            itemId = VendorTestFixtures.soboloItem.id,
            vendorRepository = vendorRepo,
            storageRepository = FakeStorageRepository(),
            imageCompressor = FakeImageCompressor(),
        )
        advanceUntilIdle()

        val events = mutableListOf<MenuItemEditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }

        viewModel.deleteItem()
        advanceUntilIdle()

        assertEquals(listOf(MenuItemEditorEvent.Deleted), events)
        assertFalse(
            vendorRepo.menuByVendorId[VendorTestFixtures.approvedVendor.id]!!
                .items
                .any { it.id == VendorTestFixtures.soboloItem.id },
        )
        job.cancel()
    }
}
