package com.chowdash.core.supabase

import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.Favorite
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorSummary
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class SupabaseCatalogRepository(
    private val supabaseClient: SupabaseClient,
) : CatalogRepository {

    override suspend fun getPlatformSettings(): Result<PlatformSettings> = wrapSupabaseCall {
        supabaseClient.from("platform_settings")
            .select {
                filter { eq("id", 1) }
            }
            .decodeSingle<PlatformSettings>()
    }

    override suspend fun getDeliveryZones(): Result<List<DeliveryZone>> = wrapSupabaseCall {
        supabaseClient.from("delivery_zones")
            .select {
                filter { eq("is_active", true) }
                order("sort_order", Order.ASCENDING)
                order("id", Order.ASCENDING)
            }
            .decodeList<DeliveryZone>()
    }

    override suspend fun getCampusLocations(): Result<List<CampusLocation>> = wrapSupabaseCall {
        supabaseClient.from("campus_locations")
            .select {
                filter { eq("is_active", true) }
                order("sort_order", Order.ASCENDING)
                order("name", Order.ASCENDING)
            }
            .decodeList<CampusLocation>()
    }

    override suspend fun getVendors(): Result<List<VendorSummary>> = wrapSupabaseCall {
        supabaseClient.from("vendors")
            .select {
                filter {
                    eq("is_active", true)
                    eq("approval_status", "approved")
                }
                order("is_featured", Order.DESCENDING)
                order("rating_avg", Order.DESCENDING)
                order("name", Order.ASCENDING)
            }
            .decodeList<VendorSummary>()
    }

    override suspend fun getAllMenuItems(): Result<List<MenuItem>> = wrapSupabaseCall {
        supabaseClient.from("menu_items")
            .select {
                order("sort_order", Order.ASCENDING)
                order("id", Order.ASCENDING)
            }
            .decodeList<MenuItem>()
    }

    override suspend fun getVendorDetail(vendorId: Long): Result<VendorDetail> = wrapSupabaseCall {
        coroutineScope {
            val vendorDeferred = async {
                supabaseClient.from("vendors")
                    .select {
                        filter {
                            eq("id", vendorId)
                            eq("is_active", true)
                            eq("approval_status", "approved")
                        }
                    }
                    .decodeSingleOrNull<VendorSummary>()
            }
            val categoriesDeferred = async {
                supabaseClient.from("menu_categories")
                    .select {
                        filter {
                            eq("vendor_id", vendorId)
                            eq("is_active", true)
                        }
                        order("sort_order", Order.ASCENDING)
                        order("id", Order.ASCENDING)
                    }
                    .decodeList<MenuCategory>()
            }
            val itemsDeferred = async {
                supabaseClient.from("menu_items")
                    .select {
                        filter { eq("vendor_id", vendorId) }
                        order("sort_order", Order.ASCENDING)
                        order("id", Order.ASCENDING)
                    }
                    .decodeList<MenuItem>()
            }

            val vendor = vendorDeferred.await()
                ?: throw AppErrorException(AppError.Validation("Store not found or unavailable."))
            val categories = categoriesDeferred.await()
            val items = itemsDeferred.await()

            val optionGroups = if (items.isEmpty()) {
                emptyList()
            } else {
                supabaseClient.from("item_option_groups")
                    .select {
                        filter { isIn("menu_item_id", items.map { it.id }) }
                        order("sort_order", Order.ASCENDING)
                        order("id", Order.ASCENDING)
                    }
                    .decodeList<ItemOptionGroup>()
            }

            val options = if (optionGroups.isEmpty()) {
                emptyList()
            } else {
                supabaseClient.from("item_options")
                    .select {
                        filter { isIn("option_group_id", optionGroups.map { it.id }) }
                        order("sort_order", Order.ASCENDING)
                        order("id", Order.ASCENDING)
                    }
                    .decodeList<ItemOption>()
            }

            VendorDetail(
                vendor = vendor,
                categories = categories,
                items = items,
                optionGroupsByItemId = optionGroups.groupBy { it.menuItemId },
                optionsByGroupId = options.groupBy { it.optionGroupId },
            )
        }
    }

    override suspend fun getFavoriteVendorIds(): Result<Set<Long>> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull() ?: return@wrapSupabaseCall emptySet()
        supabaseClient.from("favorites")
            .select {
                filter { eq("customer_id", uid) }
            }
            .decodeList<Favorite>()
            .mapTo(linkedSetOf()) { it.vendorId }
    }

    override suspend fun setFavorite(vendorId: Long, isFavorite: Boolean): Result<Unit> =
        wrapSupabaseCall {
            val uid = supabaseClient.currentUserIdOrNull()
                ?: throw AppErrorException(AppError.Unauthorized("Please sign in to save favorite stores."))

            if (isFavorite) {
                supabaseClient.from("favorites").upsert(
                    FavoriteInsertRow(customerId = uid, vendorId = vendorId),
                ) {
                    onConflict = "customer_id,vendor_id"
                    ignoreDuplicates = true
                }
            } else {
                supabaseClient.from("favorites").delete {
                    filter {
                        eq("customer_id", uid)
                        eq("vendor_id", vendorId)
                    }
                }
            }
        }

    @Serializable
    private data class FavoriteInsertRow(
        @SerialName("customer_id") val customerId: String,
        @SerialName("vendor_id") val vendorId: Long,
    )
}
