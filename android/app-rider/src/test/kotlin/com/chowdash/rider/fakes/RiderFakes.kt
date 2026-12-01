package com.chowdash.rider.fakes

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.CreateOrderResult
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItem
import com.chowdash.core.model.OrderItemOption
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderMessage
import com.chowdash.core.model.OrderSecret
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderTrackingDetails
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.Review
import com.chowdash.core.model.RiderCashEntryType
import com.chowdash.core.model.RiderCashLedgerEntry
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.core.model.RiderPayoutEntryType
import com.chowdash.core.model.RiderPayoutLedgerEntry
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VehicleType
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.isClaimableOpenDelivery
import com.chowdash.core.model.isRiderActiveStatus
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.ApplyAsRiderRequest
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.ChatRepository
import com.chowdash.core.supabase.CreateOrderRequest
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.RiderRepository
import com.chowdash.core.supabase.StoragePathBuilder
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.rider.location.LocationTracker
import com.chowdash.rider.location.RiderCoordinate
import com.chowdash.rider.media.RiderImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

object RiderTestFixtures {
    const val RIDER_UID = "rider-user-1"
    const val RIDER_EMAIL = "kwesi.rider@acity.edu.gh"

    val platformSettings = PlatformSettings(
        id = 1,
        defaultCommissionBps = 1000,
        serviceFeePesewas = 200,
        riderPayShareBps = 8000,
        maxCodOrderPesewas = 10000,
        riderCashLimitPesewas = 30000,
        currency = "GHS",
    )

    val deliveryZones = listOf(
        DeliveryZone(
            id = 1L,
            code = "HOSTELS",
            name = "Hostel Zone",
            deliveryFeePesewas = 500,
            sortOrder = 1,
            isActive = true,
        ),
        DeliveryZone(
            id = 2L,
            code = "ACADEMIC",
            name = "Academic Block",
            deliveryFeePesewas = 400,
            sortOrder = 2,
            isActive = true,
        ),
    )

    val campusLocations = listOf(
        CampusLocation(
            id = 1L,
            zoneId = 1L,
            name = "Hostel Block A",
            locationType = "hostel",
            landmarkNotes = "Main gate reception",
            lat = 5.6924,
            lng = -0.2064,
            sortOrder = 1,
        ),
        CampusLocation(
            id = 2L,
            zoneId = 1L,
            name = "Student Center Terrace",
            locationType = "dining",
            landmarkNotes = "Upper courtyard",
            lat = 5.6921,
            lng = -0.2068,
            sortOrder = 2,
        ),
        CampusLocation(
            id = 3L,
            zoneId = 2L,
            name = "Cafeteria Pavilion",
            locationType = "dining",
            landmarkNotes = "Bay 2",
            lat = 5.6915,
            lng = -0.2075,
            sortOrder = 3,
        ),
    )

    val vendorSummary = VendorSummary(
        id = 10L,
        name = "Mama Efua Kitchen",
        slug = "mama-efua-kitchen",
        description = "Campus jollof, waakye, and grilled chicken",
        categoryTags = listOf("Rice", "Local"),
        campusLocationId = 3L,
        addressNotes = "Cafeteria Pavilion Bay 2",
        lat = 5.6915,
        lng = -0.2075,
        minOrderPesewas = 2000,
        prepTimeMin = 15,
        prepTimeMax = 25,
        isFeatured = true,
        isOpen = true,
        isActive = true,
        ratingAvg = 4.8,
        ratingCount = 42,
    )

    val riderUserProfile = UserProfile(
        id = RIDER_UID,
        fullName = "Kwesi Boateng",
        phone = "0244556677",
        role = "rider",
        defaultLocationId = 1L,
        isActive = true,
    )

    val customerRoleProfile = riderUserProfile.copy(role = "customer")

    val suspendedRiderUserProfile = riderUserProfile.copy(isActive = false)

