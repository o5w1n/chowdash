package com.chowdash.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlatformSettings(
    @SerialName("id") val id: Int = 1,
    @SerialName("default_commission_bps") val defaultCommissionBps: Int,
    @SerialName("service_fee_pesewas") val serviceFeePesewas: Int,
    @SerialName("rider_pay_share_bps") val riderPayShareBps: Int,
    @SerialName("max_cod_order_pesewas") val maxCodOrderPesewas: Int,
    @SerialName("rider_cash_limit_pesewas") val riderCashLimitPesewas: Int,
    @SerialName("currency") val currency: String = "GHS",
)

@Serializable
data class DeliveryZone(
    @SerialName("id") val id: Long,
    @SerialName("code") val code: String,
    @SerialName("name") val name: String,
    @SerialName("delivery_fee_pesewas") val deliveryFeePesewas: Int,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class CampusLocation(
    @SerialName("id") val id: Long,
    @SerialName("zone_id") val zoneId: Long,
    @SerialName("name") val name: String,
    @SerialName("location_type") val locationType: String,
    @SerialName("landmark_notes") val landmarkNotes: String? = null,
    @SerialName("lat") val lat: Double? = null,
    @SerialName("lng") val lng: Double? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class UserProfile(
    @SerialName("id") val id: String,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("phone") val phone: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("role") val role: String = "customer",
    @SerialName("default_location_id") val defaultLocationId: Long? = null,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class VendorSummary(
    @SerialName("id") val id: Long,
    @SerialName("name") val name: String,
    @SerialName("slug") val slug: String,
    @SerialName("description") val description: String? = null,
    @SerialName("category_tags") val categoryTags: List<String> = emptyList(),
    @SerialName("cover_image_url") val coverImageUrl: String? = null,
    @SerialName("logo_image_url") val logoImageUrl: String? = null,
    @SerialName("campus_location_id") val campusLocationId: Long? = null,
    @SerialName("address_notes") val addressNotes: String? = null,
    @SerialName("lat") val lat: Double? = null,
    @SerialName("lng") val lng: Double? = null,
    @SerialName("min_order_pesewas") val minOrderPesewas: Int = 0,
    @SerialName("prep_time_min") val prepTimeMin: Int = 15,
    @SerialName("prep_time_max") val prepTimeMax: Int = 30,
    @SerialName("is_featured") val isFeatured: Boolean = false,
    @SerialName("is_open") val isOpen: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("rating_avg") val ratingAvg: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
)

@Serializable
data class MenuCategory(
    @SerialName("id") val id: Long,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("name") val name: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class MenuItem(
    @SerialName("id") val id: Long,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("category_id") val categoryId: Long? = null,
    @SerialName("name") val name: String,
    @SerialName("description") val description: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("price_pesewas") val pricePesewas: Int,
    @SerialName("is_popular") val isPopular: Boolean = false,
    @SerialName("is_available") val isAvailable: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class ItemOptionGroup(
    @SerialName("id") val id: Long,
    @SerialName("menu_item_id") val menuItemId: Long,
    @SerialName("name") val name: String,
    @SerialName("is_required") val isRequired: Boolean = false,
    @SerialName("min_select") val minSelect: Int = 0,
    @SerialName("max_select") val maxSelect: Int = 1,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class ItemOption(
    @SerialName("id") val id: Long,
    @SerialName("option_group_id") val optionGroupId: Long,
    @SerialName("name") val name: String,
    @SerialName("price_delta_pesewas") val priceDeltaPesewas: Int = 0,
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("is_available") val isAvailable: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class Favorite(
    @SerialName("customer_id") val customerId: String,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class VendorDetail(
    val vendor: VendorSummary,
    val categories: List<MenuCategory>,
    val items: List<MenuItem>,
    val optionGroupsByItemId: Map<Long, List<ItemOptionGroup>>,
    val optionsByGroupId: Map<Long, List<ItemOption>>,
)
