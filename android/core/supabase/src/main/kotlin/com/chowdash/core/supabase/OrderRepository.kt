package com.chowdash.core.supabase

import com.chowdash.core.model.CreateOrderItemPayload
import com.chowdash.core.model.CreateOrderResult
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderSecret
import com.chowdash.core.model.OrderTrackingDetails
import com.chowdash.core.model.OrderWithItems
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.Review
import com.chowdash.core.model.RiderLocationEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateOrderRpcParams(
    @SerialName("p_vendor_id") val pVendorId: Long,
    @SerialName("p_fulfillment_mode") val pFulfillmentMode: String,
    @SerialName("p_payment_method") val pPaymentMethod: String,
    @SerialName("p_campus_location_id") val pCampusLocationId: Long?,
    @SerialName("p_delivery_notes") val pDeliveryNotes: String?,
    @SerialName("p_contact_phone") val pContactPhone: String,
    @SerialName("p_items") val pItems: List<CreateOrderItemPayload>,
)

data class CreateOrderRequest(
    val vendorId: Long,
    val fulfillmentMode: FulfillmentMode,
    val paymentMethod: PaymentMethod,
    val campusLocationId: Long?,
    val deliveryNotes: String?,
    val contactPhone: String,
    val items: List<CreateOrderItemPayload>,
) {
    fun toRpcParams(): CreateOrderRpcParams = CreateOrderRpcParams(
        pVendorId = vendorId,
        pFulfillmentMode = fulfillmentMode.wireValue,
        pPaymentMethod = paymentMethod.wireValue,
        pCampusLocationId = if (fulfillmentMode == FulfillmentMode.DELIVERY) campusLocationId else null,
        pDeliveryNotes = deliveryNotes?.trim()?.takeIf { it.isNotEmpty() },
        pContactPhone = contactPhone.trim(),
        pItems = items,
    )
}

interface OrderRepository {
    suspend fun createOrder(request: CreateOrderRequest): Result<CreateOrderResult>

    suspend fun cancelOrder(orderId: Long, reason: String? = null): Result<Order>

    suspend fun getCustomerOrders(): Result<List<Order>>

    suspend fun getOrderWithItems(orderId: Long): Result<OrderWithItems>

    suspend fun getOrderSecret(orderId: Long): Result<OrderSecret?>

    suspend fun getOrderTrackingDetails(orderId: Long): Result<OrderTrackingDetails>

    suspend fun getReviewedOrderIds(): Result<Set<Long>>

    suspend fun submitReview(
        orderId: Long,
        vendorId: Long,
        rating: Int,
        comment: String?,
    ): Result<Review>

    fun observeOrder(orderId: Long): Flow<Order>

    fun observeRiderLocation(orderId: Long): Flow<RiderLocationEvent>
}