    val approvedRiderProfile = RiderProfile(
        userId = RIDER_UID,
        vehicleType = VehicleType.MOTORBIKE,
        plateNumber = "GW-4421-24",
        approvalStatus = ApprovalStatus.APPROVED,
        isApproved = true,
        reviewedBy = "admin-1",
        reviewedAt = "2026-11-28T10:00:00Z",
        rejectionReason = null,
        isOnline = true,
        currentLat = 5.6919,
        currentLng = -0.2070,
        lastLocationAt = "2026-12-01T10:00:00Z",
        cashOnHandPesewas = 12000,
        createdAt = "2026-11-27T10:00:00Z",
        updatedAt = "2026-12-01T10:00:00Z",
    )

    val pendingRiderProfile = approvedRiderProfile.copy(
        approvalStatus = ApprovalStatus.PENDING,
        isApproved = false,
        reviewedBy = null,
        reviewedAt = null,
        isOnline = false,
        cashOnHandPesewas = 0,
    )

    val rejectedRiderProfile = approvedRiderProfile.copy(
        approvalStatus = ApprovalStatus.REJECTED,
        isApproved = false,
        rejectionReason = "Please provide a valid Ghana phone number.",
        isOnline = false,
        cashOnHandPesewas = 0,
    )

    val openMomoJob = Order(
        id = 801L,
        orderCode = "CD-2026-0801",
        customerId = "cust-1",
        vendorId = 10L,
        riderId = null,
        fulfillmentMode = FulfillmentMode.DELIVERY,
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PAID,
        status = OrderStatus.READY_FOR_PICKUP,
        campusLocationId = 1L,
        deliveryZoneId = 1L,
        deliveryLocationName = "Hostel Block A",
        deliveryNotes = "Call at reception",
        deliveryLat = 5.6924,
        deliveryLng = -0.2064,
        subtotalPesewas = 4500,
        deliveryFeePesewas = 500,
        serviceFeePesewas = 200,
        totalPesewas = 5200,
        commissionBps = 1000,
        commissionPesewas = 450,
        vendorNetPesewas = 4050,
        riderPayoutPesewas = 400,
        placedAt = "2026-12-01T11:00:00Z",
        readyAt = "2026-12-01T11:15:00Z",
        createdAt = "2026-12-01T11:00:00Z",
    )

    val openCodJob = openMomoJob.copy(
        id = 802L,
        orderCode = "CD-2026-0802",
        paymentMethod = PaymentMethod.COD,
        paymentStatus = PaymentStatus.PENDING,
        status = OrderStatus.PREPARING,
        campusLocationId = 2L,
        deliveryLocationName = "Student Center Terrace",
        deliveryLat = 5.6921,
        deliveryLng = -0.2068,
        totalPesewas = 6500,
        riderPayoutPesewas = 500,
        readyAt = null,
        createdAt = "2026-12-01T11:05:00Z",
    )

    val activeReadyOrder = openMomoJob.copy(
        id = 803L,
        orderCode = "CD-2026-0803",
        riderId = RIDER_UID,
        status = OrderStatus.READY_FOR_PICKUP,
    )

    val activePickedUpCodOrder = openCodJob.copy(
        id = 804L,
        orderCode = "CD-2026-0804",
        riderId = RIDER_UID,
        status = OrderStatus.PICKED_UP,
        pickedUpAt = "2026-12-01T11:25:00Z",
    )

    val deliveredOrder = activeReadyOrder.copy(
        id = 805L,
        orderCode = "CD-2026-0805",
        status = OrderStatus.DELIVERED,
        deliveryPhotoPath = "805/proof.jpg",
        deliveredAt = "2026-12-01T10:45:00Z",
    )

    val sampleOrderWithItems = OrderWithItems(
        order = activeReadyOrder,
        vendorName = vendorSummary.name,
        vendorLat = vendorSummary.lat,
        vendorLng = vendorSummary.lng,
        items = listOf(
            OrderItemWithOptions(
                item = OrderItem(
                    id = 9101L,
                    orderId = activeReadyOrder.id,
                    menuItemId = 1000L,
                    itemName = "Party Jollof",
                    unitPricePesewas = 4500,
                    quantity = 1,
                    lineTotalPesewas = 4500,
                    specialInstructions = "Extra shito",
                ),
                options = listOf(
                    OrderItemOption(
                        id = 9201L,
                        orderItemId = 9101L,
                        optionGroupName = "Protein",
                        optionName = "Grilled Chicken",
                        priceDeltaPesewas = 1500,
                    ),
                ),
            ),
        ),
    )

