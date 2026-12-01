package com.chowdash.rider.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VehicleType
import com.chowdash.core.model.isCodLimitReached
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.RiderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val DEFAULT_PROFILE_CASH_LIMIT_PESEWAS = 30_000

internal fun computeProfileRestricted(
    riderProfile: RiderProfile,
    userProfile: UserProfile?,
): Boolean = userProfile == null ||
    !userProfile.isActive ||
    userProfile.role != "rider" ||
    !riderProfile.isApproved ||
    riderProfile.approvalStatus != ApprovalStatus.APPROVED

sealed interface RiderProfileEvent {
    data object SignedOut : RiderProfileEvent
}

data class RiderProfileUiState(
    val riderProfile: RiderProfile,
    val userProfile: UserProfile?,
    val email: String? = null,
    val isOnline: Boolean = riderProfile.isOnline,
    val isRestricted: Boolean = computeProfileRestricted(riderProfile, userProfile),
    val selectedVehicleType: VehicleType = riderProfile.vehicleType,
    val plateNumberInput: String = riderProfile.plateNumber.orEmpty(),
    val cashOnHandPesewas: Int = riderProfile.cashOnHandPesewas,
    val riderCashLimitPesewas: Int = DEFAULT_PROFILE_CASH_LIMIT_PESEWAS,
    val isCodLimitReached: Boolean = isCodLimitReached(
        riderProfile.cashOnHandPesewas,
        DEFAULT_PROFILE_CASH_LIMIT_PESEWAS,
    ),
    val isLoading: Boolean = true,
    val isTogglingOnline: Boolean = false,
    val isSavingVehicle: Boolean = false,
    val isSigningOut: Boolean = false,
    val saveSuccessMessage: String? = null,
    val errorMessage: String? = null,
) {
    val hasVehicleChanges: Boolean
        get() = selectedVehicleType != riderProfile.vehicleType ||
            plateNumberInput.trim().ifBlank { null } != riderProfile.plateNumber?.trim()?.ifBlank { null }
}

