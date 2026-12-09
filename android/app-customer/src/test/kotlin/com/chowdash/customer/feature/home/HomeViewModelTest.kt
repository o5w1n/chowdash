package com.chowdash.customer.feature.home

import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.fakes.FakeAuthRepository
import com.chowdash.customer.fakes.FakeCatalogRepository
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `defaults selected location to signed-in profile defaultLocationId when no preference saved`() = runTest {
        val profile = TestFixtures.userProfile.copy(defaultLocationId = 3L)
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = profile,
        )
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(3L, state.selectedLocation?.id)
        assertEquals("Engineering Hub", state.selectedLocation?.name)
        assertEquals(2L, state.selectedZone?.id)
        assertEquals(400, state.displayedDeliveryFeePesewas)
        assertEquals("GH₵ 4.00", state.displayedDeliveryFeeLabel)
    }

    @Test
    fun `falls back to first active on_campus location when signed out and no preference saved`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val outerZone = DeliveryZone(
            id = 10L,
            code = "outer_environs",
            name = "Outer Environs",
            deliveryFeePesewas = 1500,
            sortOrder = 1,
            isActive = true,
        )
        val onCampusZone = DeliveryZone(
            id = 20L,
            code = "on_campus",
            name = "On-Campus Hostels",
            deliveryFeePesewas = 500,
            sortOrder = 2,
            isActive = true,
        )
        val outerLoc = CampusLocation(
            id = 100L,
            zoneId = 10L,
            name = "Main Highway Gate",
            locationType = "gate",
            sortOrder = 1,
            isActive = true,
        )
        val inactiveOnCampusLoc = CampusLocation(
            id = 101L,
            zoneId = 20L,
            name = "Old Hostel",
            locationType = "hostel",
            sortOrder = 2,
            isActive = false,
        )
        val activeOnCampusLoc = CampusLocation(
            id = 102L,
            zoneId = 20L,
            name = "Unity Hall",
            locationType = "hall",
            sortOrder = 3,
            isActive = true,
        )
        val catalogRepo = FakeCatalogRepository().apply {
            deliveryZones = listOf(outerZone, onCampusZone)
            campusLocations = listOf(outerLoc, inactiveOnCampusLoc, activeOnCampusLoc)
        }
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertEquals(102L, state.selectedLocation?.id)
        assertEquals("Unity Hall", state.selectedLocation?.name)
        assertEquals(500, state.displayedDeliveryFeePesewas)
        assertEquals("GH₵ 5.00", state.displayedDeliveryFeeLabel)
    }

    @Test
    fun `toggling fulfillment mode to PICKUP sets displayed fee to Free and 0 and persists preference`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
            ),
        )

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        assertEquals(500, viewModel.uiState.value.displayedDeliveryFeePesewas)
        assertEquals("GH₵ 5.00", viewModel.uiState.value.displayedDeliveryFeeLabel)

        viewModel.setFulfillmentMode(FulfillmentMode.PICKUP)

        val updated = viewModel.uiState.value
        assertEquals(FulfillmentMode.PICKUP, updated.fulfillmentMode)
        assertEquals(0, updated.displayedDeliveryFeePesewas)
        assertEquals("Free", updated.displayedDeliveryFeeLabel)
        assertEquals(FulfillmentMode.PICKUP, prefsStore.current.fulfillmentMode)
    }

    @Test
    fun `category chip filters featured and popular vendors`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        assertTrue(viewModel.uiState.value.categories.containsAll(listOf("All", "Rice", "Fast Food", "Grill")))
        assertEquals(listOf(TestFixtures.auntyBeeVendor), viewModel.uiState.value.featuredVendors)
        // Featured kitchens are not repeated under Popular.
        assertEquals(1, viewModel.uiState.value.popularVendors.size)
        assertTrue(TestFixtures.auntyBeeVendor !in viewModel.uiState.value.popularVendors)

        viewModel.selectCategory("Rice")

        val riceState = viewModel.uiState.value
        assertEquals("Rice", riceState.selectedCategory)
        assertEquals(listOf(TestFixtures.auntyBeeVendor), riceState.featuredVendors)
        assertTrue(riceState.popularVendors.isEmpty())

        viewModel.selectCategory("Fast Food")

        val fastFoodState = viewModel.uiState.value
        assertTrue(fastFoodState.featuredVendors.isEmpty())
        assertEquals(listOf(TestFixtures.campusGrillVendor), fastFoodState.popularVendors)
    }

    @Test
    fun `tapping favorite heart while signed out emits RequireAuth without calling setFavorite`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val collectedEffects = mutableListOf<HomeEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { collectedEffects += it }
        }

        val initialRepoFavorites = catalogRepo.favoriteVendorIds.toSet()
        viewModel.toggleFavorite(TestFixtures.auntyBeeVendor.id)

        assertEquals(listOf(HomeEffect.RequireAuth), collectedEffects)
        assertEquals(initialRepoFavorites, catalogRepo.favoriteVendorIds)
        job.cancel()
    }

    @Test
    fun `tapping favorite heart while signed in toggles favorite via repository`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        assertTrue(TestFixtures.auntyBeeVendor.id in viewModel.uiState.value.favoriteVendorIds)
        assertFalse(TestFixtures.campusGrillVendor.id in viewModel.uiState.value.favoriteVendorIds)

        viewModel.toggleFavorite(TestFixtures.campusGrillVendor.id)

        assertTrue(TestFixtures.campusGrillVendor.id in viewModel.uiState.value.favoriteVendorIds)
        assertTrue(TestFixtures.campusGrillVendor.id in catalogRepo.favoriteVendorIds)

        viewModel.toggleFavorite(TestFixtures.auntyBeeVendor.id)

        assertFalse(TestFixtures.auntyBeeVendor.id in viewModel.uiState.value.favoriteVendorIds)
        assertFalse(TestFixtures.auntyBeeVendor.id in catalogRepo.favoriteVendorIds)
    }

    @Test
    fun `selecting location persists preference, closes sheet, and updates zone delivery fee`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val catalogRepo = FakeCatalogRepository()
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = HomeViewModel(
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        viewModel.openLocationSheet()
        assertTrue(viewModel.uiState.value.isLocationSheetOpen)

        val engineeringHub = TestFixtures.campusLocations.first { it.id == 3L }
        viewModel.selectLocation(engineeringHub)

        val state = viewModel.uiState.value
        assertFalse(state.isLocationSheetOpen)
        assertEquals(3L, state.selectedLocation?.id)
        assertEquals(3L, prefsStore.current.selectedLocationId)
        assertEquals(400, state.displayedDeliveryFeePesewas)
        assertEquals("GH₵ 4.00", state.displayedDeliveryFeeLabel)
    }
}
