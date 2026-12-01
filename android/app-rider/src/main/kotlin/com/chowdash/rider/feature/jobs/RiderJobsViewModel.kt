package com.chowdash.rider.feature.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.Order
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.isClaimableOpenDelivery
import com.chowdash.core.model.isCodLimitReached
import com.chowdash.core.model.isRiderActiveStatus
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.RiderRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val DEFAULT_RIDER_CASH_LIMIT_PESEWAS = 30_000
internal const val RACE_CONDITION_CLAIMED_MESSAGE = "Another rider just claimed this delivery"

internal fun computeIsRestricted(
    riderProfile: RiderProfile,
    userProfile: UserProfile?,
): Boolean = userProfile == null ||
    !userProfile.isActive ||
    userProfile.role != "rider" ||
    !riderProfile.isApproved ||
    riderProfile.approvalStatus != ApprovalStatus.APPROVED

data class OpenJobCardModel(
    val order: Order,
    val vendorName: String,
    val pickupZoneName: String?,
    val pickupNotes: String?,
    val dropoffName: String,
    val dropoffLandmark: String?,
)

sealed interface RiderJobsEvent {
    data object NavigateToActiveDelivery : RiderJobsEvent
}

data class RiderJobsUiState(
    val riderProfile: RiderProfile,
    val userProfile: UserProfile?,
    val isOnline: Boolean = riderProfile.isOnline,
    val isRestricted: Boolean = computeIsRestricted(riderProfile, userProfile),
    val cashOnHandPesewas: Int = riderProfile.cashOnHandPesewas,
    val riderCashLimitPesewas: Int = DEFAULT_RIDER_CASH_LIMIT_PESEWAS,
    val isCodBlocked: Boolean = isCodLimitReached(
        riderProfile.cashOnHandPesewas,
        DEFAULT_RIDER_CASH_LIMIT_PESEWAS,
    ),
    val activeOrder: Order? = null,
    val openJobs: List<OpenJobCardModel> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isTogglingOnline: Boolean = false,
    val claimingOrderId: Long? = null,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
) {
    fun canClaimJob(order: Order): Boolean {
        if (isRestricted || activeOrder != null || claimingOrderId != null) {
            return false
        }
        if (order.paymentMethod == PaymentMethod.COD && isCodBlocked) {
            return false
        }
        return true
    }
}

