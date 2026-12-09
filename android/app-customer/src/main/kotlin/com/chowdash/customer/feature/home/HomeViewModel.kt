package com.chowdash.customer.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.CartState
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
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

data class HomeUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val zones: List<DeliveryZone> = emptyList(),
    val locationsByZone: Map<DeliveryZone, List<CampusLocation>> = emptyMap(),
    val selectedLocation: CampusLocation? = null,
    val selectedZone: DeliveryZone? = null,
    val fulfillmentMode: FulfillmentMode = FulfillmentMode.DELIVERY,
    val displayedDeliveryFeePesewas: Int = 0,
    val displayedDeliveryFeeLabel: String = "Free",
    val categories: List<String> = listOf("All"),
    val selectedCategory: String = "All",
    val featuredVendors: List<VendorSummary> = emptyList(),
    val popularVendors: List<VendorSummary> = emptyList(),
    val favoriteVendorIds: Set<Long> = emptySet(),
    val cart: CartState = CartState(),
    val isLocationSheetOpen: Boolean = false,
)

sealed interface HomeEffect {
    data object RequireAuth : HomeEffect
    data class ShowMessage(val message: String) : HomeEffect
}

class HomeViewModel(
    private val catalogRepository: CatalogRepository,
    private val authRepository: AuthRepository,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private data class Snapshot(
        val isCatalogLoading: Boolean = true,
        val errorMessage: String? = null,
        val isAuthenticated: Boolean = false,
        val profile: UserProfile? = null,
        val zones: List<DeliveryZone> = emptyList(),
        val locations: List<CampusLocation> = emptyList(),
        val vendors: List<VendorSummary> = emptyList(),
        val favoriteVendorIds: Set<Long> = emptySet(),
        val preferences: CustomerLocalPreferences = CustomerLocalPreferences(),
        val selectedCategory: String = "All",
        val isLocationSheetOpen: Boolean = false,
    )

    private var snapshot = Snapshot()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects: Flow<HomeEffect> = _effects.receiveAsFlow()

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
            loadCatalog()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            snapshot = snapshot.copy(isCatalogLoading = true, errorMessage = null)
            publishUiState()
            loadCatalog()
            if (authRepository.currentUserId() != null) {
                loadUserContext()
            }
        }
    }

    fun openLocationSheet() {
        snapshot = snapshot.copy(isLocationSheetOpen = true)
        publishUiState()
    }

    fun dismissLocationSheet() {
        snapshot = snapshot.copy(isLocationSheetOpen = false)
        publishUiState()
    }

    fun selectLocation(location: CampusLocation) {
        snapshot = snapshot.copy(
            isLocationSheetOpen = false,
            preferences = snapshot.preferences.copy(selectedLocationId = location.id),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.setSelectedLocationId(location.id)
        }
    }

    fun setFulfillmentMode(mode: FulfillmentMode) {
        snapshot = snapshot.copy(
            preferences = snapshot.preferences.copy(fulfillmentMode = mode),
        )
        publishUiState()
        viewModelScope.launch {
            preferencesStore.setFulfillmentMode(mode)
        }
    }

    fun selectCategory(category: String) {
        snapshot = snapshot.copy(selectedCategory = category)
        publishUiState()
    }

    fun toggleFavorite(vendorId: Long) {
        viewModelScope.launch {
            if (authRepository.currentUserId() == null) {
                _effects.send(HomeEffect.RequireAuth)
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
                    HomeEffect.ShowMessage(error.message ?: "Could not update favorite."),
                )
            }
        }
    }

    private suspend fun loadCatalog() {
        val (zonesResult, locationsResult, vendorsResult) = coroutineScope {
            val zonesDeferred = async { catalogRepository.getDeliveryZones() }
            val locationsDeferred = async { catalogRepository.getCampusLocations() }
            val vendorsDeferred = async { catalogRepository.getVendors() }
            CatalogLoadBundle(
                zones = zonesDeferred.await(),
                locations = locationsDeferred.await(),
                vendors = vendorsDeferred.await(),
            )
        }

        val zones = zonesResult.getOrNull()
        val locations = locationsResult.getOrNull()
        val vendors = vendorsResult.getOrNull()
        val firstError = zonesResult.exceptionOrNull()
            ?: locationsResult.exceptionOrNull()
            ?: vendorsResult.exceptionOrNull()

        snapshot = snapshot.copy(
            isCatalogLoading = false,
            errorMessage = firstError?.message,
            zones = zones ?: snapshot.zones,
            locations = locations ?: snapshot.locations,
            vendors = vendors ?: snapshot.vendors,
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
        val activeZones = snapshot.zones
            .filter { it.isActive }
            .sortedWith(compareBy<DeliveryZone> { it.sortOrder }.thenBy { it.id })
        val activeZoneIds = activeZones.mapTo(hashSetOf()) { it.id }
        val activeLocations = snapshot.locations
            .filter { it.isActive && it.zoneId in activeZoneIds }
            .sortedWith(compareBy<CampusLocation> { it.sortOrder }.thenBy { it.name })

        val locationsByZone = linkedMapOf<DeliveryZone, List<CampusLocation>>().apply {
            for (zone in activeZones) {
                val zoneLocations = activeLocations.filter { it.zoneId == zone.id }
                if (zoneLocations.isNotEmpty()) {
                    put(zone, zoneLocations)
                }
            }
        }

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
        val feePesewas = when (fulfillmentMode) {
            FulfillmentMode.PICKUP -> 0
            FulfillmentMode.DELIVERY -> selectedZone?.deliveryFeePesewas ?: 0
        }
        val feeLabel = if (fulfillmentMode == FulfillmentMode.PICKUP || feePesewas == 0) {
            "Free"
        } else {
            formatPesewas(feePesewas)
        }

        val activeVendors = snapshot.vendors.filter { it.isActive }
        val categories = extractCategoryChips(activeVendors)
        val selectedCategory = if (categories.any { it.equals(snapshot.selectedCategory, ignoreCase = true) }) {
            categories.first { it.equals(snapshot.selectedCategory, ignoreCase = true) }
        } else {
            "All"
        }

        val filteredVendors = if (selectedCategory == "All") {
            activeVendors
        } else {
            activeVendors.filter { vendor ->
                vendor.categoryTags.any { it.equals(selectedCategory, ignoreCase = true) }
            }
        }

        val featuredVendors = filteredVendors
            .filter { it.isFeatured }
            .sortedWith(
                compareByDescending<VendorSummary> { it.isOpen }
                    .thenByDescending { it.ratingAvg }
                    .thenBy { it.name },
            )

        // Kitchens already in Featured are left out of Popular to avoid showing
        // the same store twice on the home screen.
        val featuredIds = featuredVendors.mapTo(hashSetOf()) { it.id }
        val popularVendors = filteredVendors
            .filterNot { it.id in featuredIds }
            .sortedWith(
                compareByDescending<VendorSummary> { it.isOpen }
                    .thenByDescending { it.ratingAvg }
                    .thenByDescending { it.ratingCount }
                    .thenBy { it.name },
            )

        _uiState.value = HomeUiState(
            isLoading = snapshot.isCatalogLoading && activeVendors.isEmpty(),
            errorMessage = snapshot.errorMessage,
            isAuthenticated = snapshot.isAuthenticated,
            zones = activeZones,
            locationsByZone = locationsByZone,
            selectedLocation = selectedLocation,
            selectedZone = selectedZone,
            fulfillmentMode = fulfillmentMode,
            displayedDeliveryFeePesewas = feePesewas,
            displayedDeliveryFeeLabel = feeLabel,
            categories = categories,
            selectedCategory = selectedCategory,
            featuredVendors = featuredVendors,
            popularVendors = popularVendors,
            favoriteVendorIds = snapshot.favoriteVendorIds,
            cart = snapshot.preferences.cart,
            isLocationSheetOpen = snapshot.isLocationSheetOpen,
        )
    }

    private data class CatalogLoadBundle(
        val zones: Result<List<DeliveryZone>>,
        val locations: Result<List<CampusLocation>>,
        val vendors: Result<List<VendorSummary>>,
    )
}

