package com.chowdash.core.supabase

import com.chowdash.core.model.CreateOrderResult
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItem
import com.chowdash.core.model.OrderItemOption
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderSecret
import com.chowdash.core.model.OrderTrackingDetails
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.Review
import com.chowdash.core.model.RiderLocationEvent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order as PostgrestOrder
import io.github.jan.supabase.postgrest.query.filter.FilterOperation
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

class SupabaseOrderRepository(
    private val supabaseClient: SupabaseClient,
) : OrderRepository {

    override suspend fun createOrder(request: CreateOrderRequest): Result<CreateOrderResult> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("create_order", request.toRpcParams())
                .decodeAs<CreateOrderResult>()
        }

    override suspend fun cancelOrder(orderId: Long, reason: String?): Result<Order> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc(
                    "customer_cancel_order",
                    CancelOrderRpcParams(
                        pOrderId = orderId,
                        pReason = reason?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                .decodeAs<Order>()
        }

    override suspend fun getCustomerOrders(): Result<List<Order>> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull()
            ?: throw AppErrorException(AppError.Unauthorized("Please sign in to view your orders."))

        supabaseClient.from("orders")
            .select {
                filter { eq("customer_id", uid) }
                order("created_at", PostgrestOrder.DESCENDING)
                order("id", PostgrestOrder.DESCENDING)
            }
            .decodeList<Order>()
    }

    override suspend fun getOrderWithItems(orderId: Long): Result<OrderWithItems> =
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

    override suspend fun getOrderSecret(orderId: Long): Result<OrderSecret?> = wrapSupabaseCall {
        supabaseClient.from("order_secrets")
            .select {
                filter { eq("order_id", orderId) }
            }
            .decodeSingleOrNull<OrderSecret>()
    }

    override suspend fun getOrderTrackingDetails(orderId: Long): Result<OrderTrackingDetails> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("get_order_tracking_details", OrderIdRpcParams(pOrderId = orderId))
                .decodeAs<OrderTrackingDetails>()
        }

    override suspend fun getReviewedOrderIds(): Result<Set<Long>> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull() ?: return@wrapSupabaseCall emptySet()
        supabaseClient.from("reviews")
            .select(columns = Columns.list("order_id")) {
                filter { eq("customer_id", uid) }
            }
            .decodeList<ReviewedOrderIdProjection>()
            .mapTo(linkedSetOf()) { it.orderId }
    }

    override suspend fun submitReview(
        orderId: Long,
        vendorId: Long,
        rating: Int,
        comment: String?,
    ): Result<Review> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull()
            ?: throw AppErrorException(AppError.Unauthorized("Please sign in to submit a review."))

        if (rating !in 1..5) {
            throw AppErrorException(AppError.Validation("Rating must be between 1 and 5."))
        }

        supabaseClient.from("reviews")
            .insert(
                ReviewInsertRow(
                    orderId = orderId,
                    customerId = uid,
                    vendorId = vendorId,
                    rating = rating,
                    comment = comment?.trim()?.takeIf { it.isNotEmpty() },
                ),
            ) {
                select()
            }
            .decodeSingle<Review>()
    }

    override fun observeOrder(orderId: Long): Flow<Order> =
        supabaseClient.observePostgresTable<PostgresAction.Update, Order>(
            channelTopic = "order-changes:$orderId-${UUID.randomUUID()}",
            filterBuilder = {
                table = "orders"
                filter(FilterOperation("id", FilterOperator.EQ, orderId))
            },
            mapper = { action -> action.decodeRecord<Order>() },
        )

    override fun observeRiderLocation(orderId: Long): Flow<RiderLocationEvent> = channelFlow {
        val channel = supabaseClient.channel("order-tracking:$orderId") {
            isPrivate = false
        }
        val broadcastFlow = channel.broadcastFlow<RiderLocationEvent>(event = RIDER_LOCATION_EVENT)
        val collectorJob = launch {
            broadcastFlow.collect { event ->
                send(event)
            }
        }
        try {
            if (channel.status.value != RealtimeChannel.Status.SUBSCRIBED &&
                channel.status.value != RealtimeChannel.Status.SUBSCRIBING
            ) {
                channel.subscribe(blockUntilSubscribed = false)
            }
            collectorJob.join()
        } finally {
            collectorJob.cancel()
            withContext(NonCancellable) {
                runCatching { supabaseClient.realtime.removeChannel(channel) }
            }
        }
    }

    @Serializable
    private data class CancelOrderRpcParams(
        @SerialName("p_order_id") val pOrderId: Long,
        @SerialName("p_reason") val pReason: String?,
    )

    @Serializable
    private data class OrderIdRpcParams(
        @SerialName("p_order_id") val pOrderId: Long,
    )

    @Serializable
    private data class VendorPinProjection(
        @SerialName("name") val name: String? = null,
        @SerialName("lat") val lat: Double? = null,
        @SerialName("lng") val lng: Double? = null,
    )

    @Serializable
    private data class ReviewedOrderIdProjection(
        @SerialName("order_id") val orderId: Long,
    )

    @Serializable
    private data class ReviewInsertRow(
        @SerialName("order_id") val orderId: Long,
        @SerialName("customer_id") val customerId: String,
        @SerialName("vendor_id") val vendorId: Long,
        @SerialName("rating") val rating: Int,
        @SerialName("comment") val comment: String?,
    )

    private companion object {
        const val RIDER_LOCATION_EVENT = "rider_location"
    }
}
