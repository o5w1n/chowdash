package com.chowdash.vendor.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.resolvePrimaryManagedVendor
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface VendorGateUiState {
    data object Loading : VendorGateUiState
    data object SignedOut : VendorGateUiState
    data object NoStore : VendorGateUiState

    data class Pending(
        val vendor: ManagedVendor,
        val campusLocationName: String? = null,
        val isRefreshing: Boolean = false,
        val errorMessage: String? = null,
    ) : VendorGateUiState

    data class Rejected(
        val vendor: ManagedVendor,
        val isRefreshing: Boolean = false,
        val errorMessage: String? = null,
    ) : VendorGateUiState

    data class Approved(
        val vendor: ManagedVendor,
        val isSuspended: Boolean = !vendor.isActive,
    ) : VendorGateUiState

    data class Error(
        val message: String,
    ) : VendorGateUiState
}

class VendorGateViewModel(
    private val authRepository: AuthRepository,
    private val vendorRepository: VendorRepository,
    private val catalogRepository: CatalogRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow<VendorGateUiState>(VendorGateUiState.Loading)
    val uiState: StateFlow<VendorGateUiState> = _uiState.asStateFlow()

    init {
        resolveGate(isManualRefresh = false)
    }

    fun refresh() {
        val current = _uiState.value
        when (current) {
            is VendorGateUiState.Pending -> {
                if (current.isRefreshing) return
                _uiState.value = current.copy(isRefreshing = true, errorMessage = null)
            }
            is VendorGateUiState.Rejected -> {
                if (current.isRefreshing) return
                _uiState.value = current.copy(isRefreshing = true, errorMessage = null)
            }
            else -> {
                _uiState.value = VendorGateUiState.Loading
            }
        }
        resolveGate(isManualRefresh = true)
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.value = VendorGateUiState.SignedOut
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to sign out. Please try again."
                    when (val current = _uiState.value) {
                        is VendorGateUiState.Pending -> {
                            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                        }
                        is VendorGateUiState.Rejected -> {
                            _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                        }
                        else -> {
                            _uiState.value = VendorGateUiState.Error(message)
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
                _uiState.value = VendorGateUiState.SignedOut
                return@launch
            }

            vendorRepository.getManagedVendors().fold(
                onSuccess = { vendors ->
                    val primary = resolvePrimaryManagedVendor(vendors)
                    if (primary == null) {
                        _uiState.value = VendorGateUiState.NoStore
                    } else {
                        when (primary.approvalStatus) {
                            ApprovalStatus.PENDING -> {
                                val campusLocationName = resolveCampusLocationName(primary.campusLocationId)
                                _uiState.value = VendorGateUiState.Pending(
                                    vendor = primary,
                                    campusLocationName = campusLocationName,
                                )
                            }
                            ApprovalStatus.REJECTED -> {
                                _uiState.value = VendorGateUiState.Rejected(vendor = primary)
                            }
                            ApprovalStatus.APPROVED -> {
                                _uiState.value = VendorGateUiState.Approved(
                                    vendor = primary,
                                    isSuspended = !primary.isActive,
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to check store status. Please try again."
                    val current = _uiState.value
                    if (isManualRefresh && current is VendorGateUiState.Pending) {
                        _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                    } else if (isManualRefresh && current is VendorGateUiState.Rejected) {
                        _uiState.value = current.copy(isRefreshing = false, errorMessage = message)
                    } else {
                        _uiState.value = VendorGateUiState.Error(message)
                    }
                },
            )
        }
    }

    private suspend fun resolveCampusLocationName(campusLocationId: Long?): String? {
        if (campusLocationId == null || catalogRepository == null) return null
        return catalogRepository.getCampusLocations()
            .getOrNull()
            ?.firstOrNull { it.id == campusLocationId }
            ?.name
    }
}
