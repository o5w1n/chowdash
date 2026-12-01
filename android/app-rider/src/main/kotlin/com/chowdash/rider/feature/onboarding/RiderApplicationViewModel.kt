package com.chowdash.rider.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.VehicleType
import com.chowdash.core.supabase.ApplyAsRiderRequest
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.RiderRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RiderApplicationUiState(
    val isLoadingInitial: Boolean = true,
    val vehicleType: VehicleType = VehicleType.MOTORBIKE,
    val plateNumber: String = "",
    val phone: String = "",
    val phoneError: String? = null,
    val generalError: String? = null,
    val previousRejectionReason: String? = null,
    val isSubmitting: Boolean = false,
    val isSigningOut: Boolean = false,
    val isReapplication: Boolean = false,
)

sealed interface RiderApplicationEvent {
    data object NavigateToGate : RiderApplicationEvent
}

class RiderApplicationViewModel(
    private val authRepository: AuthRepository,
    private val riderRepository: RiderRepository,
    private val prefillExisting: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RiderApplicationUiState())
    val uiState: StateFlow<RiderApplicationUiState> = _uiState.asStateFlow()

    private val _events = Channel<RiderApplicationEvent>(Channel.BUFFERED)
    val events: Flow<RiderApplicationEvent> = _events.receiveAsFlow()

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val profilePhone = authRepository.getProfile().getOrNull()?.phone.orEmpty()
            val existingProfile = if (prefillExisting) {
                riderRepository.getOwnRiderProfile().getOrNull()
            } else {
                null
            }

            _uiState.update { current ->
                if (existingProfile != null) {
                    current.copy(
                        isLoadingInitial = false,
                        vehicleType = existingProfile.vehicleType,
                        plateNumber = existingProfile.plateNumber.orEmpty(),
                        phone = current.phone.ifBlank { profilePhone },
                        previousRejectionReason = existingProfile.rejectionReason?.takeIf { it.isNotBlank() },
                        isReapplication = true,
                    )
                } else {
                    current.copy(
                        isLoadingInitial = false,
                        phone = current.phone.ifBlank { profilePhone },
                        isReapplication = prefillExisting,
                    )
                }
            }
        }
    }

    fun onVehicleTypeSelected(vehicleType: VehicleType) {
        _uiState.update {
            it.copy(
                vehicleType = vehicleType,
                generalError = null,
            )
        }
    }

    fun onPlateNumberChange(value: String) {
        _uiState.update {
            it.copy(
                plateNumber = value,
                generalError = null,
            )
        }
    }

    fun onPhoneChange(value: String) {
        _uiState.update {
            it.copy(
                phone = value,
                phoneError = null,
                generalError = null,
            )
        }
    }

    fun submit() {
        val snapshot = _uiState.value
        if (snapshot.isSubmitting) return

        val cleanPhone = snapshot.phone.trim()
        if (cleanPhone.isEmpty()) {
            _uiState.update {
                it.copy(
                    phoneError = "Contact phone number is required.",
                    generalError = null,
                )
            }
            return
        }

        val request = ApplyAsRiderRequest(
            vehicleType = snapshot.vehicleType,
            plateNumber = snapshot.plateNumber.trim().ifBlank { null },
            phone = cleanPhone,
        )

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    phoneError = null,
                    generalError = null,
                )
            }

            riderRepository.applyAsRider(request).fold(
                onSuccess = {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(RiderApplicationEvent.NavigateToGate)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            generalError = error.message
                                ?: "Unable to submit application. Please try again.",
                        )
                    }
                },
            )
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningOut = true, generalError = null) }
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.update { it.copy(isSigningOut = false) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSigningOut = false,
                            generalError = error.message
                                ?: "Unable to sign out. Please try again.",
                        )
                    }
                },
            )
        }
    }
}
