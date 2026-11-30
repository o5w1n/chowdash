package com.chowdash.customer.fakes

import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.CartLineItem
import com.chowdash.core.model.CartState
import com.chowdash.core.model.CreateOrderResult
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.MenuCategory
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
import com.chowdash.core.model.PaystackInitResult
import com.chowdash.core.model.PaystackVerifyResult
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.Review
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.core.model.SelectedOptionSnapshot
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.ChatRepository
import com.chowdash.core.supabase.CreateOrderRequest
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.PaymentRepository
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

object TestFixtures {
    val platformSettings = PlatformSettings(
        id = 1,
        defaultCommissionBps = 1000,
        serviceFeePesewas = 200,
        riderPayShareBps = 8000,
        maxCodOrderPesewas = 10000,
        riderCashLimitPesewas = 50000,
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
            lat = 5.7601,
            lng = -0.1731,
            sortOrder = 1,
        ),
        CampusLocation(
            id = 2L,
            zoneId = 1L,
            name = "Hostel Block B",
            locationType = "hostel",
            landmarkNotes = "Courtyard bench",
            lat = 5.7604,
            lng = -0.1728,
            sortOrder = 2,
        ),
        CampusLocation(
            id = 3L,
            zoneId = 2L,
            name = "Engineering Hub",
            locationType = "academic",
            landmarkNotes = "Ground floor lobby",
            lat = 5.7595,
            lng = -0.1735,
            sortOrder = 3,
        ),
    )

    val userProfile = UserProfile(
        id = "cust-1",
        fullName = "Kwame Mensah",
        phone = "0241234567",
        role = "customer",
        defaultLocationId = 1L,
        isActive = true,
    )

    val auntyBeeVendor = VendorSummary(
        id = 10L,
        name = "Aunty Bee Kitchen",
        slug = "aunty-bee-kitchen",
        description = "Campus jollof, waakye, and grilled chicken",
        categoryTags = listOf("Rice", "Local", "Grill"),
        campusLocationId = 3L,
        addressNotes = "Cafeteria Pavilion Bay 2",
        lat = 5.7598,
        lng = -0.1733,
        minOrderPesewas = 2000,
        prepTimeMin = 15,
        prepTimeMax = 25,
        isFeatured = true,
        isOpen = true,
        isActive = true,
        ratingAvg = 4.8,
        ratingCount = 42,
    )

    val campusGrillVendor = VendorSummary(
        id = 20L,
        name = "Campus Grill",
        slug = "campus-grill",
        description = "Shawarma, loaded fries, and burgers",
        categoryTags = listOf("Fast Food", "Grill"),
        campusLocationId = 2L,
        addressNotes = "Student Center Terrace",
        lat = 5.7603,
        lng = -0.1729,
        minOrderPesewas = 1500,
        prepTimeMin = 10,
        prepTimeMax = 20,
        isFeatured = false,
        isOpen = true,
        isActive = true,
        ratingAvg = 4.5,
        ratingCount = 19,
    )

    val vendors = listOf(auntyBeeVendor, campusGrillVendor)

    val categories = listOf(
        MenuCategory(id = 100L, vendorId = 10L, name = "Rice Dishes", sortOrder = 1),
        MenuCategory(id = 101L, vendorId = 10L, name = "Drinks", sortOrder = 2),
    )

    val jollofItem = MenuItem(
        id = 1000L,
        vendorId = 10L,
        categoryId = 100L,
        name = "Party Jollof",
        description = "Smoky campus jollof with shito",
        pricePesewas = 2500,
        isPopular = true,
        isAvailable = true,
        sortOrder = 1,
    )

    val soboloItem = MenuItem(
        id = 1001L,
        vendorId = 10L,
        categoryId = 101L,
        name = "Chilled Sobolo",
        description = "Spiced hibiscus drink",
        pricePesewas = 1000,
        isPopular = false,
        isAvailable = true,
        sortOrder = 2,
    )

    val menuItems = listOf(jollofItem, soboloItem)

    val proteinGroup = ItemOptionGroup(
        id = 500L,
        menuItemId = 1000L,
        name = "Protein",
        isRequired = true,
        minSelect = 1,
        maxSelect = 1,
        sortOrder = 1,
    )

    val proteinOptions = listOf(
        ItemOption(
            id = 5001L,
            optionGroupId = 500L,
            name = "Grilled Chicken",
            priceDeltaPesewas = 1500,
            isDefault = true,
            isAvailable = true,
            sortOrder = 1,
        ),
        ItemOption(
            id = 5002L,
            optionGroupId = 500L,
            name = "Fried Tilapia",
            priceDeltaPesewas = 2000,
            isDefault = false,
            isAvailable = true,
            sortOrder = 2,
        ),
    )

    val auntyBeeDetail = VendorDetail(
        vendor = auntyBeeVendor,
        categories = categories,
        items = menuItems,
        optionGroupsByItemId = mapOf(1000L to listOf(proteinGroup)),
        optionsByGroupId = mapOf(500L to proteinOptions),
    )

    val sampleCartLineItem = CartLineItem(
        lineKey = CartLineItem.buildLineKey(
            menuItemId = 1000L,
            optionIds = listOf(5001L),
            specialInstructions = "Extra shito",
        ),
        menuItemId = 1000L,
        vendorId = 10L,
        vendorName = "Aunty Bee Kitchen",
        itemName = "Party Jollof",
        basePricePesewas = 2500,
        quantity = 2,
        options = listOf(
            SelectedOptionSnapshot(
                optionId = 5001L,
                optionGroupName = "Protein",
                optionName = "Grilled Chicken",
                priceDeltaPesewas = 1500,
            ),
        ),
        specialInstructions = "Extra shito",
    )

    val sampleCartState = CartState(
        vendorId = 10L,
        vendorName = "Aunty Bee Kitchen",
        items = listOf(sampleCartLineItem),
    )

    val sampleOrder = Order(
        id = 700L,
        orderCode = "CD-2026-0700",
        customerId = "cust-1",
        vendorId = 10L,
        fulfillmentMode = FulfillmentMode.DELIVERY,
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PAID,
        status = OrderStatus.PREPARING,
        campusLocationId = 1L,
        deliveryZoneId = 1L,
        deliveryLocationName = "Hostel Block A",
        deliveryNotes = "Call at gate",
        deliveryLat = 5.7601,
        deliveryLng = -0.1731,
        subtotalPesewas = 8000,
        deliveryFeePesewas = 500,
        serviceFeePesewas = 200,
        totalPesewas = 8700,
        placedAt = "2026-11-30T18:00:00Z",
    )

    val sampleOrderWithItems = OrderWithItems(
        order = sampleOrder,
        vendorName = "Aunty Bee Kitchen",
        vendorLat = 5.7598,
        vendorLng = -0.1733,
        items = listOf(
            OrderItemWithOptions(
                item = OrderItem(
                    id = 9001L,
                    orderId = 700L,
                    menuItemId = 1000L,
                    itemName = "Party Jollof",
                    unitPricePesewas = 4000,
                    quantity = 2,
                    lineTotalPesewas = 8000,
                    specialInstructions = "Extra shito",
                ),
                options = listOf(
                    OrderItemOption(
                        id = 9101L,
                        orderItemId = 9001L,
                        optionGroupName = "Protein",
                        optionName = "Grilled Chicken",
                        priceDeltaPesewas = 1500,
                    ),
                ),
            ),
        ),
    )

    val sampleOrderSecret = OrderSecret(
        orderId = 700L,
        deliveryCode = "4821",
    )

    val sampleTrackingDetails = OrderTrackingDetails(
        orderId = 700L,
        orderCode = "CD-2026-0700",
        status = OrderStatus.PICKED_UP,
        fulfillmentMode = FulfillmentMode.DELIVERY,
        riderAssigned = true,
        firstName = "Kofi",
        phone = "0209876543",
        vehicleType = "motorbike",
        currentLat = 5.7599,
        currentLng = -0.1730,
        lastLocationAt = "2026-11-30T18:10:00Z",
    )

    val sampleMessages = listOf(
        OrderMessage(
            id = 1L,
            orderId = 700L,
            senderId = "rider-1",
            senderRole = "rider",
            body = "Heading to Hostel Block A now",
            createdAt = "2026-11-30T18:11:00Z",
        ),
    )
}