    val activeOrderContact = ActiveOrderContact(
        orderId = activeReadyOrder.id,
        firstName = "Ama",
        phone = "0241234567",
    )

    val payoutLedgerEntries = listOf(
        RiderPayoutLedgerEntry(
            id = 1L,
            riderId = RIDER_UID,
            orderId = 805L,
            entryType = RiderPayoutEntryType.DELIVERY_EARNING,
            amountPesewas = 800,
            note = "Delivery CD-2026-0805",
            createdAt = "2026-12-01T10:45:00Z",
        ),
        RiderPayoutLedgerEntry(
            id = 2L,
            riderId = RIDER_UID,
            orderId = null,
            entryType = RiderPayoutEntryType.PAYOUT_SETTLED,
            amountPesewas = -500,
            note = "Weekly MoMo settlement",
            createdAt = "2026-12-01T11:00:00Z",
        ),
    )

    val cashLedgerEntries = listOf(
        RiderCashLedgerEntry(
            id = 10L,
            riderId = RIDER_UID,
            orderId = 805L,
            entryType = RiderCashEntryType.COD_COLLECTED,
            amountPesewas = 15000,
            note = "COD order CD-2026-0805",
            createdAt = "2026-12-01T10:45:00Z",
        ),
        RiderCashLedgerEntry(
            id = 11L,
            riderId = RIDER_UID,
            orderId = null,
            entryType = RiderCashEntryType.CASH_REMITTED,
            amountPesewas = -3000,
            note = "Remitted at admin desk",
            createdAt = "2026-12-01T11:00:00Z",
        ),
    )
}

