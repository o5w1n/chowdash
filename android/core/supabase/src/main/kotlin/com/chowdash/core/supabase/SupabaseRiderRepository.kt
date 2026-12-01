package com.chowdash.core.supabase

import com.chowdash.core.model.ActiveOrderContact
import com.chowdash.core.model.Order
import com.chowdash.core.model.RiderCashLedgerEntry
import com.chowdash.core.model.RiderLocationEvent
import com.chowdash.core.model.RiderPayoutLedgerEntry
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.VehicleType
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order as PostgrestOrder
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.jsonObject
import java.util.UUID

class SupabaseRiderRepository(
    private val supabaseClient: SupabaseClient,
) : RiderRepository {

    private val broadcastMutex = Mutex()
    private val broadcastChannels = mutableMapOf<Long, RealtimeChannel>()

    override suspend fun getOwnRiderProfile(): Result<RiderProfile?> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull() ?: return@wrapSupabaseCall null
        supabaseClient.from("rider_profiles")
            .select {
                filter { eq("user_id", uid) }
            }
            .decodeSingleOrNull<RiderProfile>()
    }

    override suspend fun applyAsRider(request: ApplyAsRiderRequest): Result<RiderProfile> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("apply_as_rider", request.toRpcParams())
                .decodeAs<RiderProfile>()
        }

    override suspend fun setRiderOnline(isOnline: Boolean): Result<RiderProfile> =
        wrapSupabaseCall {
            val uid = requireSignedInUserId("Please sign in to update your availability.")
            supabaseClient.from("rider_profiles")
                .update(RiderOnlinePatch(isOnline = isOnline)) {
                    filter { eq("user_id", uid) }
                    select()
                }
                .decodeSingle<RiderProfile>()
        }

    override suspend fun updateRiderVehicle(
        vehicleType: VehicleType,
        plateNumber: String?,
    ): Result<RiderProfile> = wrapSupabaseCall {
        val uid = requireSignedInUserId("Please sign in to update your vehicle details.")
        val normalizedPlate = plateNumber?.trim()?.takeIf { it.isNotEmpty() }
        supabaseClient.from("rider_profiles")
            .update(
                RiderVehiclePatch(
                    vehicleType = vehicleType,
                    plateNumber = normalizedPlate,
                ),
            ) {
                filter { eq("user_id", uid) }
                select()
            }
            .decodeSingle<RiderProfile>()
    }

    override suspend fun updateRiderLocationSnapshot(
        lat: Double,
        lng: Double,
        lastLocationAtIso: String,
    ): Result<Unit> = wrapSupabaseCall {
        val uid = requireSignedInUserId("Please sign in to update your location.")
        supabaseClient.from("rider_profiles")
            .update(
                RiderLocationPatch(
                    currentLat = lat,
                    currentLng = lng,
                    lastLocationAt = lastLocationAtIso,
                ),
            ) {
                filter { eq("user_id", uid) }
            }
        Unit
    }

    override suspend fun broadcastRiderLocation(
        orderId: Long,
        event: RiderLocationEvent,
    ): Result<Unit> = wrapSupabaseCall {
        broadcastMutex.withLock {
            val channel = broadcastChannels.getOrPut(orderId) {
                supabaseClient.channel("order-tracking:$orderId") {
                    isPrivate = false
                }
            }
            if (channel.status.value != RealtimeChannel.Status.SUBSCRIBED) {
                try {
                    channel.subscribe(blockUntilSubscribed = true)
                } catch (error: Throwable) {
                    broadcastChannels.remove(orderId)
                    runCatching { supabaseClient.realtime.removeChannel(channel) }
                    throw error
                }
            }
            val payload = SupabaseConfig.ChowDashJson
                .encodeToJsonElement(RiderLocationEvent.serializer(), event)
                .jsonObject
            channel.broadcast(event = RIDER_LOCATION_EVENT, message = payload)
        }
    }

    override suspend fun stopBroadcastingLocation(orderId: Long) {
        broadcastMutex.withLock {
            val channel = broadcastChannels.remove(orderId) ?: return
            runCatching { channel.unsubscribe() }
            runCatching { supabaseClient.realtime.removeChannel(channel) }
        }
    }

    override suspend fun getOpenDeliveryJobs(): Result<List<Order>> = wrapSupabaseCall {
        supabaseClient.from("orders")
            .select {
                filter {
                    eq("fulfillment_mode", "delivery")
                    exact("rider_id", null)
                    isIn("status", OPEN_DELIVERY_STATUSES)
                }
                order("ready_at", PostgrestOrder.ASCENDING, nullsFirst = false)
                order("created_at", PostgrestOrder.ASCENDING)
            }
            .decodeList<Order>()
    }

    override suspend fun getActiveAssignedOrder(): Result<Order?> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull() ?: return@wrapSupabaseCall null
        supabaseClient.from("orders")
            .select {
                filter {
                    eq("rider_id", uid)
                    isIn("status", ACTIVE_ORDER_STATUSES)
                }
                order("created_at", PostgrestOrder.DESCENDING)
                limit(1)
            }
            .decodeSingleOrNull<Order>()
    }

    override suspend fun getCompletedDeliveries(): Result<List<Order>> = wrapSupabaseCall {
        val uid = supabaseClient.currentUserIdOrNull() ?: return@wrapSupabaseCall emptyList()
        supabaseClient.from("orders")
            .select {
                filter {
                    eq("rider_id", uid)
                    eq("status", "delivered")
                }
                order("created_at", PostgrestOrder.DESCENDING)
                order("id", PostgrestOrder.DESCENDING)
            }
            .decodeList<Order>()
    }

    override fun observeRiderOrders(): Flow<Order> =
        supabaseClient.observePostgresTable<PostgresAction, Order>(
            channelTopic = "rider-orders:${UUID.randomUUID()}",
            filterBuilder = {
                table = "orders"
            },
            mapper = { action ->
                when (action) {
                    is PostgresAction.Insert -> action.decodeRecord<Order>()
                    is PostgresAction.Update -> action.decodeRecord<Order>()
                    else -> null
                }
            },
        )

    override suspend fun claimDeliveryJob(orderId: Long): Result<Order> = wrapSupabaseCall {
        supabaseClient.postgrest
            .rpc("claim_delivery_job", RiderOrderIdRpcParams(orderId = orderId))
            .decodeAs<Order>()
    }

    override suspend fun unclaimDelivery(orderId: Long, reason: String?): Result<Order> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc(
                    "rider_unclaim_delivery",
                    RiderUnclaimRpcParams(
                        orderId = orderId,
                        reason = reason?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                .decodeAs<Order>()
        }

    override suspend fun markPickedUp(orderId: Long): Result<Order> = wrapSupabaseCall {
        supabaseClient.postgrest
            .rpc("rider_mark_picked_up", RiderOrderIdRpcParams(orderId = orderId))
            .decodeAs<Order>()
    }

    override suspend fun confirmDeliveryWithProof(
        orderId: Long,
        customerCode: String,
        photoPath: String,
    ): Result<Order> = wrapSupabaseCall {
        supabaseClient.postgrest
            .rpc(
                "confirm_delivery",
                ConfirmDeliveryProofRpcParams(
                    orderId = orderId,
                    customerCode = customerCode.trim(),
                    photoPath = photoPath.trim(),
                ),
            )
            .decodeAs<Order>()
    }

    override suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact> =
        wrapSupabaseCall {
            supabaseClient.postgrest
                .rpc("get_active_order_contact", RiderOrderIdRpcParams(orderId = orderId))
                .decodeAs<ActiveOrderContact>()
        }

    override suspend fun getRiderPayoutLedger(): Result<List<RiderPayoutLedgerEntry>> =
        wrapSupabaseCall {
            val uid = requireSignedInUserId("Please sign in to view your payout ledger.")
            supabaseClient.from("rider_payout_ledger")
                .select {
                    filter { eq("rider_id", uid) }
                    order("created_at", PostgrestOrder.DESCENDING)
                    order("id", PostgrestOrder.DESCENDING)
                }
                .decodeList<RiderPayoutLedgerEntry>()
        }

    override suspend fun getRiderCashLedger(): Result<List<RiderCashLedgerEntry>> =
        wrapSupabaseCall {
            val uid = requireSignedInUserId("Please sign in to view your cash ledger.")
            supabaseClient.from("rider_cash_ledger")
                .select {
                    filter { eq("rider_id", uid) }
                    order("created_at", PostgrestOrder.DESCENDING)
                    order("id", PostgrestOrder.DESCENDING)
                }
                .decodeList<RiderCashLedgerEntry>()
        }

    private suspend fun requireSignedInUserId(message: String): String =
        supabaseClient.currentUserIdOrNull()
            ?: throw AppErrorException(AppError.Unauthorized(message))

    private companion object {
        const val RIDER_LOCATION_EVENT = "rider_location"
        val OPEN_DELIVERY_STATUSES = listOf("preparing", "ready_for_pickup")
        val ACTIVE_ORDER_STATUSES = listOf(
            "placed",
            "accepted",
            "preparing",
            "ready_for_pickup",
            "picked_up",
        )
    }
}
