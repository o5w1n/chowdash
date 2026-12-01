package com.chowdash.core.supabase

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.Order
import com.chowdash.core.model.RiderCashLedgerEntry
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.core.model.RiderPayoutLedgerEntry
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.VehicleType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * RPC params for `apply_as_rider(p_vehicle_type, p_plate_number, p_phone)`.
 * Intentionally omits Kotlin `= null` defaults so `ChowDashJson` (`encodeDefaults = false`)
 * serializes explicit `null` keys and avoids PostgREST `PGRST202` overload mismatches.
 */
@Serializable
data class ApplyAsRiderRpcParams(
    @SerialName("p_vehicle_type") val vehicleType: VehicleType,
    @SerialName("p_plate_number") val plateNumber: String?,
    @SerialName("p_phone") val phone: String?,
)

data class ApplyAsRiderRequest(
    val vehicleType: VehicleType,
    val plateNumber: String? = null,
    val phone: String? = null,
) {
    fun toRpcParams(): ApplyAsRiderRpcParams = ApplyAsRiderRpcParams(
        vehicleType = vehicleType,
        plateNumber = plateNumber?.trim()?.takeIf { it.isNotEmpty() },
        phone = phone?.trim()?.takeIf { it.isNotEmpty() },
    )
}

@Serializable
data class RiderOrderIdRpcParams(
    @SerialName("p_order_id") val orderId: Long,
)

/**
 * RPC params for `rider_unclaim_delivery(p_order_id, p_reason)`.
 * Intentionally omits Kotlin `= null` default on [reason] for explicit null serialization.
 */
@Serializable
data class RiderUnclaimRpcParams(
    @SerialName("p_order_id") val orderId: Long,
    @SerialName("p_reason") val reason: String?,
)

@Serializable
data class ConfirmDeliveryProofRpcParams(
    @SerialName("p_order_id") val orderId: Long,
    @SerialName("p_customer_code") val customerCode: String,
    @SerialName("p_photo_path") val photoPath: String,
)

/**
 * Strictly allowlisted patch for `rider_profiles.is_online`.
 * MUST NEVER include any of the 7 `guard_rider_profile_columns` fields.
 */
@Serializable
data class RiderOnlinePatch(
    @SerialName("is_online") val isOnline: Boolean,
)

/**
 * Strictly allowlisted patch for `rider_profiles` location snapshot columns.
 * MUST NEVER include any of the 7 `guard_rider_profile_columns` fields.
 */
@Serializable
data class RiderLocationPatch(
    @SerialName("current_lat") val currentLat: Double,
    @SerialName("current_lng") val currentLng: Double,
    @SerialName("last_location_at") val lastLocationAt: String,
)

/**
 * Strictly allowlisted patch for `rider_profiles` vehicle columns.
 * Intentionally omits Kotlin `= null` default on [plateNumber] so clearing the plate
 * serializes an explicit `null` under `ChowDashJson` (`encodeDefaults = false`).
 * MUST NEVER include any of the 7 `guard_rider_profile_columns` fields.
 */
@Serializable
data class RiderVehiclePatch(
    @SerialName("vehicle_type") val vehicleType: VehicleType,
    @SerialName("plate_number") val plateNumber: String?,
)

interface RiderRepository {
    suspend fun getOwnRiderProfile(): Result<RiderProfile?>

    suspend fun applyAsRider(request: ApplyAsRiderRequest): Result<RiderProfile>

    suspend fun setRiderOnline(isOnline: Boolean): Result<RiderProfile>

    suspend fun updateRiderVehicle(
        vehicleType: VehicleType,
        plateNumber: String?,
    ): Result<RiderProfile>

    suspend fun updateRiderLocationSnapshot(
        lat: Double,
        lng: Double,
        lastLocationAtIso: String,
    ): Result<Unit>

    suspend fun broadcastRiderLocation(
        orderId: Long,
        event: RiderLocationEvent,
    ): Result<Unit>

    suspend fun stopBroadcastingLocation(orderId: Long)

    suspend fun getOpenDeliveryJobs(): Result<List<Order>>

    suspend fun getActiveAssignedOrder(): Result<Order?>

    suspend fun getCompletedDeliveries(): Result<List<Order>>

    fun observeRiderOrders(): Flow<Order>

    suspend fun claimDeliveryJob(orderId: Long): Result<Order>

    suspend fun unclaimDelivery(orderId: Long, reason: String? = null): Result<Order>

    suspend fun markPickedUp(orderId: Long): Result<Order>

    suspend fun confirmDeliveryWithProof(
        orderId: Long,
        customerCode: String,
        photoPath: String,
    ): Result<Order>

    suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact>

    suspend fun getRiderPayoutLedger(): Result<List<RiderPayoutLedgerEntry>>

    suspend fun getRiderCashLedger(): Result<List<RiderCashLedgerEntry>>
}
