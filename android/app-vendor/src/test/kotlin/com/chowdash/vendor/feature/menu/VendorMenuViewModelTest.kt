package com.chowdash.vendor.feature.menu

import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.vendor.fakes.FakeVendorRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import com.chowdash.vendor.fakes.VendorTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class VendorMenuViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `groups dishes by ordered categories plus Uncategorized section for null categoryId`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorMenuViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(3, state.sections.size)

        assertEquals("Rice Dishes", state.sections[0].title)
        assertFalse(state.sections[0].isUncategorized)
        assertEquals(listOf(VendorTestFixtures.jollofItem.id), state.sections[0].items.map { it.id })

        assertEquals("Drinks", state.sections[1].title)
        assertFalse(state.sections[1].isUncategorized)
        assertEquals(listOf(VendorTestFixtures.soboloItem.id), state.sections[1].items.map { it.id })

        assertEquals("Uncategorized", state.sections[2].title)
        assertTrue(state.sections[2].isUncategorized)
        assertNull(state.sections[2].categoryId)
        assertEquals(listOf(VendorTestFixtures.uncategorizedItem.id), state.sections[2].items.map { it.id })
    }

    @Test
    fun `deleting a category moves its dishes into Uncategorized section immediately`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorMenuViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val riceCategoryId = VendorTestFixtures.categories.first().id
        viewModel.selectFilter(MenuCategoryFilter.Category(riceCategoryId))
        assertEquals(1, viewModel.uiState.value.sections.size)

        viewModel.deleteCategory(riceCategoryId)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(MenuCategoryFilter.All, state.selectedFilter)
        assertEquals(1, state.categories.size)
        assertEquals(2, state.sections.size)

        val uncategorized = state.sections.last()
        assertEquals("Uncategorized", uncategorized.title)
        assertTrue(uncategorized.isUncategorized)
        assertEquals(
            setOf(VendorTestFixtures.jollofItem.id, VendorTestFixtures.uncategorizedItem.id),
            uncategorized.items.map { it.id }.toSet(),
        )
    }

    @Test
    fun `createCategory and updateCategory update category list cleanly`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorMenuViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.createCategory("Grilled Specials")
        advanceUntilIdle()

        val created = viewModel.uiState.value.categories.firstOrNull { it.name == "Grilled Specials" }
        assertNotNull(created)
        assertEquals(3, viewModel.uiState.value.categories.size)

        viewModel.updateCategory(categoryId = created!!.id, name = "Flame Grill")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.categories.any { it.id == created.id && it.name == "Flame Grill" })
        assertNull(viewModel.uiState.value.actionErrorMessage)
    }

    @Test
    fun `createCategory rejects blank name without calling repository`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorMenuViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        viewModel.createCategory("   ")
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.categories.size)
        assertNotNull(viewModel.uiState.value.actionErrorMessage)
    }

    @Test
    fun `toggleItemAvailability updates optimistically and rolls back on failure`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorMenuViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val itemId = VendorTestFixtures.jollofItem.id
        assertTrue(viewModel.uiState.value.items.first { it.id == itemId }.isAvailable)

        // Success path: toggle off -> stays false
        viewModel.toggleItemAvailability(itemId, isAvailable = false)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.items.first { it.id == itemId }.isAvailable)
        assertNull(viewModel.uiState.value.actionErrorMessage)

        // Failure path: attempt to toggle back on -> rolls back to false with error message
        vendorRepo.setMenuItemAvailabilityError = AppErrorException(AppError.Network("Offline"))
        viewModel.toggleItemAvailability(itemId, isAvailable = true)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.items.first { it.id == itemId }.isAvailable)
        assertNotNull(viewModel.uiState.value.actionErrorMessage)
        assertTrue(viewModel.uiState.value.togglingItemIds.isEmpty())
    }
}