class FakeAuthRepository(
    initialSessionState: AuthSessionState = AuthSessionState.UNAUTHENTICATED,
    var currentUid: String? = if (initialSessionState == AuthSessionState.AUTHENTICATED) {
        RiderTestFixtures.RIDER_UID
    } else {
        null
    },
    var currentEmail: String? = if (initialSessionState == AuthSessionState.AUTHENTICATED) {
        RiderTestFixtures.RIDER_EMAIL
    } else {
        null
    },
    var currentProfile: UserProfile? = if (initialSessionState == AuthSessionState.AUTHENTICATED) {
        RiderTestFixtures.riderUserProfile
    } else {
        null
    },
) : AuthRepository {

    data class SignInCall(val email: String, val password: String)
    data class SignUpCall(val email: String, val password: String, val fullName: String, val phone: String)
    data class UpdateProfileCall(val fullName: String?, val phone: String?, val defaultLocationId: Long?)

    private val _sessionStatus = MutableStateFlow(initialSessionState)
    override val sessionStatus: Flow<AuthSessionState> = _sessionStatus.asStateFlow()

    var signUpCreatesImmediateSession: Boolean = true
    var signInError: Throwable? = null
    var signUpError: Throwable? = null
    var signOutError: Throwable? = null
    var getProfileError: Throwable? = null
    var updateProfileError: Throwable? = null

    val signInCalls = mutableListOf<SignInCall>()
    val signUpCalls = mutableListOf<SignUpCall>()
    val updateProfileCalls = mutableListOf<UpdateProfileCall>()
    var signOutCount: Int = 0

    fun setSessionState(
        state: AuthSessionState,
        uid: String? = currentUid,
        email: String? = currentEmail,
        profile: UserProfile? = currentProfile,
    ) {
        currentUid = if (state == AuthSessionState.AUTHENTICATED) {
            uid ?: RiderTestFixtures.RIDER_UID
        } else {
            null
        }
        currentEmail = if (state == AuthSessionState.AUTHENTICATED) {
            email ?: RiderTestFixtures.RIDER_EMAIL
        } else {
            null
        }
        currentProfile = if (state == AuthSessionState.AUTHENTICATED) {
            profile ?: RiderTestFixtures.riderUserProfile
        } else {
            null
        }
        _sessionStatus.value = state
    }

    override suspend fun currentUserId(): String? = currentUid

    override suspend fun currentUserEmail(): String? = currentEmail

    override suspend fun signIn(email: String, password: String): Result<Unit> {
        signInCalls += SignInCall(email, password)
        signInError?.let { return Result.failure(it) }
        val uid = currentUid ?: RiderTestFixtures.RIDER_UID
        currentUid = uid
        currentEmail = email
        if (currentProfile == null) {
            currentProfile = RiderTestFixtures.riderUserProfile.copy(id = uid)
        }
        _sessionStatus.value = AuthSessionState.AUTHENTICATED
        return Result.success(Unit)
    }

    override suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        phone: String,
    ): Result<Unit> {
        signUpCalls += SignUpCall(email, password, fullName, phone)
        signUpError?.let { return Result.failure(it) }
        if (!signUpCreatesImmediateSession) {
            currentUid = null
            currentEmail = null
            _sessionStatus.value = AuthSessionState.UNAUTHENTICATED
            return Result.success(Unit)
        }
        val uid = currentUid ?: "rider-user-new"
        currentUid = uid
        currentEmail = email
        currentProfile = UserProfile(
            id = uid,
            fullName = fullName.trim().takeIf { it.isNotEmpty() },
            phone = phone.trim().takeIf { it.isNotEmpty() },
            role = "customer",
            defaultLocationId = currentProfile?.defaultLocationId,
        )
        _sessionStatus.value = AuthSessionState.AUTHENTICATED
        return Result.success(Unit)
    }

    override suspend fun signOut(): Result<Unit> {
        signOutCount++
        signOutError?.let { return Result.failure(it) }
        currentUid = null
        currentEmail = null
        _sessionStatus.value = AuthSessionState.UNAUTHENTICATED
        return Result.success(Unit)
    }

    override suspend fun getProfile(): Result<UserProfile?> {
        getProfileError?.let { return Result.failure(it) }
        if (currentUid == null) return Result.success(null)
        return Result.success(currentProfile)
    }

    override suspend fun updateProfile(
        fullName: String?,
        phone: String?,
        defaultLocationId: Long?,
    ): Result<UserProfile> {
        updateProfileCalls += UpdateProfileCall(fullName, phone, defaultLocationId)
        updateProfileError?.let { return Result.failure(it) }
        if (currentUid == null) {
            return Result.failure(AppErrorException(AppError.Unauthorized("Please sign in to update your profile.")))
        }
        val base = currentProfile
            ?: return Result.failure(AppErrorException(AppError.Validation("Profile not found.")))
        if (fullName == null && phone == null && defaultLocationId == null) {
            return Result.success(base)
        }
        val updated = base.copy(
            fullName = if (fullName != null) fullName.trim().takeIf { it.isNotEmpty() } else base.fullName,
            phone = if (phone != null) phone.trim().takeIf { it.isNotEmpty() } else base.phone,
            defaultLocationId = defaultLocationId ?: base.defaultLocationId,
        )
        currentProfile = updated
        return Result.success(updated)
    }
}

class FakeCatalogRepository : CatalogRepository {
    var platformSettings: PlatformSettings = RiderTestFixtures.platformSettings
    var deliveryZones: List<DeliveryZone> = RiderTestFixtures.deliveryZones
    var campusLocations: List<CampusLocation> = RiderTestFixtures.campusLocations
    var vendors: List<VendorSummary> = listOf(RiderTestFixtures.vendorSummary)
    var menuItems: List<MenuItem> = emptyList()
    var vendorDetailsById: MutableMap<Long, VendorDetail> = mutableMapOf()
    val favoriteVendorIds: MutableSet<Long> = linkedSetOf()

    var settingsError: Throwable? = null
    var zonesError: Throwable? = null
    var locationsError: Throwable? = null
    var vendorsError: Throwable? = null
    var menuItemsError: Throwable? = null
    var vendorDetailError: Throwable? = null
    var favoritesError: Throwable? = null
    var setFavoriteError: Throwable? = null

    override suspend fun getPlatformSettings(): Result<PlatformSettings> =
        settingsError?.let { Result.failure(it) } ?: Result.success(platformSettings)

    override suspend fun getDeliveryZones(): Result<List<DeliveryZone>> =
        zonesError?.let { Result.failure(it) } ?: Result.success(deliveryZones)

