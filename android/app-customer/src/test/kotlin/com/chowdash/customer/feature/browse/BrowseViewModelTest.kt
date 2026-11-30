package com.chowdash.customer.feature.browse

import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.VendorSummary
import com.chowdash.customer.data.CustomerLocalPreferences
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
    fun `displayed delivery fee reflects customer selected destination zone and pickup mode`() = runTest {
        val catalogRepo = FakeCatalogRepository()
        // Engineering Hub (id=3L) is in Academic Block (400p), even though campusGrillVendor is at Hostel Block B (500p)
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 3L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
            ),
        )

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        val academicResults = viewModel.uiState.value.results
        assertEquals(listOf(400, 400), academicResults.map { it.deliveryFeePesewas })
        assertEquals(listOf("GH₵ 4.00", "GH₵ 4.00"), academicResults.map { it.deliveryFeeLabel })

        // Switch destination to Hostel Block A (id=1L, Hostel Zone 500p)
        prefsStore.setSelectedLocationId(1L)
        val hostelResults = viewModel.uiState.value.results
        assertEquals(listOf(500, 500), hostelResults.map { it.deliveryFeePesewas })
        assertEquals(listOf("GH₵ 5.00", "GH₵ 5.00"), hostelResults.map { it.deliveryFeeLabel })

        // Switch to PICKUP -> Free / 0
        prefsStore.setFulfillmentMode(FulfillmentMode.PICKUP)
        val pickupResults = viewModel.uiState.value.results
        assertEquals(listOf(0, 0), pickupResults.map { it.deliveryFeePesewas })
        assertEquals(listOf("Free", "Free"), pickupResults.map { it.deliveryFeeLabel })
    }

    @Test
    fun `lowest fee toggle orders predictably by deliveryFeePesewas, minOrderPesewas, ratingAvg desc, and name`() = runTest {
        val highMinOrderTopRated = TestFixtures.campusGrillVendor.copy(
            id = 21L,
            name = "Zeta Kitchen",
            campusLocationId = 1L,
            minOrderPesewas = 3000,
            ratingAvg = 4.9,
            isFeatured = true,
        )
        val lowMinOrderLowerRated = TestFixtures.auntyBeeVendor.copy(
            id = 22L,
            name = "Beta Kitchen",
            campusLocationId = 3L,
            minOrderPesewas = 1500,
            ratingAvg = 4.2,
            isFeatured = false,
        )
        val lowMinOrderHigherRated = TestFixtures.auntyBeeVendor.copy(
            id = 23L,
            name = "Gamma Kitchen",
            campusLocationId = 3L,
            minOrderPesewas = 1500,
            ratingAvg = 4.7,
            isFeatured = false,
        )
        val lowMinOrderTiedRatingAlpha = TestFixtures.auntyBeeVendor.copy(
            id = 24L,
            name = "Alpha Kitchen",
            campusLocationId = 3L,
            minOrderPesewas = 1500,
            ratingAvg = 4.7,
            isFeatured = false,
        )
        val catalogRepo = FakeCatalogRepository().apply {
            vendors = listOf(
                highMinOrderTopRated,
                lowMinOrderLowerRated,
                lowMinOrderHigherRated,
                lowMinOrderTiedRatingAlpha,
            )
        }
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(selectedLocationId = 1L),
        )

        val viewModel = BrowseViewModel(
            catalogRepository = catalogRepo,
            preferencesStore = prefsStore,
        )

        viewModel.toggleLowestFee()

        val state = viewModel.uiState.value
        assertTrue(state.lowestFeeFirst)
        assertEquals(
            listOf(24L, 23L, 22L, 21L),
            state.results.map { it.vendor.id },
        )
        assertEquals(listOf(500, 500, 500, 500), state.results.map { it.deliveryFeePesewas })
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
