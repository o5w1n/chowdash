package com.chowdash.customer.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.customer.data.CustomerPreferencesStore
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUiState(
    val isLoading: Boolean = true,
    val isAuthenticated: Boolean = false,
    val profile: UserProfile? = null,
    val fullNameInput: String = "",
    val phoneInput: String = "",
    val selectedDefaultLocationId: Long? = null,
    val campusLocations: List<CampusLocation> = emptyList(),
    val favoriteVendors: List<VendorSummary> = emptyList(),
    val isSaving: Boolean = false,
    val isSigningOut: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

class AccountViewModel(
    private val authRepository: AuthRepository,
    private val catalogRepository: CatalogRepository,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.sessionStatus.collectLatest { status ->
                when (status) {
                    AuthSessionState.INITIALIZING -> {
                        _uiState.update { it.copy(isLoading = true) }
                    }
                    AuthSessionState.UNAUTHENTICATED -> {
                        _uiState.update {
                            AccountUiState(
                                isLoading = false,
                                isAuthenticated = false,
                            )
                        }
                    }
                    AuthSessionState.AUTHENTICATED -> {
                        loadAccountData()
                    }
                }
            }
        }
    }

    fun refresh() {
        if (!_uiState.value.isAuthenticated) return
        viewModelScope.launch {
            loadAccountData()
        }
    }

    fun onFullNameChange(value: String) {
        _uiState.update {
            it.copy(fullNameInput = value, errorMessage = null, statusMessage = null)
        }
    }

    fun onPhoneChange(value: String) {
        _uiState.update {
            it.copy(phoneInput = value, errorMessage = null, statusMessage = null)
        }
    }

    fun onDefaultLocationSelected(locationId: Long?) {
        _uiState.update {
            it.copy(
                selectedDefaultLocationId = locationId,
                errorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun saveProfile() {
        val snapshot = _uiState.value
        if (!snapshot.isAuthenticated || snapshot.isSaving) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSaving = true, errorMessage = null, statusMessage = null)
            }

            authRepository.updateProfile(
                fullName = snapshot.fullNameInput,
                phone = snapshot.phoneInput,
                defaultLocationId = snapshot.selectedDefaultLocationId,
            ).fold(
                onSuccess = { updated ->
                    if (updated.defaultLocationId != null) {
                        preferencesStore.setSelectedLocationId(updated.defaultLocationId)
                    }
                    _uiState.update {
                        it.copy(
                            profile = updated,
                            fullNameInput = updated.fullName.orEmpty(),
                            phoneInput = updated.phone.orEmpty(),
                            selectedDefaultLocationId = updated.defaultLocationId,
                            isSaving = false,
                            errorMessage = null,
                            statusMessage = "Profile saved",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Could not save profile.",
                            statusMessage = null,
                        )
                    }
                },
            )
        }
    }

    fun removeFavorite(vendorId: Long) {
        viewModelScope.launch {
            catalogRepository.setFavorite(vendorId = vendorId, isFavorite = false).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            favoriteVendors = state.favoriteVendors.filterNot { it.id == vendorId },
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Could not remove favorite.")
                    }
                },
            )
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningOut = true, errorMessage = null) }
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.update { it.copy(isSigningOut = false) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSigningOut = false,
                            errorMessage = error.message ?: "Could not sign out.",
                        )
                    }
                },
            )
        }
    }

    private suspend fun loadAccountData() {
        _uiState.update { it.copy(isLoading = true, isAuthenticated = true, errorMessage = null) }

        val (profileResult, locationsResult, vendorsResult, favoritesResult) = coroutineScope {
            val profileDeferred = async { authRepository.getProfile() }
            val locationsDeferred = async { catalogRepository.getCampusLocations() }
            val vendorsDeferred = async { catalogRepository.getVendors() }
            val favoritesDeferred = async { catalogRepository.getFavoriteVendorIds() }
            AccountLoadBundle(
                profile = profileDeferred.await(),
                locations = locationsDeferred.await(),
                vendors = vendorsDeferred.await(),
                favorites = favoritesDeferred.await(),
            )
        }

        val profile = profileResult.getOrNull()
        val locations = locationsResult.getOrDefault(emptyList())
        val vendors = vendorsResult.getOrDefault(emptyList())
        val favoriteIds = favoritesResult.getOrDefault(emptySet())
        val favoriteVendors = vendors.filter { it.id in favoriteIds }

        val firstError = profileResult.exceptionOrNull()
            ?: locationsResult.exceptionOrNull()
            ?: vendorsResult.exceptionOrNull()
            ?: favoritesResult.exceptionOrNull()

        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isAuthenticated = true,
                profile = profile,
                fullNameInput = profile?.fullName.orEmpty(),
                phoneInput = profile?.phone.orEmpty(),
                selectedDefaultLocationId = profile?.defaultLocationId,
                campusLocations = locations,
                favoriteVendors = favoriteVendors,
                errorMessage = firstError?.message,
            )
        }
    }

    private data class AccountLoadBundle(
        val profile: Result<UserProfile?>,
        val locations: Result<List<CampusLocation>>,
        val vendors: Result<List<VendorSummary>>,
        val favorites: Result<Set<Long>>,
    )
}
