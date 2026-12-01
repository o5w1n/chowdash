package com.chowdash.rider.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.RiderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RiderGateUiState {
    data object Loading : RiderGateUiState
    data object SignedOut : RiderGateUiState
    data object NoProfile : RiderGateUiState

    data class Pending(
        val riderProfile: RiderProfile,
        val isRefreshing: Boolean = false,
        val errorMessage: String? = null,
    ) : RiderGateUiState

    data class Rejected(
        val riderProfile: RiderProfile,
        val isRefreshing: Boolean = false,
        val errorMessage: String? = null,
    ) : RiderGateUiState

    data class Approved(
        val riderProfile: RiderProfile,
        val userProfile: UserProfile?,
        val isRestricted: Boolean,
    ) : RiderGateUiState

    data class Error(
        val message: String,
    ) : RiderGateUiState
}

class RiderGateViewModel(
    private val authRepository: AuthRepository,
    private val riderRepository: RiderRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<RiderGateUiState>(RiderGateUiState.Loading)
    val uiState: StateFlow<RiderGateUiState> = _uiState.asStateFlow()

    init {
        resolveGate(isManualRefresh = false)
    }

    fun refresh() {
        when (val current = _uiState.value) {
            is RiderGateUiState.Pending -> {
                if (current.isRefreshing) return
                _uiState.value = current.copy(isRefreshing = true, errorMessage = null)
            }
            is RiderGateUiState.Rejected -> {
                if (current.isRefreshing) return
                _uiState.value = current.copy(isRefreshing = true, errorMessage = null)
            }
            else -> {
                _uiState.value = RiderGateUiState.Loading
            }
        }
        resolveGate(isManualRefresh = true)
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.value = RiderGateUiState.SignedOut
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to sign out. Please try again."
                    when (val current = _uiState.value) {
                        is RiderGateUiState.Pending -> {
                            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                        }
                        is RiderGateUiState.Rejected -> {
                            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                        }
                        else -> {
                            _uiState.value = RiderGateUiState.Error(message)
                        }
                    }
                },
            )
        }
    }

    private fun resolveGate(isManualRefresh: Boolean) {
        viewModelScope.launch {
            val userId = authRepository.currentUserId()
            if (userId == null) {
                _uiState.value = RiderGateUiState.SignedOut
                return@launch
            }

            riderRepository.getOwnRiderProfile().fold(
                onSuccess = { riderProfile ->
                    if (riderProfile == null) {
                        _uiState.value = RiderGateUiState.NoProfile
                    } else {
                        when (riderProfile.approvalStatus) {
                            ApprovalStatus.PENDING -> {
                                _uiState.value = RiderGateUiState.Pending(riderProfile = riderProfile)
                            }
                            ApprovalStatus.REJECTED -> {
                                _uiState.value = RiderGateUiState.Rejected(riderProfile = riderProfile)
                            }
                            ApprovalStatus.APPROVED -> {
                                if (!riderProfile.isApproved) {
                                    _uiState.value = RiderGateUiState.Pending(riderProfile = riderProfile)
                                } else {
                                    authRepository.getProfile().fold(
                                        onSuccess = { userProfile ->
                                            val isRestricted = userProfile == null ||
                                                !userProfile.isActive ||
                                                userProfile.role != "rider"
                                            _uiState.value = RiderGateUiState.Approved(
                                                riderProfile = riderProfile,
                                                userProfile = userProfile,
                                                isRestricted = isRestricted,
                                            )
                                        },
                                        onFailure = { error ->
                                            handleResolutionError(error, isManualRefresh)
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                onFailure = { error ->
                    handleResolutionError(error, isManualRefresh)
                },
            )
        }
    }

    private fun handleResolutionError(
        error: Throwable,
        isManualRefresh: Boolean,
    ) {
        val message = error.message ?: "Unable to check rider status. Please try again."
        val current = _uiState.value
        if (isManualRefresh && current is RiderGateUiState.Pending) {
            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
        } else if (isManualRefresh && current is RiderGateUiState.Rejected) {
            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
        } else {
            _uiState.value = RiderGateUiState.Error(message)
        }
    }
}
