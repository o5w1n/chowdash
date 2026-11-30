package com.chowdash.customer.feature.store

import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ItemOptionViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `pre-selects default available single-select option or falls back to first available when required`() = runTest {
        val requiredWithDefault = ItemOptionGroup(
            id = 1L,
            menuItemId = 1000L,
            name = "Protein",
            isRequired = true,
            minSelect = 1,
            maxSelect = 1,
            sortOrder = 1,
        )
        val requiredUnavailableDefault = ItemOptionGroup(
            id = 2L,
            menuItemId = 1000L,
            name = "Base",
            isRequired = true,
            minSelect = 1,
            maxSelect = 1,
            sortOrder = 2,
        )
        val optionalSingle = ItemOptionGroup(
            id = 3L,
            menuItemId = 1000L,
            name = "Spice",
            isRequired = false,
            minSelect = 0,
            maxSelect = 1,
            sortOrder = 3,
        )

        val optionsByGroup = mapOf(
            1L to listOf(
                ItemOption(101L, 1L, "Beef", priceDeltaPesewas = 1000, isDefault = false, isAvailable = true, sortOrder = 1),
                ItemOption(102L, 1L, "Chicken", priceDeltaPesewas = 1500, isDefault = true, isAvailable = true, sortOrder = 2),
            ),
            2L to listOf(
                ItemOption(201L, 2L, "Jollof (Out)", priceDeltaPesewas = 0, isDefault = true, isAvailable = false, sortOrder = 1),
                ItemOption(202L, 2L, "Fried Rice", priceDeltaPesewas = 200, isDefault = false, isAvailable = true, sortOrder = 2),
            ),
            3L to listOf(
                ItemOption(301L, 3L, "Extra Shito", priceDeltaPesewas = 300, isDefault = false, isAvailable = true, sortOrder = 1),
            ),
        )

        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.jollofItem,
            optionGroups = listOf(optionalSingle, requiredUnavailableDefault, requiredWithDefault),
            optionsByGroupId = optionsByGroup,
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        val state = viewModel.uiState.value
        assertEquals(listOf(1L, 2L, 3L), state.groups.map { it.group.id })
        assertEquals(setOf(102L), state.selectedOptionIdsByGroup[1L])
        assertEquals(setOf(202L), state.selectedOptionIdsByGroup[2L])
        assertTrue(state.selectedOptionIdsByGroup[3L].orEmpty().isEmpty())
        assertTrue(state.isAddEnabled)
    }

    @Test
    fun `radio switches option in single-select group and ignores unavailable option`() = runTest {
        val group = TestFixtures.proteinGroup
        val unavailableOption = ItemOption(
            id = 5003L,
            optionGroupId = 500L,
            name = "Lamb Chops",
            priceDeltaPesewas = 3000,
            isDefault = false,
            isAvailable = false,
            sortOrder = 3,
        )
        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.jollofItem,
            optionGroups = listOf(group),
            optionsByGroupId = mapOf(500L to (TestFixtures.proteinOptions + unavailableOption)),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        assertEquals(setOf(5001L), viewModel.uiState.value.selectedOptionIdsByGroup[500L])

        viewModel.toggleOption(groupId = 500L, optionId = 5002L)
        assertEquals(setOf(5002L), viewModel.uiState.value.selectedOptionIdsByGroup[500L])

        viewModel.toggleOption(groupId = 500L, optionId = 5003L)
        assertEquals(setOf(5002L), viewModel.uiState.value.selectedOptionIdsByGroup[500L])
    }

    @Test
    fun `checkbox enforces maxSelect cap in multi-select group`() = runTest {
        val toppingsGroup = ItemOptionGroup(
            id = 600L,
            menuItemId = 1000L,
            name = "Extras",
            isRequired = false,
            minSelect = 0,
            maxSelect = 2,
            sortOrder = 1,
        )
        val toppings = listOf(
            ItemOption(6001L, 600L, "Kelewele", priceDeltaPesewas = 500, sortOrder = 1),
            ItemOption(6002L, 600L, "Coleslaw", priceDeltaPesewas = 300, sortOrder = 2),
            ItemOption(6003L, 600L, "Boiled Egg", priceDeltaPesewas = 200, sortOrder = 3),
        )

        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.jollofItem,
            optionGroups = listOf(toppingsGroup),
            optionsByGroupId = mapOf(600L to toppings),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        viewModel.toggleOption(600L, 6001L)
        viewModel.toggleOption(600L, 6002L)
        viewModel.toggleOption(600L, 6003L)

        assertEquals(setOf(6001L, 6002L), viewModel.uiState.value.selectedOptionIdsByGroup[600L])

        viewModel.toggleOption(600L, 6001L)
        viewModel.toggleOption(600L, 6003L)

        assertEquals(setOf(6002L, 6003L), viewModel.uiState.value.selectedOptionIdsByGroup[600L])
    }

    @Test
    fun `CTA total updates live as base price plus deltas multiplied by quantity`() = runTest {
        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.jollofItem, // 2500
            optionGroups = listOf(TestFixtures.proteinGroup),
            optionsByGroupId = mapOf(500L to TestFixtures.proteinOptions), // default 5001 (+1500)
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        assertEquals(4000, viewModel.uiState.value.totalPricePesewas)
        assertEquals("Add to order · GH₵ 40.00", viewModel.uiState.value.addToOrderLabel)

        viewModel.incrementQuantity()
        assertEquals(2, viewModel.uiState.value.quantity)
        assertEquals(8000, viewModel.uiState.value.totalPricePesewas)
        assertEquals("Add to order · GH₵ 80.00", viewModel.uiState.value.addToOrderLabel)

        viewModel.toggleOption(500L, 5002L) // +2000 -> unit 4500 * 2 = 9000
        assertEquals(9000, viewModel.uiState.value.totalPricePesewas)
        assertEquals("Add to order · GH₵ 90.00", viewModel.uiState.value.addToOrderLabel)

        viewModel.decrementQuantity()
        viewModel.decrementQuantity() // stays at min 1
        assertEquals(1, viewModel.uiState.value.quantity)
        assertEquals(4500, viewModel.uiState.value.totalPricePesewas)
    }

    @Test
    fun `special instructions is capped cleanly at 200 characters`() = runTest {
        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.soboloItem,
            optionGroups = emptyList(),
            optionsByGroupId = emptyMap(),
            preferencesStore = FakeCustomerPreferencesStore(),
        )

        val longText = "a".repeat(250)
        viewModel.onSpecialInstructionsChange(longText)

        assertEquals(200, viewModel.uiState.value.specialInstructions.length)
        assertEquals("a".repeat(200), viewModel.uiState.value.specialInstructions)
    }

    @Test
    fun `adding from Vendor B when cart has Vendor A raises conflict — dismiss keeps Vendor A, confirm replaces`() = runTest {
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(cart = TestFixtures.sampleCartState), // Vendor 10L Aunty Bee Kitchen
        )
        val vendorBItem = TestFixtures.soboloItem.copy(
            id = 3001L,
            vendorId = TestFixtures.campusGrillVendor.id,
            name = "Chicken Shawarma",
            pricePesewas = 3500,
        )

        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.campusGrillVendor, // Vendor 20L Campus Grill
            menuItem = vendorBItem,
            optionGroups = emptyList(),
            optionsByGroupId = emptyMap(),
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<ItemOptionEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        viewModel.addToCart()

        val conflict = viewModel.uiState.value.vendorConflict
        assertNotNull(conflict)
        assertEquals(10L, conflict?.existingVendorId)
        assertEquals("Aunty Bee Kitchen", conflict?.existingVendorName)
        assertEquals("Campus Grill", conflict?.newVendorName)
        assertEquals(10L, prefsStore.current.cart.vendorId)
        assertTrue(effects.isEmpty())

        viewModel.dismissVendorConflict()
        assertNull(viewModel.uiState.value.vendorConflict)
        assertEquals(10L, prefsStore.current.cart.vendorId)
        assertEquals(TestFixtures.sampleCartState, prefsStore.current.cart)
        assertTrue(effects.isEmpty())

        viewModel.addToCart()
        assertNotNull(viewModel.uiState.value.vendorConflict)

        viewModel.confirmVendorConflict()
        assertNull(viewModel.uiState.value.vendorConflict)
        assertEquals(20L, prefsStore.current.cart.vendorId)
        assertEquals("Campus Grill", prefsStore.current.cart.vendorName)
        assertEquals(1, prefsStore.current.cart.items.size)
        assertEquals("Chicken Shawarma", prefsStore.current.cart.items.first().itemName)
        assertEquals(listOf(ItemOptionEffect.AddedToCart), effects)

        job.cancel()
    }

    @Test
    fun `adding valid item from empty cart saves cart and emits AddedToCart`() = runTest {
        val prefsStore = FakeCustomerPreferencesStore()
        val viewModel = ItemOptionViewModel(
            vendor = TestFixtures.auntyBeeVendor,
            menuItem = TestFixtures.jollofItem,
            optionGroups = listOf(TestFixtures.proteinGroup),
            optionsByGroupId = mapOf(500L to TestFixtures.proteinOptions),
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<ItemOptionEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        viewModel.onSpecialInstructionsChange("  No onions  ")
        viewModel.incrementQuantity()
        viewModel.addToCart()

        assertNull(viewModel.uiState.value.vendorConflict)
        assertEquals(10L, prefsStore.current.cart.vendorId)
        assertEquals(2, prefsStore.current.cart.totalItemCount)
        assertEquals(8000, prefsStore.current.cart.subtotalPesewas)
        assertEquals("No onions", prefsStore.current.cart.items.first().specialInstructions)
        assertEquals(listOf(ItemOptionEffect.AddedToCart), effects)

        job.cancel()
    }
}
