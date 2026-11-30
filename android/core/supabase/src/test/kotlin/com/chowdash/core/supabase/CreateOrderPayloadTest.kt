package com.chowdash.core.supabase

import com.chowdash.core.model.CreateOrderItemPayload
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.PaymentMethod
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateOrderPayloadTest {

    private val serializers = listOf(
        SupabaseConfig.ChowDashJson,
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    )

    @Test
    fun `toRpcParams emits exact snake_case keys for delivery order`() {
        val request = CreateOrderRequest(
            vendorId = 7L,
            fulfillmentMode = FulfillmentMode.DELIVERY,
            paymentMethod = PaymentMethod.MOMO,
            campusLocationId = 3L,
            deliveryNotes = "  Block B, Room 204  ",
            contactPhone = " 0241234567 ",
            items = listOf(
                CreateOrderItemPayload(
                    menuItemId = 42L,
                    quantity = 2,
                    optionIds = listOf(10L, 12L),
                    specialInstructions = "Extra shito",
                ),
            ),
        )

        serializers.forEach { json ->
            val obj = json.encodeToJsonElement(request.toRpcParams()).jsonObject

            assertEquals(7L, obj["p_vendor_id"]?.jsonPrimitive?.long)
            assertEquals("delivery", obj["p_fulfillment_mode"]?.jsonPrimitive?.content)
            assertEquals("momo", obj["p_payment_method"]?.jsonPrimitive?.content)
            assertEquals(3L, obj["p_campus_location_id"]?.jsonPrimitive?.long)
            assertEquals("Block B, Room 204", obj["p_delivery_notes"]?.jsonPrimitive?.content)
            assertEquals("0241234567", obj["p_contact_phone"]?.jsonPrimitive?.content)

            val items = obj["p_items"]?.jsonArray
            assertEquals(1, items?.size)
            val firstItem = items?.first()?.jsonObject
            assertEquals(42L, firstItem?.get("menu_item_id")?.jsonPrimitive?.long)
            assertEquals(2, firstItem?.get("quantity")?.jsonPrimitive?.int)
            assertEquals(listOf(10L, 12L), firstItem?.get("option_ids")?.jsonArray?.map { it.jsonPrimitive.long })
            assertEquals("Extra shito", firstItem?.get("special_instructions")?.jsonPrimitive?.content)
        }
    }

    @Test
    fun `toRpcParams preserves explicit null keys for pickup order so PostgREST matches create_order signature`() {
        val request = CreateOrderRequest(
            vendorId = 9L,
            fulfillmentMode = FulfillmentMode.PICKUP,
            paymentMethod = PaymentMethod.COD,
            campusLocationId = 5L,
            deliveryNotes = "   ",
            contactPhone = "0550001111",
            items = listOf(
                CreateOrderItemPayload(
                    menuItemId = 15L,
                    quantity = 1,
                ),
            ),
        )

        serializers.forEach { json ->
            val obj = json.encodeToJsonElement(request.toRpcParams()).jsonObject

            assertEquals(9L, obj["p_vendor_id"]?.jsonPrimitive?.long)
            assertEquals("pickup", obj["p_fulfillment_mode"]?.jsonPrimitive?.content)
            assertEquals("cod", obj["p_payment_method"]?.jsonPrimitive?.content)
            assertTrue(obj.containsKey("p_campus_location_id"))
            assertEquals(JsonNull, obj["p_campus_location_id"])
            assertTrue(obj.containsKey("p_delivery_notes"))
            assertEquals(JsonNull, obj["p_delivery_notes"])
            assertEquals("0550001111", obj["p_contact_phone"]?.jsonPrimitive?.content)
            assertEquals(1, obj["p_items"]?.jsonArray?.size)
        }
    }
}