class FakeAuthRepository(
    initialSessionState: AuthSessionState = AuthSessionState.UNAUTHENTICATED,
    var currentUid: String? = if (initialSessionState == AuthSessionState.AUTHENTICATED) TestFixtures.userProfile.id else null,
    var currentProfile: UserProfile? = if (initialSessionState == AuthSessionState.AUTHENTICATED) TestFixtures.userProfile else null,
) : AuthRepository {

    data class SignInCall(val email: String, val password: String)
    data class SignUpCall(val email: String, val password: String, val fullName: String, val phone: String)
    data class UpdateProfileCall(val fullName: String?, val phone: String?, val defaultLocationId: Long?)

    private val _sessionStatus = MutableStateFlow(initialSessionState)
    override val sessionStatus: Flow<AuthSessionState> = _sessionStatus.asStateFlow()

    var signInError: Throwable? = null
    var signUpError: Throwable? = null
    var signOutError: Throwable? = null
    var getProfileError: Throwable? = null
    var updateProfileError: Throwable? = null

    val signInCalls = mutableListOf<SignInCall>()
    val signUpCalls = mutableListOf<SignUpCall>()
    val updateProfileCalls = mutableListOf<UpdateProfileCall>()
    var signOutCount: Int = 0

    fun setSessionState(state: AuthSessionState, uid: String? = currentUid, profile: UserProfile? = currentProfile) {
        currentUid = if (state == AuthSessionState.AUTHENTICATED) uid ?: TestFixtures.userProfile.id else null
        currentProfile = if (state == AuthSessionState.AUTHENTICATED) profile ?: TestFixtures.userProfile else null
        _sessionStatus.value = state
    }

    override suspend fun currentUserId(): String? = currentUid

    override suspend fun signIn(email: String, password: String): Result<Unit> {
        signInCalls += SignInCall(email, password)
        signInError?.let { return Result.failure(it) }
        val uid = currentUid ?: TestFixtures.userProfile.id
        currentUid = uid
        if (currentProfile == null) {
            currentProfile = TestFixtures.userProfile.copy(id = uid)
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
        val uid = currentUid ?: "cust-new"
        currentUid = uid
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
    var platformSettings: PlatformSettings = TestFixtures.platformSettings
    var deliveryZones: List<DeliveryZone> = TestFixtures.deliveryZones
    var campusLocations: List<CampusLocation> = TestFixtures.campusLocations
    var vendors: List<VendorSummary> = TestFixtures.vendors
    var menuItems: List<MenuItem> = TestFixtures.menuItems
    var vendorDetailsById: MutableMap<Long, VendorDetail> = mutableMapOf(
        TestFixtures.auntyBeeVendor.id to TestFixtures.auntyBeeDetail,
    )
    val favoriteVendorIds: MutableSet<Long> = linkedSetOf(TestFixtures.auntyBeeVendor.id)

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
        if (isFavorite) {
            favoriteVendorIds.add(vendorId)
        } else {
            favoriteVendorIds.remove(vendorId)
        }
        return Result.success(Unit)
    }
}

class FakeOrderRepository : OrderRepository {
    var createOrderResult: CreateOrderResult = CreateOrderResult(
        orderId = TestFixtures.sampleOrder.id,
        orderCode = TestFixtures.sampleOrder.orderCode,
        totalPesewas = TestFixtures.sampleOrder.totalPesewas,
        status = OrderStatus.PLACED,
        paymentMethod = PaymentMethod.COD,
    )
    var orders: MutableList<Order> = mutableListOf(TestFixtures.sampleOrder)
    var orderWithItemsById: MutableMap<Long, OrderWithItems> = mutableMapOf(
        TestFixtures.sampleOrder.id to TestFixtures.sampleOrderWithItems,
    )
    var orderSecretById: MutableMap<Long, OrderSecret> = mutableMapOf(
        TestFixtures.sampleOrder.id to TestFixtures.sampleOrderSecret,
    )
    var trackingDetailsById: MutableMap<Long, OrderTrackingDetails> = mutableMapOf(
        TestFixtures.sampleOrder.id to TestFixtures.sampleTrackingDetails,
    )
    val reviewedOrderIds: MutableSet<Long> = linkedSetOf()

    var createOrderError: Throwable? = null
    var cancelOrderError: Throwable? = null
    var getOrdersError: Throwable? = null
    var getOrderWithItemsError: Throwable? = null
    var submitReviewError: Throwable? = null

    data class SubmitReviewCall(
        val orderId: Long,
        val vendorId: Long,
        val rating: Int,
        val comment: String?,
    )

    val createOrderRequests = mutableListOf<CreateOrderRequest>()
    val cancelOrderCalls = mutableListOf<Pair<Long, String?>>()
    val submitReviewCalls = mutableListOf<SubmitReviewCall>()

    private val orderUpdates = MutableSharedFlow<Order>(extraBufferCapacity = 16)
    private val riderLocationUpdates = MutableSharedFlow<RiderLocationEvent>(extraBufferCapacity = 16)

    suspend fun emitOrderUpdate(order: Order) {
        orderUpdates.emit(order)
    }

    suspend fun emitRiderLocation(event: RiderLocationEvent) {
        riderLocationUpdates.emit(event)
    }

    override suspend fun createOrder(request: CreateOrderRequest): Result<CreateOrderResult> {
        createOrderRequests += request
        createOrderError?.let { return Result.failure(it) }
        return Result.success(createOrderResult)
    }

    override suspend fun cancelOrder(orderId: Long, reason: String?): Result<Order> {
        cancelOrderCalls += orderId to reason
        cancelOrderError?.let { return Result.failure(it) }
        val existing = orders.firstOrNull { it.id == orderId }
            ?: orderWithItemsById[orderId]?.order
            ?: TestFixtures.sampleOrder.copy(id = orderId)
        val cancelled = existing.copy(status = OrderStatus.CANCELLED, cancelReason = reason)
        orders = orders.map { if (it.id == orderId) cancelled else it }.toMutableList()
        orderWithItemsById[orderId]?.let { existingWithItems ->
            orderWithItemsById[orderId] = existingWithItems.copy(order = cancelled)
        }
        return Result.success(cancelled)
    }

    override suspend fun getCustomerOrders(): Result<List<Order>> =
        getOrdersError?.let { Result.failure(it) } ?: Result.success(orders.toList())

    override suspend fun getOrderWithItems(orderId: Long): Result<OrderWithItems> {
        getOrderWithItemsError?.let { return Result.failure(it) }
        val found = orderWithItemsById[orderId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Order not found.")))
        return Result.success(found)
    }

    override suspend fun getOrderSecret(orderId: Long): Result<OrderSecret?> =
        Result.success(orderSecretById[orderId])

    override suspend fun getOrderTrackingDetails(orderId: Long): Result<OrderTrackingDetails> {
        val details = trackingDetailsById[orderId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Tracking details not found.")))
        return Result.success(details)
    }

    override suspend fun getReviewedOrderIds(): Result<Set<Long>> =
        Result.success(reviewedOrderIds.toSet())

    override suspend fun submitReview(
        orderId: Long,
        vendorId: Long,
        rating: Int,
        comment: String?,
    ): Result<Review> {
        submitReviewCalls += SubmitReviewCall(orderId, vendorId, rating, comment)
        submitReviewError?.let { return Result.failure(it) }
        reviewedOrderIds.add(orderId)
        return Result.success(
            Review(
                id = 1L,
                orderId = orderId,
                customerId = TestFixtures.userProfile.id,
                vendorId = vendorId,
                rating = rating,
                comment = comment,
            ),
        )
    }

    override fun observeOrder(orderId: Long): Flow<Order> = orderUpdates.asSharedFlow()

    override fun observeRiderLocation(orderId: Long): Flow<RiderLocationEvent> =
        riderLocationUpdates.asSharedFlow()
}

class FakePaymentRepository : PaymentRepository {
    var initResult: PaystackInitResult = PaystackInitResult(
        authorizationUrl = "https://checkout.paystack.com/test123",
        accessCode = "test123",
        reference = "ref_test_123",
    )
    var verifyResult: PaystackVerifyResult = PaystackVerifyResult(
        verified = true,
        status = "success",
        order = TestFixtures.sampleOrder.copy(
            paymentStatus = PaymentStatus.PAID,
            status = OrderStatus.PLACED,
        ),
    )
    var initError: Throwable? = null
    var verifyError: Throwable? = null

    val initializedOrderIds = mutableListOf<Long>()
    val verifiedReferences = mutableListOf<String>()

    override suspend fun initializePaystack(
        orderId: Long,
        callbackUrl: String?,
    ): Result<PaystackInitResult> {
        initializedOrderIds += orderId
        initError?.let { return Result.failure(it) }
        return Result.success(initResult)
    }

    override suspend fun verifyPaystack(reference: String): Result<PaystackVerifyResult> {
        verifiedReferences += reference
        verifyError?.let { return Result.failure(it) }
        return Result.success(verifyResult)
    }
}

class FakeChatRepository : ChatRepository {
    val messages: MutableList<OrderMessage> = TestFixtures.sampleMessages.toMutableList()
    val sendMessageCalls = mutableListOf<Pair<Long, String>>()
    var getMessagesError: Throwable? = null
    var sendMessageError: Throwable? = null

    private val incomingMessages = MutableSharedFlow<OrderMessage>(extraBufferCapacity = 16)

    suspend fun emitIncomingMessage(message: OrderMessage) {
        messages += message
        incomingMessages.emit(message)
    }

    override suspend fun getOrderMessages(orderId: Long): Result<List<OrderMessage>> =
        getMessagesError?.let { Result.failure(it) }
            ?: Result.success(messages.filter { it.orderId == orderId })

    override suspend fun sendOrderMessage(orderId: Long, body: String): Result<OrderMessage> {
        sendMessageCalls += orderId to body
        sendMessageError?.let { return Result.failure(it) }
        val sent = OrderMessage(
            id = (messages.maxOfOrNull { it.id } ?: 0L) + 1L,
            orderId = orderId,
            senderId = TestFixtures.userProfile.id,
            senderRole = "customer",
            body = body.trim(),
            createdAt = "2026-11-30T18:15:00Z",
        )
        messages += sent
        incomingMessages.emit(sent)
        return Result.success(sent)
    }

    override fun observeOrderMessages(orderId: Long): Flow<OrderMessage> =
        incomingMessages.asSharedFlow()
}

class FakeCustomerPreferencesStore(
    initialPreferences: CustomerLocalPreferences = CustomerLocalPreferences(),
) : CustomerPreferencesStore {

    private val _preferences = MutableStateFlow(initialPreferences)
    override val preferences: Flow<CustomerLocalPreferences> = _preferences.asStateFlow()

    val current: CustomerLocalPreferences
        get() = _preferences.value

    override suspend fun setSelectedLocationId(locationId: Long?) {
        _preferences.update { it.copy(selectedLocationId = locationId) }
    }

    override suspend fun setFulfillmentMode(mode: FulfillmentMode) {
        _preferences.update { it.copy(fulfillmentMode = mode) }
    }

    override suspend fun saveCart(cart: CartState) {
        _preferences.update { it.copy(cart = cart) }
    }

    override suspend fun clearCart() {
        _preferences.update { it.copy(cart = CartState()) }
    }

    override suspend fun setPendingPaystack(reference: String, orderId: Long) {
        _preferences.update {
            it.copy(
                pendingPaystackReference = reference,
                pendingPaystackOrderId = orderId,
            )
        }
    }

    override suspend fun clearPendingPaystack() {
        _preferences.update {
            it.copy(
                pendingPaystackReference = null,
                pendingPaystackOrderId = null,
            )
        }
    }
}
