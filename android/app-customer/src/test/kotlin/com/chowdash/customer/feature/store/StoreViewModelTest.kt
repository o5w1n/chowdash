package com.chowdash.customer.feature.store

import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.VendorDetail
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StoreViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `builds Popular section followed by active categories ordered by sortOrder having items`() = runTest {
        val catDrinks = MenuCategory(id = 2L, vendorId = 10L, name = "Drinks", sortOrder = 2, isActive = true)
        val catRice = MenuCategory(id = 1L, vendorId = 10L, name = "Rice Dishes", sortOrder = 1, isActive = true)
        val catEmpty = MenuCategory(id = 3L, vendorId = 10L, name = "Empty Category", sortOrder = 0, isActive = true)
        val catInactive = MenuCategory(id = 4L, vendorId = 10L, name = "Inactive", sortOrder = 3, isActive = false)

        val popularRice = TestFixtures.jollofItem.copy(id = 10L, categoryId = 1L, isPopular = true, sortOrder = 1)
        val regularRice = TestFixtures.jollofItem.copy(id = 11L, name = "Waakye", categoryId = 1L, isPopular = false, sortOrder = 2)
        val drinkItem = TestFixtures.soboloItem.copy(id = 12L, categoryId = 2L, isPopular = false, sortOrder = 1)
        val inactiveCatItem = TestFixtures.soboloItem.copy(id = 13L, name = "Hidden", categoryId = 4L, isPopular = false, sortOrder = 1)

        val catalogRepo = FakeCatalogRepository().apply {
            vendorDetailsById[10L] = VendorDetail(
                vendor = TestFixtures.auntyBeeVendor,
                categories = listOf(catDrinks, catInactive, catEmpty, catRice),
                items = listOf(drinkItem, regularRice, popularRice, inactiveCatItem),
                optionGroupsByItemId = emptyMap(),
                optionsByGroupId = emptyMap(),
            )
        }
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = StoreViewModel(
            vendorId = 10L,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf("Popular", "Rice Dishes", "Drinks"), state.sections.map { it.title })
        assertEquals(listOf(popularRice), state.sections[0].items)
        assertEquals(listOf(popularRice, regularRice), state.sections[1].items)
        assertEquals(listOf(drinkItem), state.sections[2].items)
    }

    @Test
    fun `resolves delivery fee label for DELIVERY and shows Pickup available for PICKUP`() = runTest {
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
            ),
        )

        val viewModel = StoreViewModel(
            vendorId = TestFixtures.auntyBeeVendor.id,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val deliveryState = viewModel.uiState.value
        assertEquals(500, deliveryState.deliveryFeePesewas)
        assertEquals("GH₵ 5.00", deliveryState.deliveryFeeLabel)
        assertEquals("Minimum GH₵ 20.00", deliveryState.minOrderLabel)

        prefsStore.setFulfillmentMode(FulfillmentMode.PICKUP)

        val pickupState = viewModel.uiState.value
        assertEquals(0, pickupState.deliveryFeePesewas)
        assertEquals("Pickup available", pickupState.deliveryFeeLabel)
    }

    @Test
    fun `blocks opening ItemOptionSheet when menu item is unavailable`() = runTest {
        val unavailableItem = TestFixtures.jollofItem.copy(id = 2001L, isAvailable = false)
        val availableItem = TestFixtures.soboloItem.copy(id = 2002L, isAvailable = true)
        val catalogRepo = FakeCatalogRepository().apply {
            vendorDetailsById[10L] = TestFixtures.auntyBeeDetail.copy(
                items = listOf(unavailableItem, availableItem),
            )
        }
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = StoreViewModel(
            vendorId = 10L,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        viewModel.onItemClicked(unavailableItem)
        assertNull(viewModel.uiState.value.selectedItemSession)

        viewModel.onItemClicked(availableItem)
        assertNotNull(viewModel.uiState.value.selectedItemSession)
        assertEquals(availableItem.id, viewModel.uiState.value.selectedItemSession?.item?.id)
    }

    @Test
    fun `blocks opening ItemOptionSheet when vendor is closed`() = runTest {
        val closedVendor = TestFixtures.auntyBeeVendor.copy(isOpen = false)
        val availableItem = TestFixtures.jollofItem.copy(isAvailable = true)
        val catalogRepo = FakeCatalogRepository().apply {
            vendorDetailsById[10L] = TestFixtures.auntyBeeDetail.copy(
                vendor = closedVendor,
                items = listOf(availableItem),
            )
        }
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = StoreViewModel(
            vendorId = 10L,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        assertFalse(viewModel.uiState.value.isStoreOpen)
        viewModel.onItemClicked(availableItem)
        assertNull(viewModel.uiState.value.selectedItemSession)
    }

    @Test
    fun `tapping favorite while signed out emits RequireAuth without mutating favorites`() = runTest {
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = StoreViewModel(
            vendorId = TestFixtures.auntyBeeVendor.id,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        val collectedEffects = mutableListOf<StoreEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { collectedEffects += it }
        }

        val initialFavorites = catalogRepo.favoriteVendorIds.toSet()
        viewModel.toggleFavorite()

        assertEquals(listOf(StoreEffect.RequireAuth), collectedEffects)
        assertEquals(initialFavorites, catalogRepo.favoriteVendorIds)
        job.cancel()
    }

    @Test
    fun `tapping favorite while signed in toggles favorite via repository`() = runTest {
        val catalogRepo = FakeCatalogRepository()
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.AUTHENTICATED)
        val prefsStore = FakeCustomerPreferencesStore()

        val viewModel = StoreViewModel(
            vendorId = TestFixtures.auntyBeeVendor.id,
            catalogRepository = catalogRepo,
            authRepository = authRepo,
            preferencesStore = prefsStore,
        )

        assertTrue(viewModel.uiState.value.isFavorite)

        viewModel.toggleFavorite()
        assertFalse(viewModel.uiState.value.isFavorite)
        assertFalse(TestFixtures.auntyBeeVendor.id in catalogRepo.favoriteVendorIds)

        viewModel.toggleFavorite()
        assertTrue(viewModel.uiState.value.isFavorite)
        assertTrue(TestFixtures.auntyBeeVendor.id in catalogRepo.favoriteVendorIds)
    }
}