    override suspend fun getCampusLocations(): Result<List<CampusLocation>> =
        locationsError?.let { Result.failure(it) } ?: Result.success(campusLocations)

    override suspend fun getVendors(): Result<List<VendorSummary>> =
        vendorsError?.let { Result.failure(it) } ?: Result.success(vendors)

    override suspend fun getAllMenuItems(): Result<List<MenuItem>> =
        menuItemsError?.let { Result.failure(it) } ?: Result.success(menuItems)

    override suspend fun getVendorDetail(vendorId: Long): Result<VendorDetail> {
        vendorDetailError?.let { return Result.failure(it) }
        val detail = vendorDetailsById[vendorId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Vendor not found.")))
        return Result.success(detail)
    }

    override suspend fun getFavoriteVendorIds(): Result<Set<Long>> =
        favoritesError?.let { Result.failure(it) } ?: Result.success(favoriteVendorIds.toSet())

    override suspend fun setFavorite(vendorId: Long, isFavorite: Boolean): Result<Unit> {
        setFavoriteError?.let { return Result.failure(it) }
        if (isFavorite) favoriteVendorIds.add(vendorId) else favoriteVendorIds.remove(vendorId)
        return Result.success(Unit)
    }
}

class FakeOrderRepository : OrderRepository {
    var orderWithItemsById: MutableMap<Long, OrderWithItems> = mutableMapOf(
        RiderTestFixtures.activeReadyOrder.id to RiderTestFixtures.sampleOrderWithItems,
    )
    var getOrderWithItemsError: Throwable? = null

    private val orderUpdates = MutableSharedFlow<Order>(extraBufferCapacity = 16)
    private val riderLocationUpdates = MutableSharedFlow<RiderLocationEvent>(extraBufferCapacity = 16)

    override suspend fun createOrder(request: CreateOrderRequest): Result<CreateOrderResult> =
        Result.failure(UnsupportedOperationException("Not used in rider app"))

    override suspend fun cancelOrder(orderId: Long, reason: String?): Result<Order> =
        Result.failure(UnsupportedOperationException("Not used in rider app"))

    override suspend fun getCustomerOrders(): Result<List<Order>> =
        Result.success(emptyList())

    override suspend fun getOrderWithItems(orderId: Long): Result<OrderWithItems> {
        getOrderWithItemsError?.let { return Result.failure(it) }
        val found = orderWithItemsById[orderId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Order not found.")))
        return Result.success(found)
    }

    override suspend fun getOrderSecret(orderId: Long): Result<OrderSecret?> =
        Result.success(null)

    override suspend fun getOrderTrackingDetails(orderId: Long): Result<OrderTrackingDetails> =
        Result.failure(UnsupportedOperationException("Not used in rider app"))

    override suspend fun getReviewedOrderIds(): Result<Set<Long>> =
        Result.success(emptySet())

    override suspend fun submitReview(
        orderId: Long,
        vendorId: Long,
        rating: Int,
        comment: String?,
    ): Result<Review> = Result.failure(UnsupportedOperationException("Not used in rider app"))

    override fun observeOrder(orderId: Long): Flow<Order> = orderUpdates.asSharedFlow()

    override fun observeRiderLocation(orderId: Long): Flow<RiderLocationEvent> =
        riderLocationUpdates.asSharedFlow()
}

class FakeChatRepository : ChatRepository {
    val messagesByOrderId: MutableMap<Long, MutableList<OrderMessage>> = mutableMapOf()
    val sentMessages = mutableListOf<Pair<Long, String>>()

    var getMessagesError: Throwable? = null
    var sendMessageError: Throwable? = null
    var senderId: String = RiderTestFixtures.RIDER_UID
    var senderRole: String = "rider"

    private var nextMessageId = 100L
    private val incomingMessages = MutableSharedFlow<OrderMessage>(extraBufferCapacity = 32)

    suspend fun emitIncomingMessage(message: OrderMessage) {
        incomingMessages.emit(message)
    }

    override suspend fun getOrderMessages(orderId: Long): Result<List<OrderMessage>> {
        getMessagesError?.let { return Result.failure(it) }
        return Result.success(messagesByOrderId[orderId]?.toList().orEmpty())
    }

