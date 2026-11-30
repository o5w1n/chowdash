package com.chowdash.core.supabase

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorRepositoryPayloadTest {

    @Test
    fun `ApplyAsVendorRpcParams serializes all 7 keys including explicit nulls under ChowDashJson`() {
        val request = ApplyAsVendorRequest(
            name = "  Mama Efua's Kitchen  ",
            slug = "  Mama-Efuas-Kitchen  ",
            description = null,
            categoryTags = listOf("Rice", " "),
            campusLocationId = null,
            addressNotes = "   ",
            phone = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(request.toRpcParams())
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        val expectedKeys = setOf(
            "p_name",
            "p_slug",
            "p_description",
            "p_category_tags",
            "p_campus_location_id",
            "p_address_notes",
            "p_phone",
        )
        assertEquals(expectedKeys, json.keys)
        assertEquals("Mama Efua's Kitchen", json["p_name"]?.jsonPrimitive?.content)
        assertEquals("mama-efuas-kitchen", json["p_slug"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_description"])
        assertEquals(listOf("Rice"), json["p_category_tags"]?.jsonArray?.map { it.jsonPrimitive.content })
        assertEquals(JsonNull, json["p_campus_location_id"])
        assertEquals(JsonNull, json["p_address_notes"])
        assertEquals(JsonNull, json["p_phone"])
    }

    @Test
    fun `VendorCancelOrderRpcParams serializes both keys explicitly including null reason`() {
        val params = VendorCancelOrderRpcParams(
            pOrderId = 99L,
            pReason = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id", "p_reason"), json.keys)
        assertEquals("99", json["p_order_id"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_reason"])
    }

    @Test
    fun `VendorRespondOrderRpcParams serializes all 3 keys explicitly including null reason`() {
        val params = VendorRespondOrderRpcParams(
            pOrderId = 105L,
            pAccept = true,
            pReason = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id", "p_accept", "p_reason"), json.keys)
        assertEquals("105", json["p_order_id"]?.jsonPrimitive?.content)
        assertEquals("true", json["p_accept"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_reason"])
    }

    @Test
    fun `ConfirmPickupRpcParams serializes p_photo_path as explicit null under ChowDashJson`() {
        val params = ConfirmPickupRpcParams(
            pOrderId = 77L,
            pCustomerCode = "4821",
            pPhotoPath = null,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(params)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        assertEquals(setOf("p_order_id", "p_customer_code", "p_photo_path"), json.keys)
        assertEquals("77", json["p_order_id"]?.jsonPrimitive?.content)
        assertEquals("4821", json["p_customer_code"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, json["p_photo_path"])
    }

    @Test
    fun `VendorProfileUpdatePatch never serializes any of the 9 admin-guarded vendor columns`() {
        val patch = VendorProfileUpdatePatch(
            name = "Mama Efua's Kitchen",
            description = "Fresh jollof daily",
            categoryTags = listOf("Rice", "Grill"),
            coverImageUrl = "https://example.com/cover.jpg",
            logoImageUrl = null,
            campusLocationId = 3L,
            addressNotes = "Hostel B Stall 4",
            minOrderPesewas = 1500,
            prepTimeMin = 15,
            prepTimeMax = 30,
        )

        val encoded = SupabaseConfig.ChowDashJson.encodeToString(patch)
        val json = SupabaseConfig.ChowDashJson.parseToJsonElement(encoded).jsonObject

        val guardedColumns = setOf(
            "approval_status",
            "reviewed_by",
            "reviewed_at",
            "rejection_reason",
            "commission_bps",
            "is_featured",
            "is_active",
            "rating_avg",
            "rating_count",
        )
        for (column in guardedColumns) {
            assertFalse("Guarded column '$column' must not appear in VendorProfileUpdatePatch", column in json.keys)
        }
        assertTrue("name" in json.keys)
        assertTrue("min_order_pesewas" in json.keys)
        assertEquals(JsonNull, json["logo_image_url"])
    }
}
