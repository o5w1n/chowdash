package com.chowdash.core.supabase

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorPayoutLedgerEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class ApplyAsVendorRpcParams(
    @SerialName("p_name") val pName: String,
    @SerialName("p_slug") val pSlug: String,
    @SerialName("p_description") val pDescription: String?,
    @SerialName("p_category_tags") val pCategoryTags: List<String>,
    @SerialName("p_campus_location_id") val pCampusLocationId: Long?,
    @SerialName("p_address_notes") val pAddressNotes: String?,
    @SerialName("p_phone") val pPhone: String?,
)

data class ApplyAsVendorRequest(
    val name: String,
    val slug: String,
    val description: String? = null,
    val categoryTags: List<String> = emptyList(),
    val campusLocationId: Long? = null,
    val addressNotes: String? = null,
    val phone: String? = null,
) {
    fun toRpcParams(): ApplyAsVendorRpcParams = ApplyAsVendorRpcParams(
        pName = name.trim(),
        pSlug = slug.trim().lowercase(Locale.US),
        pDescription = description?.trim()?.takeIf { it.isNotEmpty() },
        pCategoryTags = categoryTags.mapNotNull { tag -> tag.trim().takeIf { it.isNotEmpty() } },
        pCampusLocationId = campusLocationId,
        pAddressNotes = addressNotes?.trim()?.takeIf { it.isNotEmpty() },
        pPhone = phone?.trim()?.takeIf { it.isNotEmpty() },
    )
}

@Serializable
data class VendorCancelOrderRpcParams(
    @SerialName("p_order_id") val pOrderId: Long,
    @SerialName("p_reason") val pReason: String?,
)

@Serializable
data class VendorRespondOrderRpcParams(
    @SerialName("p_order_id") val pOrderId: Long,
    @SerialName("p_accept") val pAccept: Boolean,
    @SerialName("p_reason") val pReason: String?,
)

@Serializable
data class VendorUpdateStatusRpcParams(
    @SerialName("p_order_id") val pOrderId: Long,
    @SerialName("p_next_status") val pNextStatus: String,
)

@Serializable
data class ConfirmPickupRpcParams(
    @SerialName("p_order_id") val pOrderId: Long,
    @SerialName("p_customer_code") val pCustomerCode: String,
    @SerialName("p_photo_path") val pPhotoPath: String?,
)

/**
 * Strictly allowlisted non-protected columns on `public.vendors`.
 * MUST NEVER include any of the 9 `guard_vendor_columns` fields.
 */
@Serializable
data class VendorProfileUpdatePatch(
    @SerialName("name") val name: String,
    @SerialName("description") val description: String?,
    @SerialName("category_tags") val categoryTags: List<String>,
    @SerialName("cover_image_url") val coverImageUrl: String?,
    @SerialName("logo_image_url") val logoImageUrl: String?,
    @SerialName("campus_location_id") val campusLocationId: Long?,
    @SerialName("address_notes") val addressNotes: String?,
    @SerialName("min_order_pesewas") val minOrderPesewas: Int,
    @SerialName("prep_time_min") val prepTimeMin: Int,
    @SerialName("prep_time_max") val prepTimeMax: Int,
) {
    fun normalized(): VendorProfileUpdatePatch = copy(
        name = name.trim(),
        description = description?.trim()?.takeIf { it.isNotEmpty() },
        categoryTags = categoryTags.mapNotNull { tag -> tag.trim().takeIf { it.isNotEmpty() } },
        coverImageUrl = coverImageUrl?.trim()?.takeIf { it.isNotEmpty() },
        logoImageUrl = logoImageUrl?.trim()?.takeIf { it.isNotEmpty() },
        addressNotes = addressNotes?.trim()?.takeIf { it.isNotEmpty() },
    )
}

data class MenuCategoryDraft(
    val name: String,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
)

data class MenuItemDraft(
    val categoryId: Long? = null,
    val name: String,
    val description: String? = null,
    val imageUrl: String? = null,
    val pricePesewas: Int,
    val isPopular: Boolean = false,
    val isAvailable: Boolean = true,
    val sortOrder: Int = 0,
)

data class OptionGroupDraft(
    val name: String,
    val isRequired: Boolean = false,
    val minSelect: Int = 0,
    val maxSelect: Int = 1,
    val sortOrder: Int = 0,
)

data class ItemOptionDraft(
    val name: String,
    val priceDeltaPesewas: Int = 0,
    val isDefault: Boolean = false,
    val isAvailable: Boolean = true,
    val sortOrder: Int = 0,
)

interface VendorRepository {
    suspend fun getManagedVendors(): Result<List<ManagedVendor>>

    suspend fun applyAsVendor(request: ApplyAsVendorRequest): Result<ManagedVendor>

    suspend fun updateVendorProfile(
        vendorId: Long,
        patch: VendorProfileUpdatePatch,
    ): Result<ManagedVendor>

    suspend fun setVendorOpen(vendorId: Long, isOpen: Boolean): Result<ManagedVendor>

    suspend fun getVendorOrders(vendorId: Long): Result<List<Order>>

    suspend fun getVendorOrderWithItems(orderId: Long): Result<OrderWithItems>

    fun observeVendorOrders(vendorId: Long): Flow<Order>

    suspend fun respondToOrder(
        orderId: Long,
        accept: Boolean,
        reason: String? = null,
    ): Result<Order>

    suspend fun updateOrderStatus(orderId: Long, nextStatus: OrderStatus): Result<Order>

    suspend fun cancelOrder(orderId: Long, reason: String): Result<Order>

    suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact>

    suspend fun confirmPickupOrder(orderId: Long, customerCode: String): Result<Order>

    suspend fun getVendorMenu(vendorId: Long): Result<VendorDetail>

    suspend fun createCategory(vendorId: Long, draft: MenuCategoryDraft): Result<MenuCategory>

    suspend fun updateCategory(categoryId: Long, draft: MenuCategoryDraft): Result<MenuCategory>

    suspend fun deleteCategory(categoryId: Long): Result<Unit>

    suspend fun createMenuItem(vendorId: Long, draft: MenuItemDraft): Result<MenuItem>

    suspend fun updateMenuItem(itemId: Long, draft: MenuItemDraft): Result<MenuItem>

    suspend fun setMenuItemAvailability(itemId: Long, isAvailable: Boolean): Result<MenuItem>

    suspend fun deleteMenuItem(itemId: Long): Result<Unit>

    suspend fun createOptionGroup(
        menuItemId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup>

    suspend fun updateOptionGroup(
        groupId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup>

    suspend fun deleteOptionGroup(groupId: Long): Result<Unit>

    suspend fun createOption(
        optionGroupId: Long,
        draft: ItemOptionDraft,
    ): Result<ItemOption>

    suspend fun updateOption(
        optionId: Long,
        draft: ItemOptionDraft,
    ): Result<ItemOption>

    suspend fun deleteOption(optionId: Long): Result<Unit>

    suspend fun getVendorPayoutLedger(vendorId: Long): Result<List<VendorPayoutLedgerEntry>>
}