class RiderJobsViewModel(
    initialRiderProfile: RiderProfile,
    initialUserProfile: UserProfile?,
    private val riderRepository: RiderRepository,
    private val catalogRepository: CatalogRepository,
    private val onRiderProfileUpdated: (RiderProfile) -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RiderJobsUiState(
            riderProfile = initialRiderProfile,
            userProfile = initialUserProfile,
        ),
    )
    val uiState: StateFlow<RiderJobsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<RiderJobsEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<RiderJobsEvent> = _events.asSharedFlow()

    private var vendorsById: Map<Long, VendorSummary> = emptyMap()
    private var locationsById: Map<Long, CampusLocation> = emptyMap()
    private var rawOpenOrders: List<Order> = emptyList()

    init {
        loadData(isInitialLoad = true, silent = false, refreshProfile = false)
        observeRealtimeOrders()
    }

    fun refresh(silent: Boolean = false) {
        if (_uiState.value.isRefreshing && !silent) return
        loadData(isInitialLoad = false, silent = silent, refreshProfile = true)
    }

    fun syncProfiles(
        riderProfile: RiderProfile,
        userProfile: UserProfile?,
    ) {
        val current = _uiState.value
        if (riderProfile == current.riderProfile && userProfile == current.userProfile) {
            return
        }
        val wasOnlineAndActive = current.isOnline && !current.isRestricted
        val nextRestricted = computeIsRestricted(riderProfile, userProfile)
        val nextOnline = riderProfile.isOnline
        val nextCodBlocked = isCodLimitReached(
            riderProfile.cashOnHandPesewas,
            current.riderCashLimitPesewas,
        )
        if (!nextOnline || nextRestricted) {
            rawOpenOrders = emptyList()
        }
        _uiState.update {
            it.copy(
                riderProfile = riderProfile,
                userProfile = userProfile,
                isOnline = nextOnline,
                isRestricted = nextRestricted,
                cashOnHandPesewas = riderProfile.cashOnHandPesewas,
                isCodBlocked = nextCodBlocked,
                openJobs = if (!nextOnline || nextRestricted) emptyList() else it.openJobs,
            )
        }
        if (!wasOnlineAndActive && nextOnline && !nextRestricted) {
            viewModelScope.launch {
                fetchOpenJobsOnly()
            }
        }
    }

    fun toggleOnline(targetOnline: Boolean) {
        val current = _uiState.value
        if (current.isRestricted || current.isTogglingOnline || current.isOnline == targetOnline) {
            return
        }

        val previousProfile = current.riderProfile
        val previousRawOpenOrders = rawOpenOrders
        if (!targetOnline) {
            rawOpenOrders = emptyList()
        }

        _uiState.update {
            it.copy(
                riderProfile = previousProfile.copy(isOnline = targetOnline),
                isOnline = targetOnline,
                isTogglingOnline = true,
                openJobs = if (!targetOnline) emptyList() else it.openJobs,
                errorMessage = null,
                actionMessage = null,
            )
        }

        viewModelScope.launch {
            riderRepository.setRiderOnline(targetOnline).fold(
                onSuccess = { updated ->
                    val nextRestricted = computeIsRestricted(updated, _uiState.value.userProfile)
                    val nextCodBlocked = isCodLimitReached(
                        updated.cashOnHandPesewas,
                        _uiState.value.riderCashLimitPesewas,
                    )
                    if (!updated.isOnline || nextRestricted) {
                        rawOpenOrders = emptyList()
                    }
                    _uiState.update {
                        it.copy(
                            riderProfile = updated,
                            isOnline = updated.isOnline,
                            isRestricted = nextRestricted,
                            cashOnHandPesewas = updated.cashOnHandPesewas,
                            isCodBlocked = nextCodBlocked,
                            isTogglingOnline = false,
                            openJobs = if (!updated.isOnline || nextRestricted) emptyList() else it.openJobs,
                        )
                    }
                    onRiderProfileUpdated(updated)
                    if (updated.isOnline && !nextRestricted) {
                        fetchOpenJobsOnly()
                    }
                },
                onFailure = { error ->
                    rawOpenOrders = previousRawOpenOrders
                    _uiState.update {
                        it.copy(
                            riderProfile = previousProfile,
                            isOnline = previousProfile.isOnline,
                            isTogglingOnline = false,
                            openJobs = hydrateOrders(previousRawOpenOrders),
                            errorMessage = error.message ?: "Unable to update online status.",
                        )
                    }
                },
            )
        }
    }

    fun claimJob(orderId: Long) {
        val current = _uiState.value
        if (current.isRestricted) {
            _uiState.update {
                it.copy(
                    actionMessage = "Account suspended or not active as a rider — contact ChowDash support",
                )
            }
            return
        }
        if (current.activeOrder != null) {
            _uiState.update {
                it.copy(
                    actionMessage = "Complete your active delivery before claiming another job.",
                )
            }
            return
        }
        if (current.claimingOrderId != null) return

        val targetOrder = rawOpenOrders.firstOrNull { it.id == orderId }
        if (targetOrder?.paymentMethod == PaymentMethod.COD && current.isCodBlocked) {
            _uiState.update {
                it.copy(
                    actionMessage = "COD cash limit reached — remit cash to admin before claiming COD jobs.",
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                claimingOrderId = orderId,
                errorMessage = null,
                actionMessage = null,
            )
        }

        viewModelScope.launch {
            riderRepository.claimDeliveryJob(orderId).fold(
                onSuccess = { claimedOrder ->
                    rawOpenOrders = rawOpenOrders.filterNot { it.id == orderId }
                    _uiState.update {
                        it.copy(
                            activeOrder = claimedOrder,
                            openJobs = hydrateOrders(rawOpenOrders),
                            claimingOrderId = null,
                        )
                    }
                    _events.tryEmit(RiderJobsEvent.NavigateToActiveDelivery)
                },
                onFailure = { error ->
                    val appError = (error as? AppErrorException)?.error
                    if (appError is AppError.Validation && appError.code == "22023") {
                        val message = formatValidationRaceMessage(appError.message)
                        _uiState.update {
                            it.copy(
                                claimingOrderId = null,
                                actionMessage = message,
                            )
                        }
                        refreshPoolAfterClaimFailure()
                    } else {
                        _uiState.update {
                            it.copy(
                                claimingOrderId = null,
                                actionMessage = error.message
                                    ?: "Unable to claim this delivery. Please try again.",
                            )
                        }
                    }
                },
            )
        }
    }

    fun dismissErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    private fun loadData(
        isInitialLoad: Boolean,
        silent: Boolean,
        refreshProfile: Boolean,
    ) {
        if (!silent) {
            _uiState.update {
                it.copy(
                    isLoading = isInitialLoad,
                    isRefreshing = !isInitialLoad,
                    errorMessage = null,
                )
            }
        }

        viewModelScope.launch {
            var latestRiderProfile = _uiState.value.riderProfile
            var firstError: String? = null

            if (refreshProfile) {
                riderRepository.getOwnRiderProfile().fold(
                    onSuccess = { fetched ->
                        if (fetched != null) {
                            val changed = fetched != latestRiderProfile
                            latestRiderProfile = fetched
                            if (changed) {
                                onRiderProfileUpdated(fetched)
                            }
                        }
                    },
                    onFailure = { error ->
                        if (firstError == null) {
                            firstError = error.message
                        }
                    },
                )
            }

            val shouldLoadCatalog = isInitialLoad || vendorsById.isEmpty() || locationsById.isEmpty() || !silent
            val vendorsDeferred = if (shouldLoadCatalog) {
                async { catalogRepository.getVendors() }
            } else {
                null
            }
            val locationsDeferred = if (shouldLoadCatalog) {
                async { catalogRepository.getCampusLocations() }
            } else {
                null
            }
            val settingsDeferred = async { catalogRepository.getPlatformSettings() }
            val activeOrderDeferred = async { riderRepository.getActiveAssignedOrder() }

            val isRestricted = computeIsRestricted(latestRiderProfile, _uiState.value.userProfile)
            val shouldFetchOpenJobs = latestRiderProfile.isOnline && !isRestricted
            val openJobsDeferred = if (shouldFetchOpenJobs) {
                async { riderRepository.getOpenDeliveryJobs() }
            } else {
                null
            }

            vendorsDeferred?.await()?.onSuccess { vendors ->
                vendorsById = vendors.associateBy { it.id }
            }
            locationsDeferred?.await()?.onSuccess { locations ->
                locationsById = locations.associateBy { it.id }
            }

            var cashLimit = _uiState.value.riderCashLimitPesewas
            settingsDeferred.await().onSuccess { settings ->
                cashLimit = settings.riderCashLimitPesewas
            }

            var activeOrder = _uiState.value.activeOrder
            activeOrderDeferred.await().fold(
                onSuccess = { order -> activeOrder = order },
                onFailure = { error ->
                    if (firstError == null) {
                        firstError = error.message
                    }
                },
            )

            if (shouldFetchOpenJobs) {
                openJobsDeferred?.await()?.fold(
                    onSuccess = { orders ->
                        rawOpenOrders = orders.filter { it.isClaimableOpenDelivery() }
                    },
                    onFailure = { error ->
                        if (firstError == null) {
                            firstError = error.message
                        }
                    },
                )
            } else {
                rawOpenOrders = emptyList()
            }

            val codBlocked = isCodLimitReached(latestRiderProfile.cashOnHandPesewas, cashLimit)
            _uiState.update { current ->
                current.copy(
                    riderProfile = latestRiderProfile,
                    isOnline = latestRiderProfile.isOnline,
                    isRestricted = isRestricted,
                    cashOnHandPesewas = latestRiderProfile.cashOnHandPesewas,
                    riderCashLimitPesewas = cashLimit,
                    isCodBlocked = codBlocked,
                    activeOrder = activeOrder,
                    openJobs = hydrateOrders(rawOpenOrders),
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = if (silent) current.errorMessage else firstError,
                )
            }
        }
    }

    private suspend fun fetchOpenJobsOnly() {
        riderRepository.getOpenDeliveryJobs().fold(
            onSuccess = { orders ->
                rawOpenOrders = orders.filter { it.isClaimableOpenDelivery() }
                _uiState.update {
                    it.copy(
                        openJobs = hydrateOrders(rawOpenOrders),
                        errorMessage = null,
                    )
                }
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(errorMessage = error.message ?: "Unable to load open deliveries.")
                }
            },
        )
    }

    private suspend fun refreshPoolAfterClaimFailure() {
        val current = _uiState.value
        val activeDeferred = viewModelScope.async { riderRepository.getActiveAssignedOrder() }
        val openDeferred = if (current.isOnline && !current.isRestricted) {
            viewModelScope.async { riderRepository.getOpenDeliveryJobs() }
        } else {
            null
        }
        val profileDeferred = viewModelScope.async { riderRepository.getOwnRiderProfile() }

        val refreshedActive = activeDeferred.await().getOrNull()
        val refreshedOpen = openDeferred?.await()?.getOrNull()
        val refreshedProfile = profileDeferred.await().getOrNull()

        if (refreshedOpen != null) {
            rawOpenOrders = refreshedOpen.filter { it.isClaimableOpenDelivery() }
        }

        if (refreshedProfile != null && refreshedProfile != current.riderProfile) {
            onRiderProfileUpdated(refreshedProfile)
        }

        _uiState.update { state ->
            val profile = refreshedProfile ?: state.riderProfile
            state.copy(
                riderProfile = profile,
                isOnline = profile.isOnline,
                cashOnHandPesewas = profile.cashOnHandPesewas,
                isCodBlocked = isCodLimitReached(
                    profile.cashOnHandPesewas,
                    state.riderCashLimitPesewas,
                ),
                activeOrder = refreshedActive ?: state.activeOrder,
                openJobs = hydrateOrders(rawOpenOrders),
            )
        }
    }

    private fun observeRealtimeOrders() {
        viewModelScope.launch {
            riderRepository.observeRiderOrders()
                .catch { /* Rely on ON_RESUME, pull-to-refresh, and periodic reconciliation. */ }
                .collect { order ->
                    applyRealtimeOrderEvent(order)
                }
        }
    }

    private fun applyRealtimeOrderEvent(order: Order) {
        val current = _uiState.value
        val riderUid = current.riderProfile.userId

        if (order.riderId == riderUid) {
            rawOpenOrders = rawOpenOrders.filterNot { it.id == order.id }
            val nextActive = when {
                order.status.isRiderActiveStatus() -> order
                current.activeOrder?.id == order.id -> null
                else -> current.activeOrder
            }
            _uiState.update {
                it.copy(
                    activeOrder = nextActive,
                    openJobs = hydrateOrders(rawOpenOrders),
                )
            }
            return
        }

        if (order.isClaimableOpenDelivery()) {
            if (current.isOnline && !current.isRestricted) {
                val updatedList = rawOpenOrders
                    .filterNot { it.id == order.id }
                    .plus(order)
                    .sortedWith(openOrderComparator)
                rawOpenOrders = updatedList
                _uiState.update { it.copy(openJobs = hydrateOrders(rawOpenOrders)) }
            }
            return
        }

        val hadInPool = rawOpenOrders.any { it.id == order.id }
        val wasActive = current.activeOrder?.id == order.id
        if (hadInPool || wasActive) {
            rawOpenOrders = rawOpenOrders.filterNot { it.id == order.id }
            _uiState.update {
                it.copy(
                    activeOrder = if (wasActive) null else it.activeOrder,
                    openJobs = hydrateOrders(rawOpenOrders),
                )
            }
        }
    }

    private fun hydrateOrders(orders: List<Order>): List<OpenJobCardModel> =
        orders.map { order ->
            val vendor = vendorsById[order.vendorId]
            val pickupZoneName = vendor?.campusLocationId?.let { locationsById[it]?.name }
            val dropoffLocation = order.campusLocationId?.let { locationsById[it] }
            OpenJobCardModel(
                order = order,
                vendorName = vendor?.name ?: "Vendor #${order.vendorId}",
                pickupZoneName = pickupZoneName,
                pickupNotes = vendor?.addressNotes?.takeIf { it.isNotBlank() },
                dropoffName = dropoffLocation?.name
                    ?: order.deliveryLocationName?.takeIf { it.isNotBlank() }
                    ?: "Campus Drop-off",
                dropoffLandmark = dropoffLocation?.landmarkNotes?.takeIf { it.isNotBlank() }
                    ?: order.deliveryNotes?.takeIf { it.isNotBlank() },
            )
        }

    private fun formatValidationRaceMessage(rawMessage: String): String {
        val mentionsCashOrActive = rawMessage.contains("cash", ignoreCase = true) ||
            rawMessage.contains("limit", ignoreCase = true) ||
            rawMessage.contains("active", ignoreCase = true)
        return if (mentionsCashOrActive && rawMessage.isNotBlank()) {
            rawMessage
        } else {
            RACE_CONDITION_CLAIMED_MESSAGE
        }
    }

    private companion object {
        val openOrderComparator = compareBy<Order>(
            { it.readyAt == null },
            { it.readyAt ?: "" },
            { it.createdAt },
            { it.id },
        )
    }
}
