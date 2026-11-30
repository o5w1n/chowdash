package com.chowdash.core.supabase

import com.chowdash.core.model.PaystackInitResult
import com.chowdash.core.model.PaystackVerifyResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object PaystackRequestBuilder {

    fun normalizeCallbackUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            null
        }
    }

    fun buildInitializeBody(orderId: Long, callbackUrl: String?): JsonObject {
        val normalizedCallback = normalizeCallbackUrl(callbackUrl)
        return buildJsonObject {
            put("order_id", orderId)
            if (normalizedCallback != null) {
                put("callback_url", normalizedCallback)
            }
        }
    }
}

interface PaymentRepository {
    suspend fun initializePaystack(
        orderId: Long,
        callbackUrl: String? = null,
    ): Result<PaystackInitResult>

    suspend fun verifyPaystack(reference: String): Result<PaystackVerifyResult>
}
