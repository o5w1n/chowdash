package com.chowdash.vendor.feature.menu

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
class OptionGroupsEditorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads option groups and nested options for menuItemId`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = OptionGroupsEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            menuItemId = VendorTestFixtures.jollofItem.id,
            itemName = VendorTestFixtures.jollofItem.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(1, state.groups.size)
        assertEquals("Protein", state.groups.first().name)
        assertEquals(2, state.optionsByGroupId[VendorTestFixtures.proteinGroup.id]?.size)
    }

    @Test
    fun `saveOptionGroup enforces validateOptionGroupDraft rejecting required with minSelect 0 and maxSelect less than minSelect`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = OptionGroupsEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            menuItemId = VendorTestFixtures.jollofItem.id,
            itemName = VendorTestFixtures.jollofItem.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        var succeeded = false

        // Required with minSelect = 0 -> rejected
        viewModel.saveOptionGroup(
            name = "Sauce",
            isRequired = true,
            minSelect = 0,
            maxSelect = 2,
            onSuccess = { succeeded = true },
        )
        advanceUntilIdle()
        assertFalse(succeeded)
        assertNotNull(viewModel.uiState.value.formErrorMessage)
        assertEquals(1, viewModel.uiState.value.groups.size)

        // maxSelect < minSelect -> rejected
        viewModel.saveOptionGroup(
            name = "Toppings",
            isRequired = false,
            minSelect = 3,
            maxSelect = 2,
            onSuccess = { succeeded = true },
        )
        advanceUntilIdle()
        assertFalse(succeeded)
        assertNotNull(viewModel.uiState.value.formErrorMessage)
        assertEquals(1, viewModel.uiState.value.groups.size)

        // Valid group -> created
        viewModel.saveOptionGroup(
            name = "Extras",
            isRequired = false,
            minSelect = 0,
            maxSelect = 3,
            onSuccess = { succeeded = true },
        )
        advanceUntilIdle()
        assertTrue(succeeded)
        assertNull(viewModel.uiState.value.formErrorMessage)
        assertEquals(2, viewModel.uiState.value.groups.size)
        assertTrue(viewModel.uiState.value.groups.any { it.name == "Extras" && it.maxSelect == 3 })
    }

    @Test
    fun `saveOption parses GH₵ price delta via parseCediInputToPesewas and supports update and delete`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = OptionGroupsEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            menuItemId = VendorTestFixtures.jollofItem.id,
            itemName = VendorTestFixtures.jollofItem.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val groupId = VendorTestFixtures.proteinGroup.id
        var callbackCount = 0

        // Invalid price delta rejected
        viewModel.saveOption(
            optionGroupId = groupId,
            name = "Beef Skewers",
            priceDeltaInput = "-3.50",
            isDefault = false,
            isAvailable = true,
            onSuccess = { callbackCount++ },
        )
        advanceUntilIdle()
        assertEquals(0, callbackCount)
        assertNotNull(viewModel.uiState.value.formErrorMessage)

        // Valid create
        viewModel.saveOption(
            optionGroupId = groupId,
            name = "Beef Skewers",
            priceDeltaInput = "12.50",
            isDefault = false,
            isAvailable = true,
            onSuccess = { callbackCount++ },
        )
        advanceUntilIdle()
        assertEquals(1, callbackCount)
        assertNull(viewModel.uiState.value.formErrorMessage)

        val createdOption = viewModel.uiState.value.optionsByGroupId[groupId]
            ?.firstOrNull { it.name == "Beef Skewers" }
        assertNotNull(createdOption)
        assertEquals(1250, createdOption!!.priceDeltaPesewas)

        // Valid update
        viewModel.saveOption(
            optionGroupId = groupId,
            editingOptionId = createdOption.id,
            name = "Spicy Beef Skewers",
            priceDeltaInput = "14.00",
            isDefault = true,
            isAvailable = false,
            onSuccess = { callbackCount++ },
        )
        advanceUntilIdle()
        assertEquals(2, callbackCount)
        val updatedOption = viewModel.uiState.value.optionsByGroupId[groupId]
            ?.firstOrNull { it.id == createdOption.id }
        assertNotNull(updatedOption)
        assertEquals("Spicy Beef Skewers", updatedOption!!.name)
        assertEquals(1400, updatedOption.priceDeltaPesewas)
        assertTrue(updatedOption.isDefault)
        assertFalse(updatedOption.isAvailable)

        // Delete option
        viewModel.deleteOption(optionGroupId = groupId, optionId = createdOption.id)
        advanceUntilIdle()
        assertFalse(
            viewModel.uiState.value.optionsByGroupId[groupId].orEmpty().any { it.id == createdOption.id },
        )
    }

    @Test
    fun `deleteOptionGroup removes group and its nested options`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = OptionGroupsEditorViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            menuItemId = VendorTestFixtures.jollofItem.id,
            itemName = VendorTestFixtures.jollofItem.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val groupId = VendorTestFixtures.proteinGroup.id
        viewModel.deleteOptionGroup(groupId)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.groups.isEmpty())
        assertNull(viewModel.uiState.value.optionsByGroupId[groupId])
    }
}
