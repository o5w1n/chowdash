package com.chowdash.vendor.fakes

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.ApprovalStatus
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItem
import com.chowdash.core.model.OrderItemOption
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.UserProfile
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorLedgerEntryType
import com.chowdash.core.model.VendorPayoutLedgerEntry
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.ApplyAsVendorRequest
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.ItemOptionDraft
import com.chowdash.core.supabase.MenuCategoryDraft
import com.chowdash.core.supabase.MenuItemDraft
import com.chowdash.core.supabase.OptionGroupDraft
import com.chowdash.core.supabase.StoragePathBuilder
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.core.supabase.VendorProfileUpdatePatch
import com.chowdash.core.supabase.VendorRepository
import com.chowdash.vendor.media.ImageCompressor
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

object VendorTestFixtures {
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
            name = "Student Center Terrace",
            locationType = "dining",
            landmarkNotes = "Upper courtyard",
            lat = 5.7603,
            lng = -0.1729,
            sortOrder = 2,
        ),
        CampusLocation(
            id = 3L,
            zoneId = 2L,
            name = "Cafeteria Pavilion",
            locationType = "dining",
            landmarkNotes = "Bay 2",
            lat = 5.7598,
            lng = -0.1733,
            sortOrder = 3,
        ),
    )

    val vendorUserProfile = UserProfile(
        id = "vendor-user-1",
        fullName = "Efua Mensah",
        phone = "0244112233",
        role = "vendor",
        defaultLocationId = 3L,
        isActive = true,
    )

    val approvedVendor = ManagedVendor(
        id = 10L,
        name = "Mama Efua Kitchen",
        slug = "mama-efua-kitchen",
        description = "Campus jollof, waakye, and grilled chicken",
        categoryTags = listOf("Rice", "Local", "Grill"),
        campusLocationId = 3L,
        addressNotes = "Cafeteria Pavilion Bay 2",
        lat = 5.7598,
        lng = -0.1733,
        minOrderPesewas = 2000,
        prepTimeMin = 15,
        prepTimeMax = 25,
        commissionBps = 1000,
        approvalStatus = ApprovalStatus.APPROVED,
        isOpen = true,
        isActive = true,
        ratingAvg = 4.8,
        ratingCount = 42,
        createdAt = "2026-11-25T10:00:00Z",
    )

    val suspendedVendor = approvedVendor.copy(
        id = 11L,
        name = "Paused Kitchen",
        slug = "paused-kitchen",
        isOpen = false,
        isActive = false,
        createdAt = "2026-11-24T10:00:00Z",
    )

    val pendingVendor = approvedVendor.copy(
        id = 12L,
        name = "Campus Waakye Spot",
        slug = "campus-waakye-spot",
        approvalStatus = ApprovalStatus.PENDING,
        isOpen = false,
        isActive = false,
        createdAt = "2026-11-28T10:00:00Z",
    )

    val rejectedVendor = approvedVendor.copy(
        id = 13L,
        name = "Night Bites Grill",
        slug = "night-bites-grill",
        approvalStatus = ApprovalStatus.REJECTED,
        rejectionReason = "Please clarify your campus stall location.",
        isOpen = false,
        isActive = false,
        createdAt = "2026-11-27T10:00:00Z",
    )

    val vendorSummary = VendorSummary(
        id = approvedVendor.id,
        name = approvedVendor.name,
        slug = approvedVendor.slug,
        description = approvedVendor.description,
        categoryTags = approvedVendor.categoryTags,
        coverImageUrl = approvedVendor.coverImageUrl,
        logoImageUrl = approvedVendor.logoImageUrl,
        campusLocationId = approvedVendor.campusLocationId,
        addressNotes = approvedVendor.addressNotes,
        lat = approvedVendor.lat,
        lng = approvedVendor.lng,
        minOrderPesewas = approvedVendor.minOrderPesewas,
        prepTimeMin = approvedVendor.prepTimeMin,
        prepTimeMax = approvedVendor.prepTimeMax,
        isFeatured = approvedVendor.isFeatured,
        isOpen = approvedVendor.isOpen,
        isActive = approvedVendor.isActive,
        ratingAvg = approvedVendor.ratingAvg,
        ratingCount = approvedVendor.ratingCount,
    )

    val categories = listOf(
        MenuCategory(id = 100L, vendorId = 10L, name = "Rice Dishes", sortOrder = 1, isActive = true),
        MenuCategory(id = 101L, vendorId = 10L, name = "Drinks", sortOrder = 2, isActive = true),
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

    val uncategorizedItem = MenuItem(
        id = 1002L,
        vendorId = 10L,
        categoryId = null,
        name = "Extra Shito Cup",
        description = "House pepper sauce",
        pricePesewas = 500,
        isPopular = false,
        isAvailable = true,
        sortOrder = 3,
    )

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

    val vendorMenuDetail = VendorDetail(
        vendor = vendorSummary,
        categories = categories,
        items = listOf(jollofItem, soboloItem, uncategorizedItem),
        optionGroupsByItemId = mapOf(1000L to listOf(proteinGroup)),
        optionsByGroupId = mapOf(500L to proteinOptions),
    )

    val placedOrder = Order(
        id = 701L,
        orderCode = "CD-2026-0701",
        customerId = "cust-1",
        vendorId = 10L,
        fulfillmentMode = FulfillmentMode.DELIVERY,
        paymentMethod = PaymentMethod.COD,
        paymentStatus = PaymentStatus.PENDING,
        status = OrderStatus.PLACED,
        campusLocationId = 1L,
        deliveryZoneId = 1L,
        deliveryLocationName = "Hostel Block A",
        deliveryNotes = "Call at gate",
        subtotalPesewas = 5000,
        deliveryFeePesewas = 500,
        serviceFeePesewas = 200,
        totalPesewas = 5700,
        commissionBps = 1000,
        commissionPesewas = 500,
        vendorNetPesewas = 4500,
        placedAt = "2026-11-30T18:00:00Z",
        createdAt = "2026-11-30T18:00:00Z",
    )

    val preparingOrder = placedOrder.copy(
        id = 702L,
        orderCode = "CD-2026-0702",
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PAID,
        status = OrderStatus.PREPARING,
        createdAt = "2026-11-30T17:50:00Z",
    )

    val readyPickupOrder = placedOrder.copy(
        id = 703L,
        orderCode = "CD-2026-0703",
        fulfillmentMode = FulfillmentMode.PICKUP,
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PAID,
        status = OrderStatus.READY_FOR_PICKUP,
        deliveryFeePesewas = 0,
        totalPesewas = 5200,
        createdAt = "2026-11-30T17:40:00Z",
    )

    val deliveredOrder = placedOrder.copy(
        id = 704L,
        orderCode = "CD-2026-0704",
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PAID,
        status = OrderStatus.DELIVERED,
        deliveredAt = "2026-11-30T17:30:00Z",
        createdAt = "2026-11-30T17:00:00Z",
    )

    val pendingPaymentOrder = placedOrder.copy(
        id = 705L,
        orderCode = "CD-2026-0705",
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.PENDING,
        status = OrderStatus.PENDING_PAYMENT,
        createdAt = "2026-11-30T18:05:00Z",
    )

    val paymentFailedOrder = placedOrder.copy(
        id = 706L,
        orderCode = "CD-2026-0706",
        paymentMethod = PaymentMethod.MOMO,
        paymentStatus = PaymentStatus.FAILED,
        status = OrderStatus.PAYMENT_FAILED,
        createdAt = "2026-11-30T18:04:00Z",
    )

    val sampleOrderWithItems = OrderWithItems(
        order = placedOrder,
        vendorName = approvedVendor.name,
        vendorLat = approvedVendor.lat,
        vendorLng = approvedVendor.lng,
        items = listOf(
            OrderItemWithOptions(
                item = OrderItem(
                    id = 9001L,
                    orderId = placedOrder.id,
                    menuItemId = jollofItem.id,
                    itemName = jollofItem.name,
                    unitPricePesewas = 4000,
                    quantity = 1,
                    lineTotalPesewas = 4000,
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

    val activeOrderContact = ActiveOrderContact(
        orderId = placedOrder.id,
        firstName = "Kwame",
        phone = "0241234567",
    )

    val payoutLedgerEntries = listOf(
        VendorPayoutLedgerEntry(
            id = 1L,
            vendorId = 10L,
            orderId = 704L,
            entryType = VendorLedgerEntryType.ORDER_EARNING,
            amountPesewas = 4500,
            note = "Order CD-2026-0704",
            createdAt = "2026-11-30T17:30:00Z",
        ),
        VendorPayoutLedgerEntry(
            id = 2L,
            vendorId = 10L,
            orderId = null,
            entryType = VendorLedgerEntryType.PAYOUT_SETTLED,
            amountPesewas = -2000,
            note = "Weekly MoMo payout",
            createdAt = "2026-11-30T18:00:00Z",
        ),
    )
}

class FakeAuthRepository(
    initialSessionState: AuthSessionState = AuthSessionState.UNAUTHENTICATED,
    var currentUid: String? = if (initialSessionState == AuthSessionState.AUTHENTICATED) {
        VendorTestFixtures.vendorUserProfile.id
    } else {
        null
    },
    var currentProfile: UserProfile? = if (initialSessionState == AuthSessionState.AUTHENTICATED) {
        VendorTestFixtures.vendorUserProfile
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
        profile: UserProfile? = currentProfile,
    ) {
        currentUid = if (state == AuthSessionState.AUTHENTICATED) {
            uid ?: VendorTestFixtures.vendorUserProfile.id
        } else {
            null
        }
        currentProfile = if (state == AuthSessionState.AUTHENTICATED) {
            profile ?: VendorTestFixtures.vendorUserProfile
        } else {
            null
        }
        _sessionStatus.value = state
    }

    override suspend fun currentUserId(): String? = currentUid

    override suspend fun signIn(email: String, password: String): Result<Unit> {
        signInCalls += SignInCall(email, password)
        signInError?.let { return Result.failure(it) }
        val uid = currentUid ?: VendorTestFixtures.vendorUserProfile.id
        currentUid = uid
        if (currentProfile == null) {
            currentProfile = VendorTestFixtures.vendorUserProfile.copy(id = uid)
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
            _sessionStatus.value = AuthSessionState.UNAUTHENTICATED
            return Result.success(Unit)
        }
        val uid = currentUid ?: "vendor-user-new"
        currentUid = uid
        currentProfile = UserProfile(
            id = uid,
            fullName = fullName.trim().takeIf { it.isNotEmpty() },
            phone = phone.trim().takeIf { it.isNotEmpty() },
            role = "vendor",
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
    var platformSettings: PlatformSettings = VendorTestFixtures.platformSettings
    var deliveryZones: List<DeliveryZone> = VendorTestFixtures.deliveryZones
    var campusLocations: List<CampusLocation> = VendorTestFixtures.campusLocations
    var vendors: List<VendorSummary> = listOf(VendorTestFixtures.vendorSummary)
    var menuItems: List<MenuItem> = VendorTestFixtures.vendorMenuDetail.items
    var vendorDetailsById: MutableMap<Long, VendorDetail> = mutableMapOf(
        VendorTestFixtures.approvedVendor.id to VendorTestFixtures.vendorMenuDetail,
    )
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

class FakeVendorRepository : VendorRepository {
    var managedVendors: MutableList<ManagedVendor> = mutableListOf(VendorTestFixtures.approvedVendor)
    var orders: MutableList<Order> = mutableListOf(
        VendorTestFixtures.placedOrder,
        VendorTestFixtures.preparingOrder,
        VendorTestFixtures.readyPickupOrder,
        VendorTestFixtures.deliveredOrder,
    )
    var orderWithItemsById: MutableMap<Long, OrderWithItems> = mutableMapOf(
        VendorTestFixtures.placedOrder.id to VendorTestFixtures.sampleOrderWithItems,
    )
    var activeContactsByOrderId: MutableMap<Long, ActiveOrderContact> = mutableMapOf(
        VendorTestFixtures.placedOrder.id to VendorTestFixtures.activeOrderContact,
    )
    var menuByVendorId: MutableMap<Long, VendorDetail> = mutableMapOf(
        VendorTestFixtures.approvedVendor.id to VendorTestFixtures.vendorMenuDetail,
    )
    var payoutLedgerByVendorId: MutableMap<Long, List<VendorPayoutLedgerEntry>> = mutableMapOf(
        VendorTestFixtures.approvedVendor.id to VendorTestFixtures.payoutLedgerEntries,
    )

    var expectedPickupPin: String = "4821"
    var confirmPickupResultOverride: ((Long, String) -> Result<Order>)? = null

    var getManagedVendorsError: Throwable? = null
    var applyAsVendorError: Throwable? = null
    var updateVendorProfileError: Throwable? = null
    var setVendorOpenError: Throwable? = null
    var getVendorOrdersError: Throwable? = null
    var getVendorOrderWithItemsError: Throwable? = null
    var respondToOrderError: Throwable? = null
    var updateOrderStatusError: Throwable? = null
    var cancelOrderError: Throwable? = null
    var getActiveOrderContactError: Throwable? = null
    var confirmPickupOrderError: Throwable? = null
    var getVendorMenuError: Throwable? = null
    var createCategoryError: Throwable? = null
    var updateCategoryError: Throwable? = null
    var deleteCategoryError: Throwable? = null
    var createMenuItemError: Throwable? = null
    var updateMenuItemError: Throwable? = null
    var setMenuItemAvailabilityError: Throwable? = null
    var deleteMenuItemError: Throwable? = null
    var createOptionGroupError: Throwable? = null
    var updateOptionGroupError: Throwable? = null
    var deleteOptionGroupError: Throwable? = null
    var createOptionError: Throwable? = null
    var updateOptionError: Throwable? = null
    var deleteOptionError: Throwable? = null
    var getVendorPayoutLedgerError: Throwable? = null

    val applyRequests = mutableListOf<ApplyAsVendorRequest>()
    val profilePatches = mutableListOf<Pair<Long, VendorProfileUpdatePatch>>()
    val setVendorOpenCalls = mutableListOf<Pair<Long, Boolean>>()
    val respondToOrderCalls = mutableListOf<Triple<Long, Boolean, String?>>()
    val updateOrderStatusCalls = mutableListOf<Pair<Long, OrderStatus>>()
    val cancelOrderCalls = mutableListOf<Pair<Long, String>>()
    val confirmPickupCalls = mutableListOf<Pair<Long, String>>()

    private var nextId = 2000L
    private val orderUpdates = MutableSharedFlow<Order>(extraBufferCapacity = 32)

    suspend fun emitOrder(order: Order) {
        orderUpdates.emit(order)
    }

    override suspend fun getManagedVendors(): Result<List<ManagedVendor>> =
        getManagedVendorsError?.let { Result.failure(it) } ?: Result.success(managedVendors.toList())

    override suspend fun applyAsVendor(request: ApplyAsVendorRequest): Result<ManagedVendor> {
        applyRequests += request
        applyAsVendorError?.let { return Result.failure(it) }
        val created = ManagedVendor(
            id = ++nextId,
            name = request.name.trim(),
            slug = request.slug.trim().lowercase(),
            description = request.description?.trim()?.takeIf { it.isNotEmpty() },
            categoryTags = request.categoryTags,
            campusLocationId = request.campusLocationId,
            addressNotes = request.addressNotes?.trim()?.takeIf { it.isNotEmpty() },
            approvalStatus = ApprovalStatus.PENDING,
            isOpen = false,
            isActive = false,
            createdAt = "2026-11-30T19:00:00Z",
        )
        managedVendors.add(0, created)
        return Result.success(created)
    }

    override suspend fun updateVendorProfile(
        vendorId: Long,
        patch: VendorProfileUpdatePatch,
    ): Result<ManagedVendor> {
        profilePatches += vendorId to patch
        updateVendorProfileError?.let { return Result.failure(it) }
        val existing = managedVendors.firstOrNull { it.id == vendorId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Vendor not found.")))
        val normalized = patch.normalized()
        val updated = existing.copy(
            name = normalized.name,
            description = normalized.description,
            categoryTags = normalized.categoryTags,
            coverImageUrl = normalized.coverImageUrl,
            logoImageUrl = normalized.logoImageUrl,
            campusLocationId = normalized.campusLocationId,
            addressNotes = normalized.addressNotes,
            minOrderPesewas = normalized.minOrderPesewas,
            prepTimeMin = normalized.prepTimeMin,
            prepTimeMax = normalized.prepTimeMax,
        )
        managedVendors = managedVendors.map { if (it.id == vendorId) updated else it }.toMutableList()
        return Result.success(updated)
    }

    override suspend fun setVendorOpen(vendorId: Long, isOpen: Boolean): Result<ManagedVendor> {
        setVendorOpenCalls += vendorId to isOpen
        setVendorOpenError?.let { return Result.failure(it) }
        val existing = managedVendors.firstOrNull { it.id == vendorId }
            ?: return Result.failure(AppErrorException(AppError.Validation("Vendor not found.")))
        val updated = existing.copy(isOpen = isOpen)
        managedVendors = managedVendors.map { if (it.id == vendorId) updated else it }.toMutableList()
        return Result.success(updated)
    }

    override suspend fun getVendorOrders(vendorId: Long): Result<List<Order>> =
        getVendorOrdersError?.let { Result.failure(it) }
            ?: Result.success(orders.filter { it.vendorId == vendorId })

    override suspend fun getVendorOrderWithItems(orderId: Long): Result<OrderWithItems> {
        getVendorOrderWithItemsError?.let { return Result.failure(it) }
        val found = orderWithItemsById[orderId]
            ?: orders.firstOrNull { it.id == orderId }?.let {
                OrderWithItems(order = it, vendorName = VendorTestFixtures.approvedVendor.name, items = emptyList())
            }
            ?: return Result.failure(AppErrorException(AppError.Validation("Order not found.")))
        return Result.success(found)
    }

    override fun observeVendorOrders(vendorId: Long): Flow<Order> = orderUpdates.asSharedFlow()

    override suspend fun respondToOrder(
        orderId: Long,
        accept: Boolean,
        reason: String?,
    ): Result<Order> {
        respondToOrderCalls += Triple(orderId, accept, reason)
        respondToOrderError?.let { return Result.failure(it) }
        val nextStatus = if (accept) OrderStatus.ACCEPTED else OrderStatus.CANCELLED
        return updateOrderInStore(orderId) { order ->
            order.copy(
                status = nextStatus,
                cancelReason = if (accept) order.cancelReason else reason,
            )
        }
    }

    override suspend fun updateOrderStatus(orderId: Long, nextStatus: OrderStatus): Result<Order> {
        updateOrderStatusCalls += orderId to nextStatus
        updateOrderStatusError?.let { return Result.failure(it) }
        return updateOrderInStore(orderId) { it.copy(status = nextStatus) }
    }

    override suspend fun cancelOrder(orderId: Long, reason: String): Result<Order> {
        cancelOrderCalls += orderId to reason
        cancelOrderError?.let { return Result.failure(it) }
        return updateOrderInStore(orderId) {
            it.copy(status = OrderStatus.CANCELLED, cancelReason = reason)
        }
    }

    override suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact> {
        getActiveOrderContactError?.let { return Result.failure(it) }
        val contact = activeContactsByOrderId[orderId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Customer contact unavailable.")))
        return Result.success(contact)
    }

    override suspend fun confirmPickupOrder(orderId: Long, customerCode: String): Result<Order> {
        confirmPickupCalls += orderId to customerCode
        confirmPickupResultOverride?.let { return it(orderId, customerCode) }
        confirmPickupOrderError?.let { return Result.failure(it) }
        return updateOrderInStore(orderId) { order ->
            if (customerCode.trim() == expectedPickupPin) {
                order.copy(status = OrderStatus.DELIVERED)
            } else {
                // Mirrors Phase 1 RPC behavior: HTTP 200 with unchanged status on wrong PIN
                order
            }
        }
    }

    override suspend fun getVendorMenu(vendorId: Long): Result<VendorDetail> {
        getVendorMenuError?.let { return Result.failure(it) }
        val detail = menuByVendorId[vendorId]
            ?: return Result.failure(AppErrorException(AppError.Validation("Vendor menu not found.")))
        return Result.success(detail)
    }

    override suspend fun createCategory(vendorId: Long, draft: MenuCategoryDraft): Result<MenuCategory> {
        createCategoryError?.let { return Result.failure(it) }
        val created = MenuCategory(
            id = ++nextId,
            vendorId = vendorId,
            name = draft.name.trim(),
            sortOrder = draft.sortOrder,
            isActive = draft.isActive,
        )
        menuByVendorId[vendorId]?.let { detail ->
            menuByVendorId[vendorId] = detail.copy(categories = detail.categories + created)
        }
        return Result.success(created)
    }

    override suspend fun updateCategory(categoryId: Long, draft: MenuCategoryDraft): Result<MenuCategory> {
        updateCategoryError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val existing = detail.categories.firstOrNull { it.id == categoryId } ?: continue
            val updated = existing.copy(
                name = draft.name.trim(),
                sortOrder = draft.sortOrder,
                isActive = draft.isActive,
            )
            menuByVendorId[vendorId] = detail.copy(
                categories = detail.categories.map { if (it.id == categoryId) updated else it },
            )
            return Result.success(updated)
        }
        return Result.failure(AppErrorException(AppError.Validation("Category not found.")))
    }

    override suspend fun deleteCategory(categoryId: Long): Result<Unit> {
        deleteCategoryError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            if (detail.categories.none { it.id == categoryId }) continue
            menuByVendorId[vendorId] = detail.copy(
                categories = detail.categories.filterNot { it.id == categoryId },
                items = detail.items.map { item ->
                    if (item.categoryId == categoryId) item.copy(categoryId = null) else item
                },
            )
            return Result.success(Unit)
        }
        return Result.success(Unit)
    }

    override suspend fun createMenuItem(vendorId: Long, draft: MenuItemDraft): Result<MenuItem> {
        createMenuItemError?.let { return Result.failure(it) }
        val created = MenuItem(
            id = ++nextId,
            vendorId = vendorId,
            categoryId = draft.categoryId,
            name = draft.name.trim(),
            description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
            imageUrl = draft.imageUrl,
            pricePesewas = draft.pricePesewas,
            isPopular = draft.isPopular,
            isAvailable = draft.isAvailable,
            sortOrder = draft.sortOrder,
        )
        menuByVendorId[vendorId]?.let { detail ->
            menuByVendorId[vendorId] = detail.copy(items = detail.items + created)
        }
        return Result.success(created)
    }

    override suspend fun updateMenuItem(itemId: Long, draft: MenuItemDraft): Result<MenuItem> {
        updateMenuItemError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val existing = detail.items.firstOrNull { it.id == itemId } ?: continue
            val updated = existing.copy(
                categoryId = draft.categoryId,
                name = draft.name.trim(),
                description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                imageUrl = draft.imageUrl,
                pricePesewas = draft.pricePesewas,
                isPopular = draft.isPopular,
                isAvailable = draft.isAvailable,
                sortOrder = draft.sortOrder,
            )
            menuByVendorId[vendorId] = detail.copy(
                items = detail.items.map { if (it.id == itemId) updated else it },
            )
            return Result.success(updated)
        }
        return Result.failure(AppErrorException(AppError.Validation("Menu item not found.")))
    }

    override suspend fun setMenuItemAvailability(itemId: Long, isAvailable: Boolean): Result<MenuItem> {
        setMenuItemAvailabilityError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val existing = detail.items.firstOrNull { it.id == itemId } ?: continue
            val updated = existing.copy(isAvailable = isAvailable)
            menuByVendorId[vendorId] = detail.copy(
                items = detail.items.map { if (it.id == itemId) updated else it },
            )
            return Result.success(updated)
        }
        return Result.failure(AppErrorException(AppError.Validation("Menu item not found.")))
    }

    override suspend fun deleteMenuItem(itemId: Long): Result<Unit> {
        deleteMenuItemError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            if (detail.items.none { it.id == itemId }) continue
            menuByVendorId[vendorId] = detail.copy(
                items = detail.items.filterNot { it.id == itemId },
                optionGroupsByItemId = detail.optionGroupsByItemId - itemId,
            )
            return Result.success(Unit)
        }
        return Result.success(Unit)
    }

    override suspend fun createOptionGroup(
        menuItemId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup> {
        createOptionGroupError?.let { return Result.failure(it) }
        val created = ItemOptionGroup(
            id = ++nextId,
            menuItemId = menuItemId,
            name = draft.name.trim(),
            isRequired = draft.isRequired,
            minSelect = draft.minSelect,
            maxSelect = draft.maxSelect,
            sortOrder = draft.sortOrder,
        )
        for ((vendorId, detail) in menuByVendorId) {
            if (detail.items.none { it.id == menuItemId }) continue
            val updatedGroups = detail.optionGroupsByItemId.toMutableMap()
            updatedGroups[menuItemId] = (updatedGroups[menuItemId].orEmpty()) + created
            menuByVendorId[vendorId] = detail.copy(optionGroupsByItemId = updatedGroups)
            break
        }
        return Result.success(created)
    }

    override suspend fun updateOptionGroup(
        groupId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup> {
        updateOptionGroupError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val entry = detail.optionGroupsByItemId.entries.firstOrNull { (_, groups) ->
                groups.any { it.id == groupId }
            } ?: continue
            val existing = entry.value.first { it.id == groupId }
            val updated = existing.copy(
                name = draft.name.trim(),
                isRequired = draft.isRequired,
                minSelect = draft.minSelect,
                maxSelect = draft.maxSelect,
                sortOrder = draft.sortOrder,
            )
            val updatedMap = detail.optionGroupsByItemId.toMutableMap()
            updatedMap[entry.key] = entry.value.map { if (it.id == groupId) updated else it }
            menuByVendorId[vendorId] = detail.copy(optionGroupsByItemId = updatedMap)
            return Result.success(updated)
        }
        return Result.failure(AppErrorException(AppError.Validation("Option group not found.")))
    }

    override suspend fun deleteOptionGroup(groupId: Long): Result<Unit> {
        deleteOptionGroupError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val entry = detail.optionGroupsByItemId.entries.firstOrNull { (_, groups) ->
                groups.any { it.id == groupId }
            } ?: continue
            val updatedMap = detail.optionGroupsByItemId.toMutableMap()
            updatedMap[entry.key] = entry.value.filterNot { it.id == groupId }
            menuByVendorId[vendorId] = detail.copy(
                optionGroupsByItemId = updatedMap,
                optionsByGroupId = detail.optionsByGroupId - groupId,
            )
            return Result.success(Unit)
        }
        return Result.success(Unit)
    }

    override suspend fun createOption(
        optionGroupId: Long,
        draft: ItemOptionDraft,
    ): Result<ItemOption> {
        createOptionError?.let { return Result.failure(it) }
        val created = ItemOption(
            id = ++nextId,
            optionGroupId = optionGroupId,
            name = draft.name.trim(),
            priceDeltaPesewas = draft.priceDeltaPesewas,
            isDefault = draft.isDefault,
            isAvailable = draft.isAvailable,
            sortOrder = draft.sortOrder,
        )
        for ((vendorId, detail) in menuByVendorId) {
            val hasGroup = detail.optionGroupsByItemId.values.flatten().any { it.id == optionGroupId }
            if (!hasGroup) continue
            val updatedOptions = detail.optionsByGroupId.toMutableMap()
            updatedOptions[optionGroupId] = (updatedOptions[optionGroupId].orEmpty()) + created
            menuByVendorId[vendorId] = detail.copy(optionsByGroupId = updatedOptions)
            break
        }
        return Result.success(created)
    }

    override suspend fun updateOption(optionId: Long, draft: ItemOptionDraft): Result<ItemOption> {
        updateOptionError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val entry = detail.optionsByGroupId.entries.firstOrNull { (_, options) ->
                options.any { it.id == optionId }
            } ?: continue
            val existing = entry.value.first { it.id == optionId }
            val updated = existing.copy(
                name = draft.name.trim(),
                priceDeltaPesewas = draft.priceDeltaPesewas,
                isDefault = draft.isDefault,
                isAvailable = draft.isAvailable,
                sortOrder = draft.sortOrder,
            )
            val updatedMap = detail.optionsByGroupId.toMutableMap()
            updatedMap[entry.key] = entry.value.map { if (it.id == optionId) updated else it }
            menuByVendorId[vendorId] = detail.copy(optionsByGroupId = updatedMap)
            return Result.success(updated)
        }
        return Result.failure(AppErrorException(AppError.Validation("Option not found.")))
    }

    override suspend fun deleteOption(optionId: Long): Result<Unit> {
        deleteOptionError?.let { return Result.failure(it) }
        for ((vendorId, detail) in menuByVendorId) {
            val entry = detail.optionsByGroupId.entries.firstOrNull { (_, options) ->
                options.any { it.id == optionId }
            } ?: continue
            val updatedMap = detail.optionsByGroupId.toMutableMap()
            updatedMap[entry.key] = entry.value.filterNot { it.id == optionId }
            menuByVendorId[vendorId] = detail.copy(optionsByGroupId = updatedMap)
            return Result.success(Unit)
        }
        return Result.success(Unit)
    }

    override suspend fun getVendorPayoutLedger(vendorId: Long): Result<List<VendorPayoutLedgerEntry>> =
        getVendorPayoutLedgerError?.let { Result.failure(it) }
            ?: Result.success(payoutLedgerByVendorId[vendorId].orEmpty())

    private fun updateOrderInStore(orderId: Long, transform: (Order) -> Order): Result<Order> {
        val existing = orders.firstOrNull { it.id == orderId }
            ?: orderWithItemsById[orderId]?.order
            ?: return Result.failure(AppErrorException(AppError.Validation("Order not found.")))
        val updated = transform(existing)
        orders = orders.map { if (it.id == orderId) updated else it }.toMutableList()
        orderWithItemsById[orderId]?.let { existingWithItems ->
            orderWithItemsById[orderId] = existingWithItems.copy(order = updated)
        }
        return Result.success(updated)
    }
}

class FakeStorageRepository : StorageRepository {
    data class UploadCall(
        val vendorId: Long,
        val relativePath: String,
        val bytes: ByteArray,
        val contentType: String,
    )

    val uploadCalls = mutableListOf<UploadCall>()
    var uploadError: Throwable? = null
    var baseUrl: String = "https://cdn.chowdash.test/public-assets"

    override suspend fun uploadVendorAsset(
        vendorId: Long,
        relativePath: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploadCalls += UploadCall(vendorId, relativePath, bytes, contentType)
        uploadError?.let { return Result.failure(it) }
        val path = runCatching {
            StoragePathBuilder.buildVendorAssetPath(vendorId, relativePath)
        }.getOrElse { error ->
            return Result.failure(AppErrorException(AppError.Validation(error.message ?: "Invalid path."), error))
        }
        return Result.success("$baseUrl/$path")
    }

    override suspend fun uploadDeliveryProof(
        orderId: Long,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploadError?.let { return Result.failure(it) }
        val path = runCatching {
            StoragePathBuilder.buildDeliveryProofPath(orderId, fileName)
        }.getOrElse { error ->
            return Result.failure(AppErrorException(AppError.Validation(error.message ?: "Invalid path."), error))
        }
        return Result.success(path)
    }
}

class FakeImageCompressor : ImageCompressor {
    data class CompressCall(
        val uriString: String,
        val maxDimensionPx: Int,
        val quality: Int,
    )

    val calls = mutableListOf<CompressCall>()
    var result: Result<ByteArray> = Result.success(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02))

    override suspend fun compressUriToJpeg(
        uriString: String,
        maxDimensionPx: Int,
        quality: Int,
    ): Result<ByteArray> {
        calls += CompressCall(uriString, maxDimensionPx, quality)
        return result
    }
}
