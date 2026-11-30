package com.chowdash.core.supabase

import com.chowdash.core.model.ActiveOrderContact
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
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorPayoutLedgerEntry
import com.chowdash.core.model.VendorStaffMembership
import com.chowdash.core.model.VendorSummary
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order as PostgrestOrder
import io.github.jan.supabase.postgrest.query.filter.FilterOperation
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.decodeRecord
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

class SupabaseVendorRepository(
    private val supabaseClient: SupabaseClient,
) : VendorRepository {

    override suspend fun getManagedVendors(): Result<List<ManagedVendor>> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull()
            ?: throw AppErrorException(AppError.Unauthorized("Please sign in to manage your store."))

        val memberships = supabaseClient.from("vendor_staff")
            .select {
                filter { eq("user_id", uid) }
            }
            .decodeList<VendorStaffMembership>()

        val vendorIds = memberships.map { it.vendorId }.distinct()
        if (vendorIds.isEmpty()) {
            return@wrapSupabaseCall emptyList()
        }

        supabaseClient.from("vendors")
            .select {
                filter { isIn("id", vendorIds) }
                order("created_at", PostgrestOrder.DESCENDING)
                order("id", PostgrestOrder.DESCENDING)
            }
            .decodeList<ManagedVendor>()
    }

    override suspend fun applyAsVendor(request: ApplyAsVendorRequest): Result<ManagedVendor> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("apply_as_vendor", request.toRpcParams())
                .decodeAs<ManagedVendor>()
        }

    override suspend fun updateVendorProfile(
        vendorId: Long,
        patch: VendorProfileUpdatePatch,
    ): Result<ManagedVendor> = wrapSupabaseCall {
        supabaseClient.from("vendors")
            .update(patch.normalized()) {
                filter { eq("id", vendorId) }
                select()
            }
            .decodeSingle<ManagedVendor>()
    }

    override suspend fun setVendorOpen(vendorId: Long, isOpen: Boolean): Result<ManagedVendor> =
        wrapSupabaseCall {
            supabaseClient.from("vendors")
                .update(VendorOpenPatch(isOpen = isOpen)) {
                    filter { eq("id", vendorId) }
                    select()
                }
                .decodeSingle<ManagedVendor>()
        }

    override suspend fun getVendorOrders(vendorId: Long): Result<List<Order>> = wrapSupabaseCall {
        supabaseClient.from("orders")
            .select {
                filter { eq("vendor_id", vendorId) }
                order("created_at", PostgrestOrder.DESCENDING)
                order("id", PostgrestOrder.DESCENDING)
            }
            .decodeList<Order>()
    }

    override suspend fun getVendorOrderWithItems(orderId: Long): Result<OrderWithItems> =
        wrapSupabaseCall {
            val order = supabaseClient.from("orders")
                .select {
                    filter { eq("id", orderId) }
                }
                .decodeSingleOrNull<Order>()
                ?: throw AppErrorException(AppError.Validation("Order not found."))

            coroutineScope {
                val vendorDeferred = async {
                    supabaseClient.from("vendors")
                        .select(columns = Columns.list("name", "lat", "lng")) {
                            filter { eq("id", order.vendorId) }
                        }
                        .decodeSingleOrNull<VendorPinProjection>()
                }
                val itemsDeferred = async {
                    supabaseClient.from("order_items")
                        .select {
                            filter { eq("order_id", orderId) }
                            order("id", PostgrestOrder.ASCENDING)
                        }
                        .decodeList<OrderItem>()
                }

                val vendor = vendorDeferred.await()
                val items = itemsDeferred.await()

                val options = if (items.isEmpty()) {
                    emptyList()
                } else {
                    supabaseClient.from("order_item_options")
                        .select {
                            filter { isIn("order_item_id", items.map { it.id }) }
                            order("id", PostgrestOrder.ASCENDING)
                        }
                        .decodeList<OrderItemOption>()
                }

                val optionsByItemId = options.groupBy { it.orderItemId }
                OrderWithItems(
                    order = order,
                    vendorName = vendor?.name,
                    vendorLat = vendor?.lat,
                    vendorLng = vendor?.lng,
                    items = items.map { item ->
                        OrderItemWithOptions(
                            item = item,
                            options = optionsByItemId[item.id].orEmpty(),
                        )
                    },
                )
            }
        }

    override fun observeVendorOrders(vendorId: Long): Flow<Order> =
        supabaseClient.observePostgresTable<PostgresAction, Order>(
            channelTopic = "vendor-orders:$vendorId-${UUID.randomUUID()}",
            filterBuilder = {
                table = "orders"
                filter(FilterOperation("vendor_id", FilterOperator.EQ, vendorId))
            },
            mapper = { action ->
                when (action) {
                    is PostgresAction.Insert -> action.decodeRecord<Order>()
                    is PostgresAction.Update -> action.decodeRecord<Order>()
                    else -> null
                }
            },
        )

    override suspend fun respondToOrder(
        orderId: Long,
        accept: Boolean,
        reason: String?,
    ): Result<Order> = wrapSupabaseCall {
        supabaseClient.postgrest
            .rpc(
                "vendor_respond_order",
                VendorRespondOrderRpcParams(
                    pOrderId = orderId,
                    pAccept = accept,
                    pReason = reason?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
            .decodeAs<Order>()
    }

    override suspend fun updateOrderStatus(
        orderId: Long,
        nextStatus: OrderStatus,
    ): Result<Order> = wrapSupabaseCall {
        supabaseClient.postgrest
            .rpc(
                "vendor_update_order_status",
                VendorUpdateStatusRpcParams(
                    pOrderId = orderId,
                    pNextStatus = nextStatus.wireValue,
                ),
            )
            .decodeAs<Order>()
    }

    override suspend fun cancelOrder(orderId: Long, reason: String): Result<Order> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc(
                    "vendor_cancel_order",
                    VendorCancelOrderRpcParams(
                        pOrderId = orderId,
                        pReason = reason.trim().takeIf { it.isNotEmpty() },
                    ),
                )
                .decodeAs<Order>()
        }

    override suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("get_active_order_contact", VendorOrderIdRpcParams(pOrderId = orderId))
                .decodeAs<ActiveOrderContact>()
        }

    override suspend fun confirmPickupOrder(orderId: Long, customerCode: String): Result<Order> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc(
                    "confirm_delivery",
                    ConfirmPickupRpcParams(
                        pOrderId = orderId,
                        pCustomerCode = customerCode.trim(),
                        pPhotoPath = null,
                    ),
                )
                .decodeAs<Order>()
        }

    override suspend fun getVendorMenu(vendorId: Long): Result<VendorDetail> = wrapSupabaseCall {
        coroutineScope {
            val vendorDeferred = async {
                supabaseClient.from("vendors")
                    .select {
                        filter { eq("id", vendorId) }
                    }
                    .decodeSingleOrNull<VendorSummary>()
            }
            val categoriesDeferred = async {
                supabaseClient.from("menu_categories")
                    .select {
                        filter { eq("vendor_id", vendorId) }
                        order("sort_order", PostgrestOrder.ASCENDING)
                        order("id", PostgrestOrder.ASCENDING)
                    }
                    .decodeList<MenuCategory>()
            }
            val itemsDeferred = async {
                supabaseClient.from("menu_items")
                    .select {
                        filter { eq("vendor_id", vendorId) }
                        order("sort_order", PostgrestOrder.ASCENDING)
                        order("id", PostgrestOrder.ASCENDING)
                    }
                    .decodeList<MenuItem>()
            }

            val vendor = vendorDeferred.await()
                ?: throw AppErrorException(AppError.Validation("Store not found."))
            val categories = categoriesDeferred.await()
            val items = itemsDeferred.await()

            val optionGroups = if (items.isEmpty()) {
                emptyList()
            } else {
                supabaseClient.from("item_option_groups")
                    .select {
                        filter { isIn("menu_item_id", items.map { it.id }) }
                        order("sort_order", PostgrestOrder.ASCENDING)
                        order("id", PostgrestOrder.ASCENDING)
                    }
                    .decodeList<ItemOptionGroup>()
            }

            val options = if (optionGroups.isEmpty()) {
                emptyList()
            } else {
                supabaseClient.from("item_options")
                    .select {
                        filter { isIn("option_group_id", optionGroups.map { it.id }) }
                        order("sort_order", PostgrestOrder.ASCENDING)
                        order("id", PostgrestOrder.ASCENDING)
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

    override suspend fun createCategory(
        vendorId: Long,
        draft: MenuCategoryDraft,
    ): Result<MenuCategory> = wrapSupabaseCall {
        supabaseClient.from("menu_categories")
            .insert(
                MenuCategoryInsertRow(
                    vendorId = vendorId,
                    name = draft.name.trim(),
                    sortOrder = draft.sortOrder,
                    isActive = draft.isActive,
                ),
            ) {
                select()
            }
            .decodeSingle<MenuCategory>()
    }

    override suspend fun updateCategory(
        categoryId: Long,
        draft: MenuCategoryDraft,
    ): Result<MenuCategory> = wrapSupabaseCall {
        supabaseClient.from("menu_categories")
            .update(
                MenuCategoryUpdateRow(
                    name = draft.name.trim(),
                    sortOrder = draft.sortOrder,
                    isActive = draft.isActive,
                ),
            ) {
                filter { eq("id", categoryId) }
                select()
            }
            .decodeSingle<MenuCategory>()
    }

    override suspend fun deleteCategory(categoryId: Long): Result<Unit> = wrapSupabaseCall {
        supabaseClient.from("menu_categories")
            .delete {
                filter { eq("id", categoryId) }
            }
        Unit
    }

    override suspend fun createMenuItem(
        vendorId: Long,
        draft: MenuItemDraft,
    ): Result<MenuItem> = wrapSupabaseCall {
        supabaseClient.from("menu_items")
            .insert(
                MenuItemInsertRow(
                    vendorId = vendorId,
                    categoryId = draft.categoryId,
                    name = draft.name.trim(),
                    description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                    imageUrl = draft.imageUrl?.trim()?.takeIf { it.isNotEmpty() },
                    pricePesewas = draft.pricePesewas,
                    isPopular = draft.isPopular,
                    isAvailable = draft.isAvailable,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                select()
            }
            .decodeSingle<MenuItem>()
    }

    override suspend fun updateMenuItem(
        itemId: Long,
        draft: MenuItemDraft,
    ): Result<MenuItem> = wrapSupabaseCall {
        supabaseClient.from("menu_items")
            .update(
                MenuItemUpdateRow(
                    categoryId = draft.categoryId,
                    name = draft.name.trim(),
                    description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                    imageUrl = draft.imageUrl?.trim()?.takeIf { it.isNotEmpty() },
                    pricePesewas = draft.pricePesewas,
                    isPopular = draft.isPopular,
                    isAvailable = draft.isAvailable,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                filter { eq("id", itemId) }
                select()
            }
            .decodeSingle<MenuItem>()
    }

    override suspend fun setMenuItemAvailability(
        itemId: Long,
        isAvailable: Boolean,
    ): Result<MenuItem> = wrapSupabaseCall {
        supabaseClient.from("menu_items")
            .update(MenuItemAvailabilityPatch(isAvailable = isAvailable)) {
                filter { eq("id", itemId) }
                select()
            }
            .decodeSingle<MenuItem>()
    }

    override suspend fun deleteMenuItem(itemId: Long): Result<Unit> = wrapSupabaseCall {
        supabaseClient.from("menu_items")
            .delete {
                filter { eq("id", itemId) }
            }
        Unit
    }

    override suspend fun createOptionGroup(
        menuItemId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup> = wrapSupabaseCall {
        supabaseClient.from("item_option_groups")
            .insert(
                OptionGroupInsertRow(
                    menuItemId = menuItemId,
                    name = draft.name.trim(),
                    isRequired = draft.isRequired,
                    minSelect = draft.minSelect,
                    maxSelect = draft.maxSelect,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                select()
            }
            .decodeSingle<ItemOptionGroup>()
    }

    override suspend fun updateOptionGroup(
        groupId: Long,
        draft: OptionGroupDraft,
    ): Result<ItemOptionGroup> = wrapSupabaseCall {
        supabaseClient.from("item_option_groups")
            .update(
                OptionGroupUpdateRow(
                    name = draft.name.trim(),
                    isRequired = draft.isRequired,
                    minSelect = draft.minSelect,
                    maxSelect = draft.maxSelect,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                filter { eq("id", groupId) }
                select()
            }
            .decodeSingle<ItemOptionGroup>()
    }

    override suspend fun deleteOptionGroup(groupId: Long): Result<Unit> = wrapSupabaseCall {
        supabaseClient.from("item_option_groups")
            .delete {
                filter { eq("id", groupId) }
            }
        Unit
    }

    override suspend fun createOption(
        optionGroupId: Long,
        draft: ItemOptionDraft,
    ): Result<ItemOption> = wrapSupabaseCall {
        supabaseClient.from("item_options")
            .insert(
                ItemOptionInsertRow(
                    optionGroupId = optionGroupId,
                    name = draft.name.trim(),
                    priceDeltaPesewas = draft.priceDeltaPesewas,
                    isDefault = draft.isDefault,
                    isAvailable = draft.isAvailable,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                select()
            }
            .decodeSingle<ItemOption>()
    }

    override suspend fun updateOption(
        optionId: Long,
        draft: ItemOptionDraft,
    ): Result<ItemOption> = wrapSupabaseCall {
        supabaseClient.from("item_options")
            .update(
                ItemOptionUpdateRow(
                    name = draft.name.trim(),
                    priceDeltaPesewas = draft.priceDeltaPesewas,
                    isDefault = draft.isDefault,
                    isAvailable = draft.isAvailable,
                    sortOrder = draft.sortOrder,
                ),
            ) {
                filter { eq("id", optionId) }
                select()
            }
            .decodeSingle<ItemOption>()
    }

    override suspend fun deleteOption(optionId: Long): Result<Unit> = wrapSupabaseCall {
        supabaseClient.from("item_options")
            .delete {
                filter { eq("id", optionId) }
            }
        Unit
    }

    override suspend fun getVendorPayoutLedger(
        vendorId: Long,
    ): Result<List<VendorPayoutLedgerEntry>> = wrapSupabaseCall {
        supabaseClient.from("vendor_payout_ledger")
            .select {
                filter { eq("vendor_id", vendorId) }
                order("created_at", PostgrestOrder.DESCENDING)
                order("id", PostgrestOrder.DESCENDING)
            }
            .decodeList<VendorPayoutLedgerEntry>()
    }

    @Serializable
    private data class VendorOpenPatch(
        @SerialName("is_open") val isOpen: Boolean,
    )

    @Serializable
    private data class VendorOrderIdRpcParams(
        @SerialName("p_order_id") val pOrderId: Long,
    )

    @Serializable
    private data class VendorPinProjection(
        @SerialName("name") val name: String? = null,
        @SerialName("lat") val lat: Double? = null,
        @SerialName("lng") val lng: Double? = null,
    )

    @Serializable
    private data class MenuCategoryInsertRow(
        @SerialName("vendor_id") val vendorId: Long,
        @SerialName("name") val name: String,
        @SerialName("sort_order") val sortOrder: Int,
        @SerialName("is_active") val isActive: Boolean,
    )

    @Serializable
    private data class MenuCategoryUpdateRow(
        @SerialName("name") val name: String,
        @SerialName("sort_order") val sortOrder: Int,
        @SerialName("is_active") val isActive: Boolean,
    )

    @Serializable
    private data class MenuItemInsertRow(
        @SerialName("vendor_id") val vendorId: Long,
        @SerialName("category_id") val categoryId: Long?,
        @SerialName("name") val name: String,
        @SerialName("description") val description: String?,
        @SerialName("image_url") val imageUrl: String?,
        @SerialName("price_pesewas") val pricePesewas: Int,
        @SerialName("is_popular") val isPopular: Boolean,
        @SerialName("is_available") val isAvailable: Boolean,
        @SerialName("sort_order") val sortOrder: Int,
    )

    @Serializable
    private data class MenuItemUpdateRow(
        @SerialName("category_id") val categoryId: Long?,
        @SerialName("name") val name: String,
        @SerialName("description") val description: String?,
        @SerialName("image_url") val imageUrl: String?,
        @SerialName("price_pesewas") val pricePesewas: Int,
        @SerialName("is_popular") val isPopular: Boolean,
        @SerialName("is_available") val isAvailable: Boolean,
        @SerialName("sort_order") val sortOrder: Int,
    )

    @Serializable
    private data class MenuItemAvailabilityPatch(
        @SerialName("is_available") val isAvailable: Boolean,
    )

    @Serializable
    private data class OptionGroupInsertRow(
        @SerialName("menu_item_id") val menuItemId: Long,
        @SerialName("name") val name: String,
        @SerialName("is_required") val isRequired: Boolean,
        @SerialName("min_select") val minSelect: Int,
        @SerialName("max_select") val maxSelect: Int,
        @SerialName("sort_order") val sortOrder: Int,
    )

    @Serializable
    private data class OptionGroupUpdateRow(
        @SerialName("name") val name: String,
        @SerialName("is_required") val isRequired: Boolean,
        @SerialName("min_select") val minSelect: Int,
        @SerialName("max_select") val maxSelect: Int,
        @SerialName("sort_order") val sortOrder: Int,
    )

    @Serializable
    private data class ItemOptionInsertRow(
        @SerialName("option_group_id") val optionGroupId: Long,
        @SerialName("name") val name: String,
        @SerialName("price_delta_pesewas") val priceDeltaPesewas: Int,
        @SerialName("is_default") val isDefault: Boolean,
        @SerialName("is_available") val isAvailable: Boolean,
        @SerialName("sort_order") val sortOrder: Int,
    )

    @Serializable
    private data class ItemOptionUpdateRow(
        @SerialName("name") val name: String,
        @SerialName("price_delta_pesewas") val priceDeltaPesewas: Int,
        @SerialName("is_default") val isDefault: Boolean,
        @SerialName("is_available") val isAvailable: Boolean,
        @SerialName("sort_order") val sortOrder: Int,
    )
}
