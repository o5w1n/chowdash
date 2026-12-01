package com.chowdash.rider.feature.delivery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.isRiderActiveStatus
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.RiderRepository
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.rider.location.LocationTracker
import com.chowdash.rider.location.RiderCoordinate
import com.chowdash.rider.map.ACADEMIC_CITY_LAT
import com.chowdash.rider.map.ACADEMIC_CITY_LNG
import com.chowdash.rider.map.RiderMapPoint
import com.chowdash.rider.media.RiderImageCompressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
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
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

internal const val CANCELLATION_NOTICE_MESSAGE = "This order was cancelled or reassigned"
internal const val WRONG_PIN_MESSAGE =
    "Incorrect 4-digit customer PIN. Ask the customer to check their order screen and try again."
internal const val PIN_LOCKED_MESSAGE =
    "Delivery PIN is locked after too many failed attempts. Contact ChowDash Admin for manual override."
private const val LOCATION_SNAPSHOT_THROTTLE_MS = 5_000L

data class CompletedDeliverySummary(
    val orderId: Long,
    val orderCode: String,
    val earnedPayoutPesewas: Int,
    val codCollectedPesewas: Int?,
)

sealed interface ActiveDeliveryEvent {
    data class DialPhone(val phone: String) : ActiveDeliveryEvent
}

data class ActiveDeliveryUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val activeOrder: Order? = null,
    val orderItems: List<OrderItemWithOptions> = emptyList(),
    val vendorName: String? = null,
    val vendorAddressNotes: String? = null,
    val vendorCoordinate: RiderMapPoint? = null,
    val dropoffName: String? = null,
    val dropoffLandmark: String? = null,
    val dropoffCoordinate: RiderMapPoint? = null,
    val riderCoordinate: RiderCoordinate? = null,
    val isLocationStreaming: Boolean = false,
    val canChat: Boolean = false,
    val localPhotoUri: String? = null,
    val uploadedPhotoPath: String? = null,
    val isUploadingPhoto: Boolean = false,
    val pinInput: String = "",
    val pinError: String? = null,
    val isPinLocked: Boolean = false,
    val isActionInFlight: Boolean = false,
    val errorMessage: String? = null,
    val actionErrorMessage: String? = null,
    val cancellationNotice: String? = null,
    val completedSummary: CompletedDeliverySummary? = null,
) {
    val canUnclaim: Boolean
        get() = activeOrder?.status == OrderStatus.PREPARING ||
            activeOrder?.status == OrderStatus.READY_FOR_PICKUP

    val canMarkPickedUp: Boolean
        get() = activeOrder?.status == OrderStatus.READY_FOR_PICKUP

    val isPickedUp: Boolean
        get() = activeOrder?.status == OrderStatus.PICKED_UP

    val canConfirmDelivery: Boolean
        get() = isPickedUp &&
            !isPinLocked &&
            !isActionInFlight &&
            !isUploadingPhoto &&
            uploadedPhotoPath != null &&
            pinInput.length == 4 &&
            pinInput.all(Char::isDigit)
}

