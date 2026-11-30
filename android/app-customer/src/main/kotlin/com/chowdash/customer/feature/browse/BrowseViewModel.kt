package com.chowdash.customer.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import com.chowdash.customer.feature.home.extractCategoryChips
import com.chowdash.customer.feature.home.resolveSelectedLocation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BrowseVendorItem(
    val vendor: VendorSummary,
    val matchingDishNames: List<String> = emptyList(),
    val deliveryFeePesewas: Int = 0,
    val deliveryFeeLabel: String = "Free",
)

data class BrowseUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val categories: List<String> = listOf("All"),
    val selectedCategory: String = "All",
    val openNowOnly: Boolean = false,
    val lowestFeeFirst: Boolean = false,
    val fulfillmentMode: FulfillmentMode = FulfillmentMode.DELIVERY,
    val results: List<BrowseVendorItem> = emptyList(),
)

class BrowseViewModel(
    private val catalogRepository: CatalogRepository,
    private val preferencesStore: CustomerPreferencesStore,
    initialCategory: String? = null,
) : ViewModel() {

    private data class Snapshot(
        val isCatalogLoading: Boolean = true,
        val errorMessage: String? = null,
        val vendors: List<VendorSummary> = emptyList(),
        val menuItems: List<MenuItem> = emptyList(),
        val zones: List<DeliveryZone> = emptyList(),
        val locations: List<CampusLocation> = emptyList(),
        val preferences: CustomerLocalPreferences = CustomerLocalPreferences(),
        val searchQuery: String = "",
        val selectedCategory: String = "All",
        val openNowOnly: Boolean = false,
        val lowestFeeFirst: Boolean = false,
    )

    private var snapshot = Snapshot(
        selectedCategory = initialCategory?.trim()?.takeIf { it.isNotEmpty() } ?: "All",
    )

    private val _uiState = MutableStateFlow(
        BrowseUiState(selectedCategory = snapshot.selectedCategory),
    )
    val uiState: StateFlow<BrowseUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                snapshot = snapshot.copy(preferences = prefs)
                publishUiState()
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
        }
    }

    fun onSearchQueryChange(query: String) {
        snapshot = snapshot.copy(searchQuery = query)
        publishUiState()
    }

    fun selectCategory(category: String) {
        snapshot = snapshot.copy(selectedCategory = category)
        publishUiState()
    }

    fun toggleOpenNow() {
        snapshot = snapshot.copy(openNowOnly = !snapshot.openNowOnly)
        publishUiState()
    }

    fun toggleLowestFee() {
        snapshot = snapshot.copy(lowestFeeFirst = !snapshot.lowestFeeFirst)
        publishUiState()
    }

    private suspend fun loadCatalog() {
        val bundle = coroutineScope {
            val vendorsDeferred = async { catalogRepository.getVendors() }
            val itemsDeferred = async { catalogRepository.getAllMenuItems() }
            val zonesDeferred = async { catalogRepository.getDeliveryZones() }
            val locationsDeferred = async { catalogRepository.getCampusLocations() }
            BrowseLoadBundle(
                vendors = vendorsDeferred.await(),
                menuItems = itemsDeferred.await(),
                zones = zonesDeferred.await(),
                locations = locationsDeferred.await(),
            )
        }

        val firstError = bundle.vendors.exceptionOrNull()
            ?: bundle.menuItems.exceptionOrNull()
            ?: bundle.zones.exceptionOrNull()
            ?: bundle.locations.exceptionOrNull()

        snapshot = snapshot.copy(
            isCatalogLoading = false,
            errorMessage = firstError?.message,
            vendors = bundle.vendors.getOrNull() ?: snapshot.vendors,
            menuItems = bundle.menuItems.getOrNull() ?: snapshot.menuItems,
            zones = bundle.zones.getOrNull() ?: snapshot.zones,
            locations = bundle.locations.getOrNull() ?: snapshot.locations,
        )
        publishUiState()
    }

    private fun publishUiState() {
        val activeZones = snapshot.zones
            .filter { it.isActive }
            .sortedWith(compareBy<DeliveryZone> { it.sortOrder }.thenBy { it.id })
        val zonesById = activeZones.associateBy { it.id }

        val activeLocations = snapshot.locations
            .filter { it.isActive && it.zoneId in zonesById }
            .sortedWith(compareBy<CampusLocation> { it.sortOrder }.thenBy { it.name })
        val locationsById = activeLocations.associateBy { it.id }

        val selectedLocation = resolveSelectedLocation(
            activeLocations = activeLocations,
            activeZones = activeZones,
            preferredLocationId = snapshot.preferences.selectedLocationId,
            profileDefaultLocationId = null,
        )
        val fallbackDeliveryFee = selectedLocation?.let { zonesById[it.zoneId]?.deliveryFeePesewas } ?: 0

        val activeVendors = snapshot.vendors.filter { it.isActive }
        val baseCategories = extractCategoryChips(activeVendors)
        val categories = if (
            snapshot.selectedCategory != "All" &&
            baseCategories.none { it.equals(snapshot.selectedCategory, ignoreCase = true) }
        ) {
            baseCategories + snapshot.selectedCategory
        } else {
            baseCategories
        }

        val normalizedCategory = categories.firstOrNull {
            it.equals(snapshot.selectedCategory, ignoreCase = true)
        } ?: "All"

        val itemsByVendorId = snapshot.menuItems.groupBy { it.vendorId }
        val query = snapshot.searchQuery.trim()
        val fulfillmentMode = snapshot.preferences.fulfillmentMode

        val filteredResults = activeVendors.mapNotNull { vendor ->
            if (normalizedCategory != "All" &&
                vendor.categoryTags.none { it.equals(normalizedCategory, ignoreCase = true) }
            ) {
                return@mapNotNull null
            }
            if (snapshot.openNowOnly && !vendor.isOpen) {
                return@mapNotNull null
            }

            val vendorItems = itemsByVendorId[vendor.id].orEmpty()
            val matchingDishes = if (query.isEmpty()) {
                emptyList()
            } else {
                vendorItems
                    .filter { it.name.contains(query, ignoreCase = true) }
                    .map { it.name }
            }

            if (query.isNotEmpty()) {
                val matchesName = vendor.name.contains(query, ignoreCase = true)
                val matchesTag = vendor.categoryTags.any { it.contains(query, ignoreCase = true) }
                if (!matchesName && !matchesTag && matchingDishes.isEmpty()) {
                    return@mapNotNull null
                }
            }

            val vendorZoneFee = vendor.campusLocationId
                ?.let { locationsById[it] }
                ?.let { zonesById[it.zoneId]?.deliveryFeePesewas }
            val feePesewas = when (fulfillmentMode) {
                FulfillmentMode.PICKUP -> 0
                FulfillmentMode.DELIVERY -> vendorZoneFee ?: fallbackDeliveryFee
            }
            val feeLabel = if (fulfillmentMode == FulfillmentMode.PICKUP || feePesewas == 0) {
                "Free"
            } else {
                formatPesewas(feePesewas)
            }

            BrowseVendorItem(
                vendor = vendor,
                matchingDishNames = matchingDishes,
                deliveryFeePesewas = feePesewas,
                deliveryFeeLabel = feeLabel,
            )
        }

        val sortedResults = if (snapshot.lowestFeeFirst) {
            filteredResults.sortedWith(
                compareBy<BrowseVendorItem> { it.deliveryFeePesewas }
                    .thenByDescending { it.vendor.ratingAvg }
                    .thenByDescending { it.vendor.isOpen }
                    .thenBy { it.vendor.name },
            )
        } else {
            filteredResults.sortedWith(
                compareByDescending<BrowseVendorItem> { it.vendor.isFeatured }
                    .thenByDescending { it.vendor.isOpen }
                    .thenByDescending { it.vendor.ratingAvg }
                    .thenBy { it.vendor.name },
            )
        }

        _uiState.value = BrowseUiState(
            isLoading = snapshot.isCatalogLoading && activeVendors.isEmpty(),
            errorMessage = snapshot.errorMessage,
            searchQuery = snapshot.searchQuery,
            categories = categories,
            selectedCategory = normalizedCategory,
            openNowOnly = snapshot.openNowOnly,
            lowestFeeFirst = snapshot.lowestFeeFirst,
            fulfillmentMode = fulfillmentMode,
            results = sortedResults,
        )
    }

    private data class BrowseLoadBundle(
        val vendors: Result<List<VendorSummary>>,
        val menuItems: Result<List<MenuItem>>,
        val zones: Result<List<DeliveryZone>>,
        val locations: Result<List<CampusLocation>>,
    )
}
