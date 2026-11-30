package com.chowdash.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderStatusTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `toCustomerStepperIndex maps all 9 statuses accurately`() {
        assertEquals(-1, OrderStatus.PENDING_PAYMENT.toCustomerStepperIndex())
        assertEquals(-1, OrderStatus.PAYMENT_FAILED.toCustomerStepperIndex())
        assertEquals(0, OrderStatus.PLACED.toCustomerStepperIndex())
        assertEquals(1, OrderStatus.ACCEPTED.toCustomerStepperIndex())
        assertEquals(2, OrderStatus.PREPARING.toCustomerStepperIndex())
        assertEquals(2, OrderStatus.READY_FOR_PICKUP.toCustomerStepperIndex())
        assertEquals(3, OrderStatus.PICKED_UP.toCustomerStepperIndex())
        assertEquals(4, OrderStatus.DELIVERED.toCustomerStepperIndex())
        assertEquals(-1, OrderStatus.CANCELLED.toCustomerStepperIndex())
    }

    @Test
    fun `isTerminal, canCustomerCancel, and isChatWritable match backend lifecycle rules`() {
        assertTrue(OrderStatus.DELIVERED.isTerminal())
        assertTrue(OrderStatus.CANCELLED.isTerminal())
        assertFalse(OrderStatus.PICKED_UP.isTerminal())
        assertFalse(OrderStatus.PLACED.isTerminal())

        assertTrue(OrderStatus.PENDING_PAYMENT.canCustomerCancel())
        assertTrue(OrderStatus.PAYMENT_FAILED.canCustomerCancel())
        assertTrue(OrderStatus.PLACED.canCustomerCancel())
        assertFalse(OrderStatus.ACCEPTED.canCustomerCancel())
        assertFalse(OrderStatus.PREPARING.canCustomerCancel())
        assertFalse(OrderStatus.DELIVERED.canCustomerCancel())

        assertFalse(OrderStatus.PLACED.isChatWritable())
        assertFalse(OrderStatus.ACCEPTED.isChatWritable())
        assertTrue(OrderStatus.PREPARING.isChatWritable())
        assertTrue(OrderStatus.READY_FOR_PICKUP.isChatWritable())
        assertTrue(OrderStatus.PICKED_UP.isChatWritable())
        assertFalse(OrderStatus.DELIVERED.isChatWritable())
        assertFalse(OrderStatus.CANCELLED.isChatWritable())
    }

    @Test
    fun `enum wireValues match Postgres snake_case literals`() {
        assertEquals("delivery", FulfillmentMode.DELIVERY.wireValue)
        assertEquals("pickup", FulfillmentMode.PICKUP.wireValue)
        assertEquals("momo", PaymentMethod.MOMO.wireValue)
        assertEquals("cod", PaymentMethod.COD.wireValue)
        assertEquals("refund_pending", PaymentStatus.REFUND_PENDING.wireValue)
        assertEquals("ready_for_pickup", OrderStatus.READY_FOR_PICKUP.wireValue)
    }

    @Test
    fun `RiderLocationEvent encodes and decodes exact timestamp_ms snake_case key`() {
        val event = RiderLocationEvent(
            lat = 5.6919,
            lng = -0.2070,
            heading = 180.5,
            timestampMs = 1764526683000L,
        )
        val encoded = json.encodeToString(event)
        assertTrue(encoded.contains("\"timestamp_ms\":1764526683000"))

        val decoded = json.decodeFromString<RiderLocationEvent>(
            """{"lat":5.6919,"lng":-0.207,"heading":180.5,"timestamp_ms":1764526683000}"""
        )
        assertEquals(event, decoded)
    }

    @Test
    fun `Order and RPC DTOs decode snake_case Supabase JSON payloads`() {
        val createOrderPayload = CreateOrderItemPayload(
            menuItemId = 42L,
            quantity = 2,
            optionIds = listOf(1L, 3L),
            specialInstructions = "Less oil",
        )
        val payloadJson = json.encodeToString(createOrderPayload)
        assertTrue(payloadJson.contains("\"menu_item_id\":42"))
        assertTrue(payloadJson.contains("\"option_ids\":[1,3]"))
        assertTrue(payloadJson.contains("\"special_instructions\":\"Less oil\""))

        val createResult = json.decodeFromString<CreateOrderResult>(
            """{"order_id":99,"order_code":"CD-000099","total_pesewas":5200,"status":"pending_payment","payment_method":"momo"}"""
        )
        assertEquals(99L, createResult.orderId)
        assertEquals("CD-000099", createResult.orderCode)
        assertEquals(5200, createResult.totalPesewas)
        assertEquals(OrderStatus.PENDING_PAYMENT, createResult.status)
        assertEquals(PaymentMethod.MOMO, createResult.paymentMethod)

        val paystackInit = json.decodeFromString<PaystackInitResult>(
            """{"authorization_url":"https://checkout.paystack.com/abc","access_code":"acc_123","reference":"CHOW-99-1"}"""
        )
        assertEquals("https://checkout.paystack.com/abc", paystackInit.authorizationUrl)
        assertEquals("acc_123", paystackInit.accessCode)
        assertEquals("CHOW-99-1", paystackInit.reference)

        val verifyResult = json.decodeFromString<PaystackVerifyResult>(
            """{"verified":false,"status":"abandoned"}"""
        )
        assertFalse(verifyResult.verified)
        assertEquals("abandoned", verifyResult.status)
        assertEquals(null, verifyResult.order)
    }
}
