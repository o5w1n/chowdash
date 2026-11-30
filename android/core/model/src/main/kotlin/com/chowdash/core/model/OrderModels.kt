package com.chowdash.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FulfillmentMode(val wireValue: String) {
    @SerialName("delivery")
    DELIVERY("delivery"),

    @SerialName("pickup")
    PICKUP("pickup"),
}

@Serializable
enum class PaymentMethod(val wireValue: String) {
    @SerialName("momo")
    MOMO("momo"),

    @SerialName("cod")
    COD("cod"),
}

@Serializable
enum class PaymentStatus(val wireValue: String) {
    @SerialName("pending")
    PENDING("pending"),

    @SerialName("paid")
    PAID("paid"),

    @SerialName("failed")
    FAILED("failed"),

    @SerialName("refund_pending")
    REFUND_PENDING("refund_pending"),

    @SerialName("refunded")
    REFUNDED("refunded"),
}

@Serializable
enum class OrderStatus(val wireValue: String) {
    @SerialName("pending_payment")
    PENDING_PAYMENT("pending_payment"),

    @SerialName("payment_failed")
    PAYMENT_FAILED("payment_failed"),

    @SerialName("placed")
    PLACED("placed"),

    @SerialName("accepted")
    ACCEPTED("accepted"),

    @SerialName("preparing")
    PREPARING("preparing"),

    @SerialName("ready_for_pickup")
    READY_FOR_PICKUP("ready_for_pickup"),

    @SerialName("picked_up")
    PICKED_UP("picked_up"),

    @SerialName("delivered")
    DELIVERED("delivered"),

    @SerialName("cancelled")
    CANCELLED("cancelled");

    /**
     * Maps backend lifecycle states to the 5-step customer progress bar (0..4),
     * or `-1` for pre-placement / cancelled states.
     */
    fun toCustomerStepperIndex(): Int = when (this) {
        PLACED -> 0
        ACCEPTED -> 1
        PREPARING, READY_FOR_PICKUP -> 2
        PICKED_UP -> 3
        DELIVERED -> 4
        PENDING_PAYMENT, PAYMENT_FAILED, CANCELLED -> -1
    }

    fun isTerminal(): Boolean = this == DELIVERED || this == CANCELLED

    fun canCustomerCancel(): Boolean =
        this == PENDING_PAYMENT || this == PAYMENT_FAILED || this == PLACED

    fun isChatWritable(): Boolean =
        this == PREPARING || this == READY_FOR_PICKUP || this == PICKED_UP
}

