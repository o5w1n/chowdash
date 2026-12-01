package com.chowdash.vendor.feature.earnings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.VendorEarningsSummary
import com.chowdash.core.model.VendorPayoutLedgerEntry
import com.chowdash.core.model.calculateVendorEarningsSummary
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VendorEarningsUiState(
    val vendorId: Long,
    val storeName: String,
    val entries: List<VendorPayoutLedgerEntry> = emptyList(),
    val summary: VendorEarningsSummary = VendorEarningsSummary(
        totalEarningsPesewas = 0,
        totalSettledPesewas = 0,
        totalAdjustmentsPesewas = 0,
        balanceOwedPesewas = 0,
    ),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEmpty: Boolean
        get() = !isLoading && errorMessage == null && entries.isEmpty()
}

class VendorEarningsViewModel(
    private val vendorId: Long,
    storeName: String,
    private val vendorRepository: VendorRepository,
) : ViewModel() {

    private var hasLoadedOnce = false

    private val _uiState = MutableStateFlow(
        VendorEarningsUiState(
            vendorId = vendorId,
            storeName = storeName,
        ),
    )
    val uiState: StateFlow<VendorEarningsUiState> = _uiState.asStateFlow()

    init {
        loadLedger(isRefresh = false)
    }

    fun updateStoreName(storeName: String) {
        _uiState.update { state ->
            if (state.storeName == storeName) state else state.copy(storeName = storeName)
        }
    }

    fun refresh() {
        loadLedger(isRefresh = hasLoadedOnce)
    }

    fun retry() {
        loadLedger(isRefresh = false)
    }

    private fun loadLedger(isRefresh: Boolean) {
        _uiState.update { state ->
            state.copy(
                isLoading = !isRefresh,
                isRefreshing = isRefresh,
                errorMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.getVendorPayoutLedger(vendorId).fold(
                onSuccess = { fetched ->
                    hasLoadedOnce = true
                    _uiState.update { state ->
                        state.copy(
                            entries = fetched,
                            summary = calculateVendorEarningsSummary(fetched),
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = error.message ?: "Unable to load earnings ledger. Please try again.",
                        )
                    }
                },
            )
        }
    }
}
