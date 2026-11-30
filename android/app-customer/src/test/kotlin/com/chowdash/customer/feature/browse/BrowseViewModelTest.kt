package com.chowdash.customer.feature.browse

import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.VendorSummary
import com.chowdash.customer.fakes.FakeCatalogRepository
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `search query matches vendor name, category tags, and menu item name`() = runTest {
        val shawarmaItem = MenuItem(
            id = 2000L,
            vendorId = TestFixtures.campusGrillVendor.id,
            categoryId = null,
            name = "Beef Shawarma",
            description = "Chargrilled wraps",
            pricePesewas = 3500,
            isPopular = true,
            isAvailable = true,
            sortOrder = 1,
        )
        val catalogRepo = FakeCatalogRepository().apply {
            menuItems = TestFixtures.menuItems + shawarmaItem
        }
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        // Matches menu item name on Aunty Bee Kitchen only
        viewModel.onSearchQueryChange("Sobolo")
        val dishResults = viewModel.uiState.value.results
        assertEquals(listOf(TestFixtures.auntyBeeVendor.id), dishResults.map { it.vendor.id })
        assertEquals(listOf("Chilled Sobolo"), dishResults.first().matchingDishNames)

        // Matches category tag ("Grill") across both vendors
        viewModel.onSearchQueryChange("Grill")
        val tagResults = viewModel.uiState.value.results
        assertEquals(
            setOf(TestFixtures.auntyBeeVendor.id, TestFixtures.campusGrillVendor.id),
            tagResults.map { it.vendor.id }.toSet(),
        )

        // Matches menu item on Campus Grill only
        viewModel.onSearchQueryChange("Shawarma")
        val grillDishResults = viewModel.uiState.value.results
        assertEquals(listOf(TestFixtures.campusGrillVendor.id), grillDishResults.map { it.vendor.id })
        assertEquals(listOf("Beef Shawarma"), grillDishResults.first().matchingDishNames)
    }

    @Test
    fun `open now filter hides closed vendors`() = runTest {
        val closedVendor = VendorSummary(
            id = 30L,
            name = "Night Bites",
            slug = "night-bites",
            categoryTags = listOf("Snacks"),
            campusLocationId = 1L,
            isOpen = false,
            isActive = true,
            ratingAvg = 4.9,
            ratingCount = 12,
        )
        val catalogRepo = FakeCatalogRepository().apply {
            vendors = TestFixtures.vendors + closedVendor
        }
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        assertTrue(viewModel.uiState.value.results.any { it.vendor.id == closedVendor.id })

        viewModel.toggleOpenNow()

        val state = viewModel.uiState.value
        assertTrue(state.openNowOnly)
        assertFalse(state.results.any { it.vendor.id == closedVendor.id })
        assertEquals(2, state.results.size)
    }

    @Test
    fun `lowest fee toggle sorts matching stores by active delivery fee ascending then rating descending`() = runTest {
        val expensiveHighRated = TestFixtures.campusGrillVendor.copy(
            id = 21L,
            name = "Hostel Top Rated",
            campusLocationId = 1L, // Hostel Zone -> 500p
            ratingAvg = 4.9,
            isFeatured = true,
        )
        val cheapLowerRated = TestFixtures.auntyBeeVendor.copy(
            id = 22L,
            name = "Academic Budget",
            campusLocationId = 3L, // Academic Block -> 400p
            ratingAvg = 4.2,
            isFeatured = false,
        )
        val cheapHigherRated = TestFixtures.auntyBeeVendor.copy(
            id = 23L,
            name = "Academic Favorite",
            campusLocationId = 3L, // Academic Block -> 400p
            ratingAvg = 4.7,
            isFeatured = false,
        )
        val catalogRepo = FakeCatalogRepository().apply {
            vendors = listOf(expensiveHighRated, cheapLowerRated, cheapHigherRated)
        }
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        viewModel.toggleLowestFee()

        val state = viewModel.uiState.value
        assertTrue(state.lowestFeeFirst)
        assertEquals(
            listOf(23L, 22L, 21L),
            state.results.map { it.vendor.id },
        )
        assertEquals(listOf(400, 400, 500), state.results.map { it.deliveryFeePesewas })
    }

    @Test
    fun `initialCategory pre-filters results and selects matching category chip`() = runTest {
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
            initialCategory = "Rice",
        )

        val state = viewModel.uiState.value
        assertEquals("Rice", state.selectedCategory)
        assertEquals(listOf(TestFixtures.auntyBeeVendor.id), state.results.map { it.vendor.id })
    }
}