class ActiveDeliveryViewModel(
    private val riderRepository: RiderRepository,
    private val orderRepository: OrderRepository,
    private val catalogRepository: CatalogRepository,
    private val storageRepository: StorageRepository,
    private val imageCompressor: RiderImageCompressor,
    private val locationTracker: LocationTracker,
    private val onRiderProfileUpdated: (RiderProfile) -> Unit = {},
    private val clockMs: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ActiveDeliveryUiState())
    val uiState: StateFlow<ActiveDeliveryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ActiveDeliveryEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ActiveDeliveryEvent> = _events.asSharedFlow()

    private var vendorsById: Map<Long, VendorSummary> = emptyMap()
    private var locationsById: Map<Long, CampusLocation> = emptyMap()
    private var locationTrackingJob: Job? = null
    private var activeBroadcastOrderId: Long? = null
    private var lastSnapshotAtMs: Long? = null
    private var wasLocallyCleared: Boolean = false

    init {
        loadActiveDelivery(isInitialLoad = true, silent = false)
        observeRealtimeOrders()
    }

    fun refresh(silent: Boolean = false) {
        if (_uiState.value.isRefreshing && !silent) return
        loadActiveDelivery(isInitialLoad = false, silent = silent)
    }

    fun startLocationTracking() {
        if (locationTrackingJob?.isActive == true) return
        if (_uiState.value.activeOrder == null) return

        _uiState.update { it.copy(isLocationStreaming = true) }
        locationTrackingJob = viewModelScope.launch {
            locationTracker.observeLocation()
                .catch {
                    _uiState.update { it.copy(isLocationStreaming = false) }
                }
                .collect { coordinate ->
                    onLocationUpdate(coordinate)
                }
        }
    }

    fun stopLocationTracking() {
        locationTrackingJob?.cancel()
        locationTrackingJob = null
        _uiState.update { it.copy(isLocationStreaming = false) }
    }

    fun onLocationUpdate(coord: RiderCoordinate) {
        _uiState.update { it.copy(riderCoordinate = coord) }

        val order = _uiState.value.activeOrder ?: return
        activeBroadcastOrderId = order.id

        viewModelScope.launch {
            val event = RiderLocationEvent(
                lat = coord.lat,
                lng = coord.lng,
                heading = coord.heading,
                timestampMs = coord.timestampMs,
            )
            riderRepository.broadcastRiderLocation(order.id, event)

            val nowMs = clockMs()
            val previousSnapshot = lastSnapshotAtMs
            if (previousSnapshot == null || (nowMs - previousSnapshot) >= LOCATION_SNAPSHOT_THROTTLE_MS) {
                lastSnapshotAtMs = nowMs
                riderRepository.updateRiderLocationSnapshot(
                    lat = coord.lat,
                    lng = coord.lng,
                    lastLocationAtIso = Instant.ofEpochMilli(nowMs).toString(),
                )
            }
        }
    }

    fun simulateCampusStep() {
        val state = _uiState.value
        val target = state.dropoffCoordinate ?: RiderMapPoint(ACADEMIC_CITY_LAT, ACADEMIC_CITY_LNG)
        val start = state.riderCoordinate?.let { RiderMapPoint(it.lat, it.lng) }
            ?: state.vendorCoordinate
            ?: RiderMapPoint(ACADEMIC_CITY_LAT, ACADEMIC_CITY_LNG)

        val nextLat = start.lat + (target.lat - start.lat) * 0.25
        val nextLng = start.lng + (target.lng - start.lng) * 0.25
        onLocationUpdate(
            RiderCoordinate(
                lat = nextLat,
                lng = nextLng,
                heading = null,
                timestampMs = clockMs(),
            ),
        )
    }

    fun unclaimDelivery(reason: String? = null) {
        val current = _uiState.value
        val order = current.activeOrder ?: return
        if (!current.canUnclaim || current.isActionInFlight) return

        _uiState.update { it.copy(isActionInFlight = true, actionErrorMessage = null) }
        viewModelScope.launch {
            val normalizedReason = reason?.trim()?.takeIf { it.isNotEmpty() }
            riderRepository.unclaimDelivery(order.id, normalizedReason).fold(
                onSuccess = {
                    wasLocallyCleared = true
                    stopTrackingAndBroadcast(order.id)
                    _uiState.update {
                        ActiveDeliveryUiState(
                            isLoading = false,
                            isRefreshing = false,
                        )
                    }
                },
                onFailure = { error ->
                    handleActionFailure(error, "Unable to unclaim delivery. Please try again.")
                },
            )
        }
    }

    fun markPickedUp() {
        val current = _uiState.value
        val order = current.activeOrder ?: return
        if (!current.canMarkPickedUp || current.isActionInFlight) return

        _uiState.update { it.copy(isActionInFlight = true, actionErrorMessage = null) }
        viewModelScope.launch {
            riderRepository.markPickedUp(order.id).fold(
                onSuccess = { updatedOrder ->
                    _uiState.update {
                        it.copy(
                            activeOrder = updatedOrder,
                            canChat = updatedOrder.status.isChatWritable(),
                            isActionInFlight = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    handleActionFailure(error, "Unable to mark order as picked up.")
                },
            )
        }
    }

    fun callCustomer() {
        val order = _uiState.value.activeOrder ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(actionErrorMessage = null) }
            riderRepository.getActiveOrderContact(order.id).fold(
                onSuccess = { contact ->
                    val phone = contact.phone?.trim().orEmpty()
                    if (phone.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                actionErrorMessage = "Customer phone number is unavailable for this order.",
                            )
                        }
                    } else {
                        _events.tryEmit(ActiveDeliveryEvent.DialPhone(phone))
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            actionErrorMessage = error.message
                                ?: "Unable to retrieve customer contact.",
                        )
                    }
                },
            )
        }
    }

    fun uploadProofPhoto(uriString: String) {
        val current = _uiState.value
        val order = current.activeOrder
        if (order == null || order.status != OrderStatus.PICKED_UP) {
            _uiState.update {
                it.copy(
                    actionErrorMessage = "Mark the order as picked up before uploading proof of delivery.",
                )
            }
            return
        }
        if (current.isUploadingPhoto) return

        _uiState.update {
            it.copy(
                isUploadingPhoto = true,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            imageCompressor.compressUriToJpeg(uriString).fold(
                onSuccess = { jpegBytes ->
                    val fileName = "${UUID.randomUUID()}.jpg"
                    storageRepository.uploadDeliveryProof(
                        orderId = order.id,
                        fileName = fileName,
                        bytes = jpegBytes,
                    ).fold(
                        onSuccess = { storagePath ->
                            _uiState.update {
                                it.copy(
                                    isUploadingPhoto = false,
                                    localPhotoUri = uriString,
                                    uploadedPhotoPath = storagePath,
                                    actionErrorMessage = null,
                                )
                            }
                        },
                        onFailure = { uploadError ->
                            _uiState.update {
                                it.copy(
                                    isUploadingPhoto = false,
                                    actionErrorMessage = uploadError.message
                                        ?: "Failed to upload proof-of-delivery photo.",
                                )
                            }
                        },
                    )
                },
                onFailure = { compressError ->
                    _uiState.update {
                        it.copy(
                            isUploadingPhoto = false,
                            actionErrorMessage = compressError.message
                                ?: "Could not process selected photo.",
                        )
                    }
                },
            )
        }
    }

    fun onPinChange(rawValue: String) {
        if (_uiState.value.isPinLocked) return
        val filtered = rawValue.filter(Char::isDigit).take(4)
        _uiState.update {
            it.copy(
                pinInput = filtered,
                pinError = null,
            )
        }
    }

    fun confirmDelivery() {
        val current = _uiState.value
        val order = current.activeOrder ?: return
        if (order.status != OrderStatus.PICKED_UP || current.isActionInFlight || current.isPinLocked) {
            return
        }

        val photoPath = current.uploadedPhotoPath
        if (photoPath.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    actionErrorMessage = "Please capture or choose a proof-of-delivery photo first.",
                )
            }
            return
        }

        val pin = current.pinInput
        if (pin.length != 4 || !pin.all(Char::isDigit)) {
            _uiState.update {
                it.copy(pinError = "Enter the 4-digit customer PIN.")
            }
            return
        }

        _uiState.update {
            it.copy(
                isActionInFlight = true,
                pinError = null,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            riderRepository.confirmDeliveryWithProof(
                orderId = order.id,
                customerCode = pin,
                photoPath = photoPath,
            ).fold(
                onSuccess = { returnedOrder ->
                    if (returnedOrder.status == OrderStatus.DELIVERED) {
                        wasLocallyCleared = true
                        riderRepository.getOwnRiderProfile().onSuccess { updatedProfile ->
                            if (updatedProfile != null) {
                                onRiderProfileUpdated(updatedProfile)
                            }
                        }
                        stopTrackingAndBroadcast(order.id)
                        val summary = CompletedDeliverySummary(
                            orderId = returnedOrder.id,
                            orderCode = returnedOrder.orderCode,
                            earnedPayoutPesewas = returnedOrder.riderPayoutPesewas,
                            codCollectedPesewas = if (returnedOrder.paymentMethod == PaymentMethod.COD) {
                                returnedOrder.totalPesewas
                            } else {
                                null
                            },
                        )
                        _uiState.update {
                            ActiveDeliveryUiState(
                                isLoading = false,
                                isRefreshing = false,
                                completedSummary = summary,
                            )
                        }
                    } else {
                        // HTTP 200 with unchanged status (wrong PIN attempts 1-5)
                        _uiState.update {
                            it.copy(
                                activeOrder = returnedOrder,
                                isActionInFlight = false,
                                pinError = WRONG_PIN_MESSAGE,
                            )
                        }
                    }
                },
                onFailure = { error ->
                    val appError = (error as? AppErrorException)?.error
                    if (appError is AppError.Unauthorized && appError.code == "42501") {
                        if (appError.message.contains("locked", ignoreCase = true)) {
                            _uiState.update {
                                it.copy(
                                    isActionInFlight = false,
                                    isPinLocked = true,
                                    pinError = PIN_LOCKED_MESSAGE,
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isActionInFlight = false,
                                    isPinLocked = false,
                                    actionErrorMessage = appError.message,
                                )
                            }
                            loadActiveDelivery(isInitialLoad = false, silent = true)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isActionInFlight = false,
                                actionErrorMessage = error.message
                                    ?: "Unable to confirm delivery. Please try again.",
                            )
                        }
                        if (appError is AppError.Validation && appError.code == "22023") {
                            loadActiveDelivery(isInitialLoad = false, silent = true)
                        }
                    }
                },
            )
        }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionErrorMessage = null) }
    }

    fun onPhotoCaptureError(message: String) {
        _uiState.update { it.copy(actionErrorMessage = message) }
    }

    fun dismissCancellationNotice() {
        _uiState.update { it.copy(cancellationNotice = null) }
    }

    fun dismissCompletedSummary() {
        _uiState.update { it.copy(completedSummary = null) }
    }

    override fun onCleared() {
        val orderId = activeBroadcastOrderId ?: _uiState.value.activeOrder?.id
        locationTrackingJob?.cancel()
        locationTrackingJob = null
        if (orderId != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                withContext(NonCancellable) {
                    riderRepository.stopBroadcastingLocation(orderId)
                }
            }
        }
        super.onCleared()
    }

    private fun loadActiveDelivery(
        isInitialLoad: Boolean,
        silent: Boolean,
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
            val previousOrder = _uiState.value.activeOrder
            riderRepository.getActiveAssignedOrder().fold(
                onSuccess = { fetchedOrder ->
                    if (fetchedOrder == null) {
                        val wasUnexpectedlyCleared = previousOrder != null && !wasLocallyCleared
                        if (previousOrder != null) {
                            stopTrackingAndBroadcast(previousOrder.id)
                        }
                        _uiState.update { current ->
                            current.copy(
                                isLoading = false,
                                isRefreshing = false,
                                activeOrder = null,
                                orderItems = emptyList(),
                                vendorName = null,
                                vendorAddressNotes = null,
                                vendorCoordinate = null,
                                dropoffName = null,
                                dropoffLandmark = null,
                                dropoffCoordinate = null,
                                canChat = false,
                                localPhotoUri = null,
                                uploadedPhotoPath = null,
                                pinInput = "",
                                pinError = null,
                                isPinLocked = false,
                                errorMessage = null,
                                cancellationNotice = if (wasUnexpectedlyCleared) {
                                    CANCELLATION_NOTICE_MESSAGE
                                } else {
                                    current.cancellationNotice
                                },
                            )
                        }
                        return@launch
                    }

                    wasLocallyCleared = false
                    val isDifferentOrder = previousOrder?.id != fetchedOrder.id

                    val shouldLoadCatalog = isInitialLoad ||
                        vendorsById.isEmpty() ||
                        locationsById.isEmpty() ||
                        !silent

                    val orderWithItemsDeferred = async {
                        orderRepository.getOrderWithItems(fetchedOrder.id)
                    }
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

                    val orderWithItems = orderWithItemsDeferred.await().getOrNull()
                    vendorsDeferred?.await()?.onSuccess { vendors ->
                        vendorsById = vendors.associateBy { it.id }
                    }
                    locationsDeferred?.await()?.onSuccess { locations ->
                        locationsById = locations.associateBy { it.id }
                    }

                    val vendor = vendorsById[fetchedOrder.vendorId]
                    val resolvedVendorName = vendor?.name
                        ?: orderWithItems?.vendorName
                        ?: "Vendor #${fetchedOrder.vendorId}"
                    val resolvedVendorNotes = vendor?.addressNotes?.takeIf { it.isNotBlank() }
                    val vendorLat = vendor?.lat ?: orderWithItems?.vendorLat
                    val vendorLng = vendor?.lng ?: orderWithItems?.vendorLng
                    val vendorPoint = if (vendorLat != null && vendorLng != null) {
                        RiderMapPoint(vendorLat, vendorLng)
                    } else {
                        null
                    }

                    val campusLocation = fetchedOrder.campusLocationId?.let { locationsById[it] }
                    val resolvedDropoffName = campusLocation?.name
                        ?: fetchedOrder.deliveryLocationName?.takeIf { it.isNotBlank() }
                        ?: "Campus Drop-off"
                    val resolvedDropoffLandmark = campusLocation?.landmarkNotes?.takeIf { it.isNotBlank() }
                        ?: fetchedOrder.deliveryNotes?.takeIf { it.isNotBlank() }
                    val dropoffLat = fetchedOrder.deliveryLat ?: campusLocation?.lat
                    val dropoffLng = fetchedOrder.deliveryLng ?: campusLocation?.lng
                    val dropoffPoint = if (dropoffLat != null && dropoffLng != null) {
                        RiderMapPoint(dropoffLat, dropoffLng)
                    } else {
                        null
                    }

                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            activeOrder = fetchedOrder,
                            orderItems = orderWithItems?.items ?: if (isDifferentOrder) emptyList() else current.orderItems,
                            vendorName = resolvedVendorName,
                            vendorAddressNotes = resolvedVendorNotes,
                            vendorCoordinate = vendorPoint,
                            dropoffName = resolvedDropoffName,
                            dropoffLandmark = resolvedDropoffLandmark,
                            dropoffCoordinate = dropoffPoint,
                            canChat = fetchedOrder.status.isChatWritable(),
                            localPhotoUri = if (isDifferentOrder) null else current.localPhotoUri,
                            uploadedPhotoPath = if (isDifferentOrder) null else current.uploadedPhotoPath,
                            pinInput = if (isDifferentOrder) "" else current.pinInput,
                            pinError = if (isDifferentOrder) null else current.pinError,
                            isPinLocked = if (isDifferentOrder) false else current.isPinLocked,
                            errorMessage = null,
                            cancellationNotice = null,
                            completedSummary = if (isDifferentOrder) null else current.completedSummary,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = if (silent) {
                                current.errorMessage
                            } else {
                                error.message ?: "Unable to load active delivery."
                            },
                        )
                    }
                },
            )
        }
    }

    private fun observeRealtimeOrders() {
        viewModelScope.launch {
            riderRepository.observeRiderOrders()
                .catch { /* Rely on ON_RESUME, pull-to-refresh, and action reconciliation. */ }
                .collect { incoming ->
                    val currentActive = _uiState.value.activeOrder ?: return@collect
                    if (incoming.id != currentActive.id) return@collect

                    if (incoming.status.isRiderActiveStatus() && incoming.riderId == currentActive.riderId) {
                        _uiState.update {
                            it.copy(
                                activeOrder = incoming,
                                canChat = incoming.status.isChatWritable(),
                            )
                        }
                    } else if (!wasLocallyCleared) {
                        stopTrackingAndBroadcast(currentActive.id)
                        _uiState.update {
                            it.copy(
                                activeOrder = null,
                                orderItems = emptyList(),
                                canChat = false,
                                localPhotoUri = null,
                                uploadedPhotoPath = null,
                                pinInput = "",
                                pinError = null,
                                isPinLocked = false,
                                cancellationNotice = CANCELLATION_NOTICE_MESSAGE,
                            )
                        }
                    }
                }
        }
    }

    private suspend fun handleActionFailure(
        error: Throwable,
        fallbackMessage: String,
    ) {
        val appError = (error as? AppErrorException)?.error
        val shouldReconcile = (appError is AppError.Unauthorized && appError.code == "42501") ||
            (appError is AppError.Validation && appError.code == "22023")
        _uiState.update {
            it.copy(
                isActionInFlight = false,
                actionErrorMessage = error.message ?: fallbackMessage,
            )
        }
        if (shouldReconcile) {
            loadActiveDelivery(isInitialLoad = false, silent = true)
        }
    }

    private suspend fun stopTrackingAndBroadcast(orderId: Long) {
        locationTrackingJob?.cancel()
        locationTrackingJob = null
        activeBroadcastOrderId = null
        lastSnapshotAtMs = null
        _uiState.update { it.copy(isLocationStreaming = false) }
        withContext(NonCancellable) {
            riderRepository.stopBroadcastingLocation(orderId)
        }
    }
}