@Serializable
data class Order(
    @SerialName("id") val id: Long,
    @SerialName("order_code") val orderCode: String,
    @SerialName("customer_id") val customerId: String,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("rider_id") val riderId: String? = null,
    @SerialName("fulfillment_mode") val fulfillmentMode: FulfillmentMode,
    @SerialName("payment_method") val paymentMethod: PaymentMethod,
    @SerialName("payment_status") val paymentStatus: PaymentStatus,
    @SerialName("status") val status: OrderStatus,
    @SerialName("campus_location_id") val campusLocationId: Long? = null,
    @SerialName("delivery_zone_id") val deliveryZoneId: Long? = null,
    @SerialName("delivery_location_name") val deliveryLocationName: String? = null,
    @SerialName("delivery_notes") val deliveryNotes: String? = null,
    @SerialName("delivery_lat") val deliveryLat: Double? = null,
    @SerialName("delivery_lng") val deliveryLng: Double? = null,
    @SerialName("subtotal_pesewas") val subtotalPesewas: Int,
    @SerialName("delivery_fee_pesewas") val deliveryFeePesewas: Int,
    @SerialName("service_fee_pesewas") val serviceFeePesewas: Int,
    @SerialName("total_pesewas") val totalPesewas: Int,
    @SerialName("commission_bps") val commissionBps: Int = 0,
    @SerialName("commission_pesewas") val commissionPesewas: Int = 0,
    @SerialName("vendor_net_pesewas") val vendorNetPesewas: Int = 0,
    @SerialName("rider_payout_pesewas") val riderPayoutPesewas: Int = 0,
    @SerialName("delivery_photo_path") val deliveryPhotoPath: String? = null,
    @SerialName("cancel_reason") val cancelReason: String? = null,
    @SerialName("cancelled_by") val cancelledBy: String? = null,
    @SerialName("placed_at") val placedAt: String? = null,
    @SerialName("accepted_at") val acceptedAt: String? = null,
    @SerialName("preparing_at") val preparingAt: String? = null,
    @SerialName("ready_at") val readyAt: String? = null,
    @SerialName("picked_up_at") val pickedUpAt: String? = null,
    @SerialName("delivered_at") val deliveredAt: String? = null,
    @SerialName("cancelled_at") val cancelledAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class OrderItem(
    @SerialName("id") val id: Long,
    @SerialName("order_id") val orderId: Long,
    @SerialName("menu_item_id") val menuItemId: Long,
    @SerialName("item_name") val itemName: String,
    @SerialName("unit_price_pesewas") val unitPricePesewas: Int,
    @SerialName("quantity") val quantity: Int,
    @SerialName("line_total_pesewas") val lineTotalPesewas: Int,
    @SerialName("special_instructions") val specialInstructions: String? = null,
)

@Serializable
data class OrderItemOption(
    @SerialName("id") val id: Long,
    @SerialName("order_item_id") val orderItemId: Long,
    @SerialName("option_group_name") val optionGroupName: String,
    @SerialName("option_name") val optionName: String,
    @SerialName("price_delta_pesewas") val priceDeltaPesewas: Int,
)

@Serializable
data class OrderItemWithOptions(
    val item: OrderItem,
    val options: List<OrderItemOption>,
)

@Serializable
data class OrderWithItems(
    val order: Order,
    val vendorName: String? = null,
    val vendorLat: Double? = null,
    val vendorLng: Double? = null,
    val items: List<OrderItemWithOptions>,
)

@Serializable
data class OrderSecret(
    @SerialName("order_id") val orderId: Long,
    @SerialName("delivery_code") val deliveryCode: String,
    @SerialName("failed_attempts") val failedAttempts: Int = 0,
    @SerialName("locked_at") val lockedAt: String? = null,
    @SerialName("verified_at") val verifiedAt: String? = null,
)

@Serializable
data class OrderTrackingDetails(
    @SerialName("order_id") val orderId: Long,
    @SerialName("order_code") val orderCode: String,
    @SerialName("status") val status: OrderStatus,
    @SerialName("fulfillment_mode") val fulfillmentMode: FulfillmentMode,
    @SerialName("rider_assigned") val riderAssigned: Boolean,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("phone") val phone: String? = null,
    @SerialName("vehicle_type") val vehicleType: String? = null,
    @SerialName("current_lat") val currentLat: Double? = null,
    @SerialName("current_lng") val currentLng: Double? = null,
    @SerialName("last_location_at") val lastLocationAt: String? = null,
)

@Serializable
data class OrderMessage(
    @SerialName("id") val id: Long,
    @SerialName("order_id") val orderId: Long,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_role") val senderRole: String,
    @SerialName("body") val body: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class Review(
    @SerialName("id") val id: Long,
    @SerialName("order_id") val orderId: Long,
    @SerialName("customer_id") val customerId: String,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("rating") val rating: Int,
    @SerialName("comment") val comment: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class RiderLocationEvent(
    @SerialName("lat") val lat: Double,
    @SerialName("lng") val lng: Double,
    @SerialName("heading") val heading: Double? = null,
    @SerialName("timestamp_ms") val timestampMs: Long,
)

@Serializable
data class CreateOrderItemPayload(
    @SerialName("menu_item_id") val menuItemId: Long,
    @SerialName("quantity") val quantity: Int,
    @SerialName("option_ids") val optionIds: List<Long> = emptyList(),
    @SerialName("special_instructions") val specialInstructions: String? = null,
)

@Serializable
data class CreateOrderResult(
    @SerialName("order_id") val orderId: Long,
    @SerialName("order_code") val orderCode: String,
    @SerialName("total_pesewas") val totalPesewas: Int,
    @SerialName("status") val status: OrderStatus,
    @SerialName("payment_method") val paymentMethod: PaymentMethod,
)

@Serializable
data class PaystackInitResult(
    @SerialName("authorization_url") val authorizationUrl: String,
    @SerialName("access_code") val accessCode: String,
    @SerialName("reference") val reference: String,
)

@Serializable
data class PaystackVerifyResult(
    @SerialName("verified") val verified: Boolean,
    @SerialName("status") val status: String,
    @SerialName("order") val order: Order? = null,
)
