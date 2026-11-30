package com.chowdash.customer.feature.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.CartState
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import com.chowdash.customer.feature.home.resolveSelectedLocation
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class StoreMenuSection(
    val id: String,
    val title: String,
    val items: List<MenuItem>,
)

data class ItemOptionSession(
    val sessionId: Long,
    val vendor: VendorSummary,
    val item: MenuItem,
    val optionGroups: List<ItemOptionGroup>,
    val optionsByGroupId: Map<Long, List<ItemOption>>,
)

data class StoreUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val vendor: VendorSummary? = null,
    val sections: List<StoreMenuSection> = emptyList(),
    val selectedSectionIndex: Int = 0,
    val isFavorite: Boolean = false,
    val fulfillmentMode: FulfillmentMode = FulfillmentMode.DELIVERY,
    val deliveryFeePesewas: Int = 0,
    val deliveryFeeLabel: String = "Free",
    val minOrderLabel: String = "Minimum GH₵ 0.00",
    val isStoreOpen: Boolean = false,
    val cart: CartState = CartState(),
    val selectedItemSession: ItemOptionSession? = null,
)

sealed interface StoreEffect {
    data object RequireAuth : StoreEffect
    data class ShowMessage(val message: String) : StoreEffect
}

class StoreViewModel(
    private val vendorId: Long,
    private val catalogRepository: CatalogRepository,
    private val authRepository: AuthRepository,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private data class Snapshot(
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val vendorDetail: VendorDetail? = null,
        val zones: List<DeliveryZone> = emptyList(),
        val locations: List<CampusLocation> = emptyList(),
        val isAuthenticated: Boolean = false,
        val profile: UserProfile? = null,
        val favoriteVendorIds: Set<Long> = emptySet(),
        val preferences: CustomerLocalPreferences = CustomerLocalPreferences(),
        val selectedSectionIndex: Int = 0,
        val selectedItemSession: ItemOptionSession? = null,
    )

    private var snapshot = Snapshot()
    private var nextSessionId = 1L

    private val _uiState = MutableStateFlow(StoreUiState())
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    private val _effects = Channel<StoreEffect>(Channel.BUFFERED)
    val effects: Flow<StoreEffect> = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                snapshot = snapshot.copy(preferences = prefs)
                publishUiState()
            }
        }

        viewModelScope.launch {
            authRepository.sessionStatus.collectLatest { status ->
                when (status) {
                    AuthSessionState.INITIALIZING -> Unit
                    AuthSessionState.UNAUTHENTICATED -> {
                        snapshot = snapshot.copy(
                            isAuthenticated = false,
                            profile = null,
                            favoriteVendorIds = emptySet(),
                        )
                        publishUiState()
                    }
                    AuthSessionState.AUTHENTICATED -> {
                        loadUserContext()
                    }
                }
            }
        }

        viewModelScope.launch {
            loadStoreData()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            snapshot = snapshot.copy(isLoading = true, errorMessage = null)
            publishUiState()
            loadStoreData()
            if (authRepository.currentUserId() != null) {
                loadUserContext()
            }
        }
    }

    fun selectSection(index: Int) {
        val sectionsCount = _uiState.value.sections.size
        if (sectionsCount == 0) return
        val clamped = index.coerceIn(0, sectionsCount - 1)
        if (snapshot.selectedSectionIndex == clamped) return
        snapshot = snapshot.copy(selectedSectionIndex = clamped)
        publishUiState()
    }

    fun onItemClicked(item: MenuItem) {
        val detail = snapshot.vendorDetail ?: return
        if (!detail.vendor.isOpen || !item.isAvailable) {
            return
        }

        val session = ItemOptionSession(
            sessionId = nextSessionId++,
            vendor = detail.vendor,
            item = item,
            optionGroups = detail.optionGroupsByItemId[item.id].orEmpty(),
            optionsByGroupId = detail.optionsByGroupId,
        )
        snapshot = snapshot.copy(selectedItemSession = session)
        publishUiState()
    }

    fun dismissItemSheet() {
        if (snapshot.selectedItemSession == null) return
        snapshot = snapshot.copy(selectedItemSession = null)
        publishUiState()
    }

    fun toggleFavorite() {
        viewModelScope.launch {
            if (authRepository.currentUserId() == null) {
                _effects.send(StoreEffect.RequireAuth)
                return@launch
            }

            val previousFavorites = snapshot.favoriteVendorIds
            val targetFavorite = vendorId !in previousFavorites
            val optimisticFavorites = if (targetFavorite) {
                previousFavorites + vendorId
            } else {
                previousFavorites - vendorId
            }
            snapshot = snapshot.copy(favoriteVendorIds = optimisticFavorites)
            publishUiState()

            catalogRepository.setFavorite(vendorId = vendorId, isFavorite = targetFavorite).onFailure { error ->
                snapshot = snapshot.copy(favoriteVendorIds = previousFavorites)
                publishUiState()
                _effects.send(
                    StoreEffect.ShowMessage(error.message ?: "Could not update favorite."),
                )
            }
        }
    }

    private suspend fun loadStoreData() {
        val bundle = coroutineScope {
            val detailDeferred = async { catalogRepository.getVendorDetail(vendorId) }
            val zonesDeferred = async { catalogRepository.getDeliveryZones() }
            val locationsDeferred = async { catalogRepository.getCampusLocations() }
            StoreLoadBundle(
                detail = detailDeferred.await(),
                zones = zonesDeferred.await(),
                locations = locationsDeferred.await(),
            )
        }

        val detail = bundle.detail.getOrNull()
        val firstError = bundle.detail.exceptionOrNull()
            ?: bundle.zones.exceptionOrNull()
            ?: bundle.locations.exceptionOrNull()

        snapshot = snapshot.copy(
            isLoading = false,
            errorMessage = firstError?.message,
            vendorDetail = detail ?: snapshot.vendorDetail,
            zones = bundle.zones.getOrNull() ?: snapshot.zones,
            locations = bundle.locations.getOrNull() ?: snapshot.locations,
        )
        publishUiState()
    }

    private suspend fun loadUserContext() {
        val (profileResult, favoritesResult) = coroutineScope {
            val profileDeferred = async { authRepository.getProfile() }
            val favoritesDeferred = async { catalogRepository.getFavoriteVendorIds() }
            profileDeferred.await() to favoritesDeferred.await()
        }

        snapshot = snapshot.copy(
            isAuthenticated = true,
            profile = profileResult.getOrNull() ?: snapshot.profile,
            favoriteVendorIds = favoritesResult.getOrDefault(snapshot.favoriteVendorIds),
        )
        publishUiState()
    }

    private fun publishUiState() {
        val detail = snapshot.vendorDetail
        val vendor = detail?.vendor
        val sections = if (detail != null) {
            buildStoreSections(detail)
        } else {
            emptyList()
        }

        val activeZones = snapshot.zones
            .filter { it.isActive }
            .sortedWith(compareBy<DeliveryZone> { it.sortOrder }.thenBy { it.id })
        val activeZoneIds = activeZones.mapTo(hashSetOf()) { it.id }
        val activeLocations = snapshot.locations
            .filter { it.isActive && it.zoneId in activeZoneIds }
            .sortedWith(compareBy<CampusLocation> { it.sortOrder }.thenBy { it.name })

        val selectedLocation = resolveSelectedLocation(
            activeLocations = activeLocations,
            activeZones = activeZones,
            preferredLocationId = snapshot.preferences.selectedLocationId,
            profileDefaultLocationId = if (snapshot.isAuthenticated) snapshot.profile?.defaultLocationId else null,
        )
        val selectedZone = selectedLocation?.let { loc ->
            activeZones.firstOrNull { it.id == loc.zoneId }
        }

        val fulfillmentMode = snapshot.preferences.fulfillmentMode
        val deliveryFeePesewas = when (fulfillmentMode) {
            FulfillmentMode.PICKUP -> 0
            FulfillmentMode.DELIVERY -> selectedZone?.deliveryFeePesewas ?: 0
        }
        val deliveryFeeLabel = when {
            fulfillmentMode == FulfillmentMode.PICKUP -> "Pickup available"
            deliveryFeePesewas == 0 -> "Free"
            else -> formatPesewas(deliveryFeePesewas)
        }

        val clampedSectionIndex = if (sections.isEmpty()) {
            0
        } else {
            snapshot.selectedSectionIndex.coerceIn(0, sections.lastIndex)
        }

        _uiState.value = StoreUiState(
            isLoading = snapshot.isLoading && vendor == null,
            errorMessage = snapshot.errorMessage,
            vendor = vendor,
            sections = sections,
            selectedSectionIndex = clampedSectionIndex,
            isFavorite = vendorId in snapshot.favoriteVendorIds,
            fulfillmentMode = fulfillmentMode,
            deliveryFeePesewas = deliveryFeePesewas,
            deliveryFeeLabel = deliveryFeeLabel,
            minOrderLabel = "Minimum ${formatPesewas(vendor?.minOrderPesewas ?: 0)}",
            isStoreOpen = vendor?.isOpen == true,
            cart = snapshot.preferences.cart,
            selectedItemSession = snapshot.selectedItemSession,
        )
    }

    private data class StoreLoadBundle(
        val detail: Result<VendorDetail>,
        val zones: Result<List<DeliveryZone>>,
        val locations: Result<List<CampusLocation>>,
    )
}

internal fun buildStoreSections(detail: VendorDetail): List<StoreMenuSection> {
    val sortedItems = detail.items.sortedWith(
        compareBy<MenuItem> { it.sortOrder }.thenBy { it.id },
    )
    if (sortedItems.isEmpty()) return emptyList()

    val sections = mutableListOf<StoreMenuSection>()

    val popularItems = sortedItems.filter { it.isPopular }
    if (popularItems.isNotEmpty()) {
        sections += StoreMenuSection(
            id = "popular",
            title = "Popular",
            items = popularItems,
        )
    }

    val activeCategories = detail.categories
        .filter { it.isActive }
        .sortedWith(compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id })

    for (category in activeCategories) {
        val categoryItems = sortedItems.filter { it.categoryId == category.id }
        if (categoryItems.isNotEmpty()) {
            sections += StoreMenuSection(
                id = "category_${category.id}",
                title = category.name,
                items = categoryItems,
            )
        }
    }

    return sections
}
