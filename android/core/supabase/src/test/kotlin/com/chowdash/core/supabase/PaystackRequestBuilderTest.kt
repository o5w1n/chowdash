package com.chowdash.core.supabase

import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaystackRequestBuilderTest {

    @Test
    fun `normalizeCallbackUrl accepts only non-blank https URLs`() {
        assertNull(PaystackRequestBuilder.normalizeCallbackUrl(null))
        assertNull(PaystackRequestBuilder.normalizeCallbackUrl(""))
        assertNull(PaystackRequestBuilder.normalizeCallbackUrl("   "))
        assertNull(PaystackRequestBuilder.normalizeCallbackUrl("chowdash://paystack-callback"))
        assertNull(PaystackRequestBuilder.normalizeCallbackUrl("http://example.com/cb"))
        assertEquals(
            "https://example.com/cb",
            PaystackRequestBuilder.normalizeCallbackUrl("  https://example.com/cb  "),
        )
    }

    @Test
    fun `buildInitializeBody omits callback_url when blank or custom scheme`() {
        val blankBody = PaystackRequestBuilder.buildInitializeBody(orderId = 42L, callbackUrl = "")
        assertEquals(42L, blankBody["order_id"]?.jsonPrimitive?.long)
        assertFalse(blankBody.containsKey("callback_url"))

        val customSchemeBody = PaystackRequestBuilder.buildInitializeBody(
            orderId = 42L,
            callbackUrl = "chowdash://paystack-callback",
        )
        assertEquals(42L, customSchemeBody["order_id"]?.jsonPrimitive?.long)
        assertFalse(customSchemeBody.containsKey("callback_url"))

        val nullBody = PaystackRequestBuilder.buildInitializeBody(orderId = 42L, callbackUrl = null)
        assertEquals(42L, nullBody["order_id"]?.jsonPrimitive?.long)
        assertFalse(nullBody.containsKey("callback_url"))
    }

    @Test
    fun `buildInitializeBody includes callback_url when valid https URL`() {
        val body = PaystackRequestBuilder.buildInitializeBody(
            orderId = 42L,
            callbackUrl = "https://example.com/cb",
        )

        assertEquals(42L, body["order_id"]?.jsonPrimitive?.long)
        assertTrue(body.containsKey("callback_url"))
        assertEquals("https://example.com/cb", body["callback_url"]?.jsonPrimitive?.content)
    }
}
