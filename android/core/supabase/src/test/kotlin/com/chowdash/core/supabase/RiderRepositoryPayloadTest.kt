package com.chowdash.core.supabase

import com.chowdash.core.model.VehicleType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderRepositoryPayloadTest {

    private val guardedRiderProfileColumns = setOf(
        "user_id",
        "approval_status",
        "is_approved",
        "reviewed_by",
        "reviewed_at",
        "rejection_reason",
        "cash_on_hand_pesewas",
    )

    @Test
    fun `ApplyAsRiderRpcParams serializes all 3 keys including explicit nulls under ChowDashJson`() {
        val request = ApplyAsRiderRequest(
            vehicleType = VehicleType.FOOT,
            plateNumber = null,
            phone = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(request.toRpcParams())
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_vehicle_type", "p_plate_number", "p_phone"), json.keys)
        assertEquals("foot", json["p_vehicle_type"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_plate_number"])
        assertEquals(JsonNull, json["p_phone"])
    }

    @Test
    fun `ApplyAsRiderRequest normalizes blank plate and phone to explicit nulls`() {
        val request = ApplyAsRiderRequest(
            vehicleType = VehicleType.MOTORBIKE,
            plateNumber = "   ",
            phone = "  0244123456  ",
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(request.toRpcParams())
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_vehicle_type", "p_plate_number", "p_phone"), json.keys)
        assertEquals("motorbike", json["p_vehicle_type"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_plate_number"])
        assertEquals("0244123456", json["p_phone"]?.jsonPrimitive?.content)
    }

    @Test
    fun `RiderOrderIdRpcParams serializes exact p_order_id key`() {
        val params = RiderOrderIdRpcParams(orderId = 42L)

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id"), json.keys)
        assertEquals("42", json["p_order_id"]?.jsonPrimitive?.content)
    }

    @Test
    fun `RiderUnclaimRpcParams serializes both keys explicitly including null reason`() {
        val params = RiderUnclaimRpcParams(orderId = 9L, reason = null)

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id", "p_reason"), json.keys)
        assertEquals("9", json["p_order_id"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_reason"])
    }

    @Test
    fun `ConfirmDeliveryProofRpcParams serializes exact SQL keys`() {
        val params = ConfirmDeliveryProofRpcParams(
            orderId = 9L,
            customerCode = "1234",
            photoPath = "9/abc.jpg",
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id", "p_customer_code", "p_photo_path"), json.keys)
        assertEquals("9", json["p_order_id"]?.jsonPrimitive?.content)
        assertEquals("1234", json["p_customer_code"]?.jsonPrimitive?.content)
        assertEquals("9/abc.jpg", json["p_photo_path"]?.jsonPrimitive?.content)
    }

    @Test
    fun `RiderOnlinePatch only serializes is_online and excludes all 7 guarded columns`() {
        val patch = RiderOnlinePatch(isOnline = true)

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(patch)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("is_online"), json.keys)
        assertEquals("true", json["is_online"]?.jsonPrimitive?.content)
        for (column in guardedRiderProfileColumns) {
            assertFalse("Guarded column '$column' must not appear in RiderOnlinePatch", column in json.keys)
        }
    }

    @Test
    fun `RiderLocationPatch only serializes location snapshot columns and excludes all 7 guarded columns`() {
        val patch = RiderLocationPatch(
            currentLat = 5.6919,
            currentLng = -0.2070,
            lastLocationAt = "2026-12-01T12:30:00Z",
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(patch)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("current_lat", "current_lng", "last_location_at"), json.keys)
        assertEquals("5.6919", json["current_lat"]?.jsonPrimitive?.content)
        assertEquals("-0.207", json["current_lng"]?.jsonPrimitive?.content)
        assertEquals("2026-12-01T12:30:00Z", json["last_location_at"]?.jsonPrimitive?.content)
        for (column in guardedRiderProfileColumns) {
            assertFalse("Guarded column '$column' must not appear in RiderLocationPatch", column in json.keys)
        }
    }

    @Test
    fun `RiderVehiclePatch serializes explicit null plate_number and excludes all 7 guarded columns`() {
        val patch = RiderVehiclePatch(
            vehicleType = VehicleType.MOTORBIKE,
            plateNumber = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(patch)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("vehicle_type", "plate_number"), json.keys)
        assertEquals("motorbike", json["vehicle_type"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["plate_number"])
        for (column in guardedRiderProfileColumns) {
            assertFalse("Guarded column '$column' must not appear in RiderVehiclePatch", column in json.keys)
        }
        assertTrue("vehicle_type" in json.keys)
    }
}
