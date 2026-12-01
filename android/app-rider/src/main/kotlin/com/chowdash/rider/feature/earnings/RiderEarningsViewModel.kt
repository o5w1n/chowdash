package com.chowdash.rider.feature.earnings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.RiderCashLedgerEntry
import com.chowdash.core.model.RiderCashSummary
import com.chowdash.core.model.RiderEarningsSummary
import com.chowdash.core.model.RiderPayoutLedgerEntry
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.calculateRiderCashSummary
import com.chowdash.core.model.calculateRiderEarningsSummary
import com.chowdash.core.model.isCodLimitReached
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.RiderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val DEFAULT_EARNINGS_CASH_LIMIT_PESEWAS = 30_000

enum class RiderEarningsTab {
    PAYOUTS,
    CASH_ON_HAND,
}

data class RiderEarningsUiState(
    val selectedTab: RiderEarningsTab = RiderEarningsTab.PAYOUTS,
    val payoutEntries: List<RiderPayoutLedgerEntry> = emptyList(),
    val cashEntries: List<RiderCashLedgerEntry> = emptyList(),
    val earningsSummary: RiderEarningsSummary = RiderEarningsSummary(
        totalEarningsPesewas = 0,
        totalSettledPesewas = 0,
        totalAdjustmentsPesewas = 0,
        balanceOwedPesewas = 0,
    ),
    val cashSummary: RiderCashSummary = RiderCashSummary(
        totalCodCollectedPesewas = 0,
        totalRemittedPesewas = 0,
        totalAdjustmentsPesewas = 0,
        netCashOnHandPesewas = 0,
    ),
    val completedDeliveriesCount: Int = 0,
    val riderProfile: RiderProfile? = null,
    val cashOnHandPesewas: Int = 0,
    val riderCashLimitPesewas: Int = DEFAULT_EARNINGS_CASH_LIMIT_PESEWAS,
    val isCodLimitReached: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

class RiderEarningsViewModel(
    private val riderRepository: RiderRepository,
    private val catalogRepository: CatalogRepository,
    private val onRiderProfileUpdated: (RiderProfile) -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(RiderEarningsUiState())
    val uiState: StateFlow<RiderEarningsUiState> = _uiState.asStateFlow()

    init {
        loadData(isInitialLoad = true, silent = false)
    }

    fun selectTab(tab: RiderEarningsTab) {
        if (_uiState.value.selectedTab == tab) return
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refresh(silent: Boolean = false) {
        val current = _uiState.value
        if (silent && current.isLoading) return
        if (!silent && current.isRefreshing) return
        loadData(isInitialLoad = false, silent = silent)
    }

    private fun loadData(isInitialLoad: Boolean, silent: Boolean) {
        _uiState.update {
            it.copy(
                isLoading = isInitialLoad,
                isRefreshing = !isInitialLoad && !silent,
                errorMessage = if (silent) it.errorMessage else null,
            )
        }

        viewModelScope.launch {
            coroutineScope {
                val payoutDeferred = async { riderRepository.getRiderPayoutLedger() }
                val cashDeferred = async { riderRepository.getRiderCashLedger() }
                val completedDeferred = async { riderRepository.getCompletedDeliveries() }
                val profileDeferred = async { riderRepository.getOwnRiderProfile() }
                val settingsDeferred = async { catalogRepository.getPlatformSettings() }

                val payoutResult = payoutDeferred.await()
                val cashResult = cashDeferred.await()
                val completedResult = completedDeferred.await()
                val profileResult = profileDeferred.await()
                val settingsResult = settingsDeferred.await()

                val updatedProfile = profileResult.getOrNull()
                if (updatedProfile != null) {
                    onRiderProfileUpdated(updatedProfile)
                }

                val current = _uiState.value
                val payoutEntries = payoutResult.getOrNull() ?: current.payoutEntries
                val cashEntries = cashResult.getOrNull() ?: current.cashEntries
                val earningsSummary = calculateRiderEarningsSummary(payoutEntries)
                val cashSummary = calculateRiderCashSummary(cashEntries)
                val completedCount = completedResult.getOrNull()?.size ?: current.completedDeliveriesCount
                val resolvedProfile = if (profileResult.isSuccess) updatedProfile else current.riderProfile
                val cashLimitPesewas = settingsResult.getOrNull()?.riderCashLimitPesewas
                    ?: current.riderCashLimitPesewas
                val cashOnHandPesewas = resolvedProfile?.cashOnHandPesewas
                    ?: cashSummary.netCashOnHandPesewas
                val codLimitReached = isCodLimitReached(cashOnHandPesewas, cashLimitPesewas)

                val firstError = payoutResult.exceptionOrNull()
                    ?: cashResult.exceptionOrNull()
                    ?: completedResult.exceptionOrNull()
                    ?: profileResult.exceptionOrNull()

                _uiState.update {
                    it.copy(
                        payoutEntries = payoutEntries,
                        cashEntries = cashEntries,
                        earningsSummary = earningsSummary,
                        cashSummary = cashSummary,
                        completedDeliveriesCount = completedCount,
                        riderProfile = resolvedProfile,
                        cashOnHandPesewas = cashOnHandPesewas,
                        riderCashLimitPesewas = cashLimitPesewas,
                        isCodLimitReached = codLimitReached,
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = if (firstError != null && !silent) {
                            firstError.message ?: "Unable to load earnings data."
                        } else if (firstError == null) {
                            null
                        } else {
                            it.errorMessage
                        },
                    )
                }
            }
        }
    }
}