    override suspend fun sendOrderMessage(orderId: Long, body: String): Result<OrderMessage> {
        sentMessages += orderId to body
        sendMessageError?.let { return Result.failure(it) }
        val message = OrderMessage(
            id = ++nextMessageId,
            orderId = orderId,
            senderId = senderId,
            senderRole = senderRole,
            body = body.trim(),
            createdAt = "2026-12-01T11:30:00Z",
        )
        messagesByOrderId.getOrPut(orderId) { mutableListOf() }.add(message)
        return Result.success(message)
    }

    override fun observeOrderMessages(orderId: Long): Flow<OrderMessage> =
        incomingMessages.asSharedFlow()
}

class FakeRiderRepository : RiderRepository {
    var riderProfile: RiderProfile? = RiderTestFixtures.approvedRiderProfile
    var openDeliveryJobs: MutableList<Order> = mutableListOf(
        RiderTestFixtures.openMomoJob,
        RiderTestFixtures.openCodJob,
    )
    var activeAssignedOrder: Order? = null
    var completedDeliveries: MutableList<Order> = mutableListOf(RiderTestFixtures.deliveredOrder)
    var activeContactsByOrderId: MutableMap<Long, ActiveOrderContact> = mutableMapOf(
        RiderTestFixtures.activeReadyOrder.id to RiderTestFixtures.activeOrderContact,
    )
    var payoutLedger: List<RiderPayoutLedgerEntry> = RiderTestFixtures.payoutLedgerEntries
    var cashLedger: List<RiderCashLedgerEntry> = RiderTestFixtures.cashLedgerEntries

    var expectedDeliveryPin: String = "4821"
    var confirmDeliveryResultOverride: ((Long, String, String) -> Result<Order>)? = null

    var getOwnRiderProfileError: Throwable? = null
    var applyAsRiderError: Throwable? = null
    var setRiderOnlineError: Throwable? = null
    var updateRiderVehicleError: Throwable? = null
    var updateRiderLocationSnapshotError: Throwable? = null
    var broadcastRiderLocationError: Throwable? = null
    var getOpenDeliveryJobsError: Throwable? = null
    var getActiveAssignedOrderError: Throwable? = null
    var getCompletedDeliveriesError: Throwable? = null
    var claimDeliveryJobError: Throwable? = null
    var unclaimDeliveryError: Throwable? = null
    var markPickedUpError: Throwable? = null
    var confirmDeliveryWithProofError: Throwable? = null
    var getActiveOrderContactError: Throwable? = null
    var getRiderPayoutLedgerError: Throwable? = null
    var getRiderCashLedgerError: Throwable? = null

    val applyRequests = mutableListOf<ApplyAsRiderRequest>()
    val setOnlineCalls = mutableListOf<Boolean>()
    val updateVehicleCalls = mutableListOf<Pair<VehicleType, String?>>()
    val locationSnapshotCalls = mutableListOf<Triple<Double, Double, String>>()
    val broadcastLocationCalls = mutableListOf<Pair<Long, RiderLocationEvent>>()
    val stoppedBroadcastOrderIds = mutableListOf<Long>()
    val claimCalls = mutableListOf<Long>()
    val unclaimCalls = mutableListOf<Pair<Long, String?>>()
    val markPickedUpCalls = mutableListOf<Long>()
    val confirmDeliveryCalls = mutableListOf<Triple<Long, String, String>>()

    private val riderOrderEvents = MutableSharedFlow<Order>(extraBufferCapacity = 32)

    suspend fun emitOrderEvent(order: Order) {
        riderOrderEvents.emit(order)
    }

    override suspend fun getOwnRiderProfile(): Result<RiderProfile?> =
        getOwnRiderProfileError?.let { Result.failure(it) } ?: Result.success(riderProfile)

