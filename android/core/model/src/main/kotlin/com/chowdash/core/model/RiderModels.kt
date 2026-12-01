package com.chowdash.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class VehicleType(val wireValue: String) {
    @SerialName("motorbike")
    MOTORBIKE("motorbike"),

    @SerialName("bicycle")
    BICYCLE("bicycle"),

    @SerialName("foot")
    FOOT("foot"),

    @SerialName("car")
    CAR("car"),
}

@Serializable
enum class RiderPayoutEntryType(val wireValue: String) {
    @SerialName("delivery_earning")
    DELIVERY_EARNING("delivery_earning"),

    @SerialName("payout_settled")
    PAYOUT_SETTLED("payout_settled"),

    @SerialName("adjustment")
    ADJUSTMENT("adjustment"),
}

@Serializable
enum class RiderCashEntryType(val wireValue: String) {
    @SerialName("cod_collected")
    COD_COLLECTED("cod_collected"),

    @SerialName("cash_remitted")
    CASH_REMITTED("cash_remitted"),

    @SerialName("adjustment")
    ADJUSTMENT("adjustment"),
}

@Serializable
data class RiderProfile(
    @SerialName("user_id") val userId: String,
    @SerialName("vehicle_type") val vehicleType: VehicleType,
    @SerialName("plate_number") val plateNumber: String? = null,
    @SerialName("approval_status") val approvalStatus: ApprovalStatus = ApprovalStatus.PENDING,
    @SerialName("is_approved") val isApproved: Boolean = false,
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
    @SerialName("is_online") val isOnline: Boolean = false,
    @SerialName("current_lat") val currentLat: Double? = null,
    @SerialName("current_lng") val currentLng: Double? = null,
    @SerialName("last_location_at") val lastLocationAt: String? = null,
    @SerialName("cash_on_hand_pesewas") val cashOnHandPesewas: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class RiderPayoutLedgerEntry(
    @SerialName("id") val id: Long,
    @SerialName("rider_id") val riderId: String,
    @SerialName("order_id") val orderId: Long? = null,
    @SerialName("entry_type") val entryType: RiderPayoutEntryType,
    @SerialName("amount_pesewas") val amountPesewas: Int,
    @SerialName("note") val note: String? = null,
    @SerialName("recorded_by") val recordedBy: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class RiderCashLedgerEntry(
    @SerialName("id") val id: Long,
    @SerialName("rider_id") val riderId: String,
    @SerialName("order_id") val orderId: Long? = null,
    @SerialName("entry_type") val entryType: RiderCashEntryType,
    @SerialName("amount_pesewas") val amountPesewas: Int,
    @SerialName("note") val note: String? = null,
    @SerialName("recorded_by") val recordedBy: String? = null,
    @SerialName("created_at") val createdAt: String,
)

data class RiderEarningsSummary(
    val totalEarningsPesewas: Int,
    val totalSettledPesewas: Int,
    val totalAdjustmentsPesewas: Int,
    val balanceOwedPesewas: Int,
)

data class RiderCashSummary(
    val totalCodCollectedPesewas: Int,
    val totalRemittedPesewas: Int,
    val totalAdjustmentsPesewas: Int,
    val netCashOnHandPesewas: Int,
)

/**
 * Returns `true` when the rider's cash on hand has reached or exceeded the platform COD limit,
 * matching backend `claim_delivery_job` (`cash_on_hand_pesewas >= rider_cash_limit_pesewas`).
 */
fun isCodLimitReached(
    cashOnHandPesewas: Int,
    riderCashLimitPesewas: Int,
): Boolean = cashOnHandPesewas >= riderCashLimitPesewas

/**
 * Returns `true` for all 5 non-terminal statuses in which a rider can hold an active assignment.
 */
fun OrderStatus.isRiderActiveStatus(): Boolean = when (this) {
    OrderStatus.PLACED,
    OrderStatus.ACCEPTED,
    OrderStatus.PREPARING,
    OrderStatus.READY_FOR_PICKUP,
    OrderStatus.PICKED_UP,
    -> true

    OrderStatus.PENDING_PAYMENT,
    OrderStatus.PAYMENT_FAILED,
    OrderStatus.DELIVERED,
    OrderStatus.CANCELLED,
    -> false
}

/**
 * Returns `true` when an order is an unassigned campus delivery ready to be claimed from the
 * rider open pool (`preparing` or `ready_for_pickup`).
 */
fun Order.isClaimableOpenDelivery(): Boolean =
    fulfillmentMode == FulfillmentMode.DELIVERY &&
        riderId == null &&
        (status == OrderStatus.PREPARING || status == OrderStatus.READY_FOR_PICKUP)

/**
 * Computes earnings totals and net balance owed from signed `rider_payout_ledger` entries.
 */
fun calculateRiderEarningsSummary(entries: List<RiderPayoutLedgerEntry>): RiderEarningsSummary {
    val totalEarnings = entries
        .filter { it.entryType == RiderPayoutEntryType.DELIVERY_EARNING }
        .sumOf { it.amountPesewas }
    val totalSettled = entries
        .filter { it.entryType == RiderPayoutEntryType.PAYOUT_SETTLED }
        .sumOf { -it.amountPesewas }
    val totalAdjustments = entries
        .filter { it.entryType == RiderPayoutEntryType.ADJUSTMENT }
        .sumOf { it.amountPesewas }
    val balanceOwed = entries.sumOf { it.amountPesewas }
    return RiderEarningsSummary(
        totalEarningsPesewas = totalEarnings,
        totalSettledPesewas = totalSettled,
        totalAdjustmentsPesewas = totalAdjustments,
        balanceOwedPesewas = balanceOwed,
    )
}

/**
 * Computes COD collection totals and net cash on hand from signed `rider_cash_ledger` entries.
 */
fun calculateRiderCashSummary(entries: List<RiderCashLedgerEntry>): RiderCashSummary {
    val totalCodCollected = entries
        .filter { it.entryType == RiderCashEntryType.COD_COLLECTED }
        .sumOf { it.amountPesewas }
    val totalRemitted = entries
        .filter { it.entryType == RiderCashEntryType.CASH_REMITTED }
        .sumOf { -it.amountPesewas }
    val totalAdjustments = entries
        .filter { it.entryType == RiderCashEntryType.ADJUSTMENT }
        .sumOf { it.amountPesewas }
    val netCashOnHand = entries.sumOf { it.amountPesewas }
    return RiderCashSummary(
        totalCodCollectedPesewas = totalCodCollected,
        totalRemittedPesewas = totalRemitted,
        totalAdjustmentsPesewas = totalAdjustments,
        netCashOnHandPesewas = netCashOnHand,
    )
}