class RiderProfileViewModel(
    initialRiderProfile: RiderProfile,
    initialUserProfile: UserProfile?,
    private val riderRepository: RiderRepository,
    private val catalogRepository: CatalogRepository,
    private val authRepository: AuthRepository,
    private val onRiderProfileUpdated: (RiderProfile) -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RiderProfileUiState(
            riderProfile = initialRiderProfile,
            userProfile = initialUserProfile,
        ),
    )
    val uiState: StateFlow<RiderProfileUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<RiderProfileEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<RiderProfileEvent> = _events.asSharedFlow()

    init {
        loadProfileData()
    }

    fun loadProfileData() {
        viewModelScope.launch {
            coroutineScope {
                val emailDeferred = async { authRepository.currentUserEmail() }
                val userProfileDeferred = async { authRepository.getProfile() }
                val riderProfileDeferred = async { riderRepository.getOwnRiderProfile() }
                val settingsDeferred = async { catalogRepository.getPlatformSettings() }

                val email = emailDeferred.await()
                val userProfileResult = userProfileDeferred.await()
                val riderProfileResult = riderProfileDeferred.await()
                val settingsResult = settingsDeferred.await()

                val fetchedRiderProfile = riderProfileResult.getOrNull()
                if (fetchedRiderProfile != null) {
                    onRiderProfileUpdated(fetchedRiderProfile)
                }

                _uiState.update { current ->
                    val resolvedRider = fetchedRiderProfile ?: current.riderProfile
                    val resolvedUser = if (userProfileResult.isSuccess) {
                        userProfileResult.getOrNull() ?: current.userProfile
                    } else {
                        current.userProfile
                    }
                    val resolvedCashLimit = settingsResult.getOrNull()?.riderCashLimitPesewas
                        ?: current.riderCashLimitPesewas
                    val restricted = computeProfileRestricted(resolvedRider, resolvedUser)
                    val preserveEdits = !current.isLoading && current.hasVehicleChanges

                    current.copy(
                        riderProfile = resolvedRider,
                        userProfile = resolvedUser,
                        email = email ?: current.email,
                        isOnline = resolvedRider.isOnline,
                        isRestricted = restricted,
                        selectedVehicleType = if (preserveEdits) current.selectedVehicleType else resolvedRider.vehicleType,
                        plateNumberInput = if (preserveEdits) current.plateNumberInput else resolvedRider.plateNumber.orEmpty(),
                        cashOnHandPesewas = resolvedRider.cashOnHandPesewas,
                        riderCashLimitPesewas = resolvedCashLimit,
                        isCodLimitReached = isCodLimitReached(
                            resolvedRider.cashOnHandPesewas,
                            resolvedCashLimit,
                        ),
                        isLoading = false,
                    )
                }
            }
        }
    }

    fun syncProfiles(
        riderProfile: RiderProfile,
        userProfile: UserProfile?,
    ) {
        val current = _uiState.value
        if (riderProfile == current.riderProfile && userProfile == current.userProfile) {
            return
        }
        val restricted = computeProfileRestricted(riderProfile, userProfile)
        val preserveEdits = current.hasVehicleChanges
        _uiState.update {
            it.copy(
                riderProfile = riderProfile,
                userProfile = userProfile,
                isOnline = riderProfile.isOnline,
                isRestricted = restricted,
                selectedVehicleType = if (preserveEdits) it.selectedVehicleType else riderProfile.vehicleType,
                plateNumberInput = if (preserveEdits) it.plateNumberInput else riderProfile.plateNumber.orEmpty(),
                cashOnHandPesewas = riderProfile.cashOnHandPesewas,
                isCodLimitReached = isCodLimitReached(
                    riderProfile.cashOnHandPesewas,
                    it.riderCashLimitPesewas,
                ),
            )
        }
    }

    fun toggleOnline(isOnline: Boolean) {
        val current = _uiState.value
        if (current.isRestricted || current.isTogglingOnline || current.isOnline == isOnline) {
            return
        }

        val previousProfile = current.riderProfile
        _uiState.update {
            it.copy(
                riderProfile = previousProfile.copy(isOnline = isOnline),
                isOnline = isOnline,
                isTogglingOnline = true,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }

        viewModelScope.launch {
            riderRepository.setRiderOnline(isOnline).fold(
                onSuccess = { updated ->
                    _uiState.update {
                        it.copy(
                            riderProfile = updated,
                            isOnline = updated.isOnline,
                            isRestricted = computeProfileRestricted(updated, it.userProfile),
                            cashOnHandPesewas = updated.cashOnHandPesewas,
                            isCodLimitReached = isCodLimitReached(
                                updated.cashOnHandPesewas,
                                it.riderCashLimitPesewas,
                            ),
                            isTogglingOnline = false,
                        )
                    }
                    onRiderProfileUpdated(updated)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            riderProfile = previousProfile,
                            isOnline = previousProfile.isOnline,
                            isTogglingOnline = false,
                            errorMessage = error.message ?: "Unable to update online status.",
                        )
                    }
                },
            )
        }
    }

    fun onVehicleTypeSelected(vehicleType: VehicleType) {
        _uiState.update {
            it.copy(
                selectedVehicleType = vehicleType,
                saveSuccessMessage = null,
                errorMessage = null,
            )
        }
    }

    fun onPlateNumberChange(value: String) {
        _uiState.update {
            it.copy(
                plateNumberInput = value,
                saveSuccessMessage = null,
                errorMessage = null,
            )
        }
    }

    fun saveVehicle() {
        val current = _uiState.value
        if (current.isSavingVehicle) return

        val normalizedPlate = current.plateNumberInput.trim().ifBlank { null }
        _uiState.update {
            it.copy(
                isSavingVehicle = true,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }

        viewModelScope.launch {
            riderRepository.updateRiderVehicle(
                vehicleType = current.selectedVehicleType,
                plateNumber = normalizedPlate,
            ).fold(
                onSuccess = { updated ->
                    _uiState.update {
                        it.copy(
                            riderProfile = updated,
                            selectedVehicleType = updated.vehicleType,
                            plateNumberInput = updated.plateNumber.orEmpty(),
                            isSavingVehicle = false,
                            saveSuccessMessage = "Vehicle details updated.",
                            errorMessage = null,
                        )
                    }
                    onRiderProfileUpdated(updated)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingVehicle = false,
                            errorMessage = error.message ?: "Unable to save vehicle details.",
                        )
                    }
                },
            )
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        _uiState.update {
            it.copy(
                isSigningOut = true,
                errorMessage = null,
            )
        }

        viewModelScope.launch {
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.update { it.copy(isSigningOut = false) }
                    _events.emit(RiderProfileEvent.SignedOut)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSigningOut = false,
                            errorMessage = error.message ?: "Unable to sign out.",
                        )
                    }
                },
            )
        }
    }

    fun clearMessages() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }
    }
}