    override suspend fun applyAsRider(request: ApplyAsRiderRequest): Result<RiderProfile> {
        applyRequests += request
        applyAsRiderError?.let { return Result.failure(it) }
        val normalizedPlate = request.plateNumber?.trim()?.takeIf { it.isNotEmpty() }
        val updated = RiderProfile(
            userId = riderProfile?.userId ?: RiderTestFixtures.RIDER_UID,
            vehicleType = request.vehicleType,
            plateNumber = normalizedPlate,
            approvalStatus = ApprovalStatus.PENDING,
            isApproved = false,
            rejectionReason = null,
            isOnline = false,
            cashOnHandPesewas = riderProfile?.cashOnHandPesewas ?: 0,
            createdAt = riderProfile?.createdAt ?: "2026-12-01T12:00:00Z",
        )
        riderProfile = updated
        return Result.success(updated)
    }

    override suspend fun setRiderOnline(isOnline: Boolean): Result<RiderProfile> {
        setOnlineCalls += isOnline
        setRiderOnlineError?.let { return Result.failure(it) }
        val current = riderProfile
            ?: return Result.failure(AppErrorException(AppError.Validation("Rider profile not found.")))
        val updated = current.copy(isOnline = isOnline)
        riderProfile = updated
        return Result.success(updated)
    }

    override suspend fun updateRiderVehicle(
        vehicleType: VehicleType,
        plateNumber: String?,
    ): Result<RiderProfile> {
        val normalizedPlate = plateNumber?.trim()?.takeIf { it.isNotEmpty() }
        updateVehicleCalls += vehicleType to normalizedPlate
        updateRiderVehicleError?.let { return Result.failure(it) }
        val current = riderProfile
            ?: return Result.failure(AppErrorException(AppError.Validation("Rider profile not found.")))
        val updated = current.copy(vehicleType = vehicleType, plateNumber = normalizedPlate)
        riderProfile = updated
        return Result.success(updated)
    }

    override suspend fun updateRiderLocationSnapshot(
        lat: Double,
        lng: Double,
        lastLocationAtIso: String,
    ): Result<Unit> {
        locationSnapshotCalls += Triple(lat, lng, lastLocationAtIso)
        updateRiderLocationSnapshotError?.let { return Result.failure(it) }
        riderProfile = riderProfile?.copy(
            currentLat = lat,
            currentLng = lng,
            lastLocationAt = lastLocationAtIso,
        )
        return Result.success(Unit)
    }

    override suspend fun broadcastRiderLocation(
        orderId: Long,
        event: RiderLocationEvent,
    ): Result<Unit> {
        broadcastLocationCalls += orderId to event
        broadcastRiderLocationError?.let { return Result.failure(it) }
        return Result.success(Unit)
    }

    override suspend fun stopBroadcastingLocation(orderId: Long) {
        stoppedBroadcastOrderIds += orderId
    }

    override suspend fun getOpenDeliveryJobs(): Result<List<Order>> =
        getOpenDeliveryJobsError?.let { Result.failure(it) }
            ?: Result.success(openDeliveryJobs.filter { it.isClaimableOpenDelivery() })

    override suspend fun getActiveAssignedOrder(): Result<Order?> =
        getActiveAssignedOrderError?.let { Result.failure(it) }
            ?: Result.success(activeAssignedOrder?.takeIf { it.status.isRiderActiveStatus() })

    override suspend fun getCompletedDeliveries(): Result<List<Order>> =
        getCompletedDeliveriesError?.let { Result.failure(it) }
            ?: Result.success(completedDeliveries.toList())

    override fun observeRiderOrders(): Flow<Order> = riderOrderEvents.asSharedFlow()