internal fun resolveSelectedLocation(
    activeLocations: List<CampusLocation>,
    activeZones: List<DeliveryZone>,
    preferredLocationId: Long?,
    profileDefaultLocationId: Long?,
): CampusLocation? {
    if (activeLocations.isEmpty()) return null

    if (preferredLocationId != null) {
        activeLocations.firstOrNull { it.id == preferredLocationId }?.let { return it }
    }
    if (profileDefaultLocationId != null) {
        activeLocations.firstOrNull { it.id == profileDefaultLocationId }?.let { return it }
    }

    val onCampusZoneIds = activeZones
        .filter { it.code.equals("on_campus", ignoreCase = true) }
        .mapTo(hashSetOf()) { it.id }

    if (onCampusZoneIds.isNotEmpty()) {
        activeLocations.firstOrNull { it.zoneId in onCampusZoneIds }?.let { return it }
    }

    return activeLocations.first()
}

internal fun extractCategoryChips(vendors: List<VendorSummary>): List<String> {
    val tags = linkedSetOf<String>()
    for (vendor in vendors) {
        for (rawTag in vendor.categoryTags) {
            val trimmed = rawTag.trim()
            if (trimmed.isNotEmpty() && !trimmed.equals("All", ignoreCase = true)) {
                tags.add(trimmed)
            }
        }
    }
    return listOf("All") + tags.toList()
}