    override suspend fun claimDeliveryJob(orderId: Long): Result<Order> {
        claimCalls += orderId
        claimDeliveryJobError?.let { return Result.failure(it) }
        val job = openDeliveryJobs.firstOrNull { it.id == orderId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Order is no longer available.", code = "22023")))
        val claimed = job.copy(riderId = riderProfile?.userId ?: RiderTestFixtures.RIDER_UID)
        openDeliveryJobs.removeAll { it.id == orderId }
        activeAssignedOrder = claimed
        return Result.success(claimed)
    }

    override suspend fun unclaimDelivery(orderId: Long, reason: String?): Result<Order> {
        unclaimCalls += orderId to reason
        unclaimDeliveryError?.let { return Result.failure(it) }
        val active = activeAssignedOrder?.takeIf { it.id == orderId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Active order not found.")))
        val unclaimed = active.copy(riderId = null)
        activeAssignedOrder = null
        openDeliveryJobs.add(0, unclaimed)
        return Result.success(unclaimed)
    }

    override suspend fun markPickedUp(orderId: Long): Result<Order> {
        markPickedUpCalls += orderId
        markPickedUpError?.let { return Result.failure(it) }
        val active = activeAssignedOrder?.takeIf { it.id == orderId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Active order not found.")))
        val updated = active.copy(status = OrderStatus.PICKED_UP, pickedUpAt = "2026-12-01T11:30:00Z")
        activeAssignedOrder = updated
        return Result.success(updated)
    }

    override suspend fun confirmDeliveryWithProof(
        orderId: Long,
        customerCode: String,
        photoPath: String,
    ): Result<Order> {
        confirmDeliveryCalls += Triple(orderId, customerCode, photoPath)
        confirmDeliveryResultOverride?.let { return it(orderId, customerCode, photoPath) }
        confirmDeliveryWithProofError?.let { return Result.failure(it) }
        val active = activeAssignedOrder?.takeIf { it.id == orderId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Active order not found.")))
        return if (customerCode.trim() == expectedDeliveryPin) {
            val delivered = active.copy(
                status = OrderStatus.DELIVERED,
                deliveryPhotoPath = photoPath,
                deliveredAt = "2026-12-01T11:40:00Z",
            )
            activeAssignedOrder = null
            completedDeliveries.add(0, delivered)
            Result.success(delivered)
        } else {
            // Mirrors Phase 1 confirm_delivery RPC: HTTP 200 with unchanged status on wrong PIN attempts 1-5
            Result.success(active)
        }
    }

    override suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact> {
        getActiveOrderContactError?.let { return Result.failure(it) }
        val contact = activeContactsByOrderId[orderId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Customer contact unavailable.")))
        return Result.success(contact)
    }

    override suspend fun getRiderPayoutLedger(): Result<List<RiderPayoutLedgerEntry>> =
        getRiderPayoutLedgerError?.let { Result.failure(it) } ?: Result.success(payoutLedger)

    override suspend fun getRiderCashLedger(): Result<List<RiderCashLedgerEntry>> =
        getRiderCashLedgerError?.let { Result.failure(it) } ?: Result.success(cashLedger)
}

class FakeStorageRepository : StorageRepository {
    val uploadedVendorAssets = mutableListOf<Triple<Long, String, ByteArray>>()
    val uploadedDeliveryProofs = mutableListOf<Triple<Long, String, ByteArray>>()
    var uploadVendorAssetError: Throwable? = null
    var uploadDeliveryProofError: Throwable? = null

    override suspend fun uploadVendorAsset(
        vendorId: Long,
        relativePath: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploadedVendorAssets += Triple(vendorId, relativePath, bytes)
        uploadVendorAssetError?.let { return Result.failure(it) }
        val path = StoragePathBuilder.buildVendorAssetPath(vendorId, relativePath)
        return Result.success("https://cdn.chowdash.test/vendor-assets/$path")
    }

    override suspend fun uploadDeliveryProof(
        orderId: Long,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploadedDeliveryProofs += Triple(orderId, fileName, bytes)
        uploadDeliveryProofError?.let { return Result.failure(it) }
        return Result.success(StoragePathBuilder.buildDeliveryProofPath(orderId, fileName))
    }
}

class FakeRiderImageCompressor : RiderImageCompressor {
    var nextResult: Result<ByteArray> = Result.success(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
    val compressedUris = mutableListOf<String>()

    override suspend fun compressUriToJpeg(
        uriString: String,
        maxDimensionPx: Int,
        quality: Int,
    ): Result<ByteArray> {
        compressedUris += uriString
        return nextResult
    }
}

class FakeLocationTracker : LocationTracker {
    private val locations = MutableSharedFlow<RiderCoordinate>(extraBufferCapacity = 32)

    suspend fun emitCoordinate(coordinate: RiderCoordinate) {
        locations.emit(coordinate)
    }

    override fun observeLocation(): Flow<RiderCoordinate> = locations.asSharedFlow()
}
