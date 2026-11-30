package com.chowdash.core.supabase

import com.chowdash.core.model.PaystackInitResult
import com.chowdash.core.model.PaystackVerifyResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SupabasePaymentRepository(
    private val supabaseClient: SupabaseClient,
    private val defaultCallbackUrl: String? = SupabaseConfig.fromBuildConfig().paystackCallbackUrl,
) : PaymentRepository {

    override suspend fun initializePaystack(
        orderId: Long,
        callbackUrl: String?,
    ): Result<PaystackInitResult> = wrapSupabaseCall {
        val body = PaystackRequestBuilder.buildInitializeBody(
            orderId = orderId,
            callbackUrl = callbackUrl ?: defaultCallbackUrl,
        )
        val response = supabaseClient.functions.invoke(
            function = "paystack-initialize",
            body = body,
        )
        SupabaseConfig.ChowDashJson.decodeFromString<PaystackInitResult>(response.bodyAsText())
    }

    override suspend fun verifyPaystack(reference: String): Result<PaystackVerifyResult> =
        wrapSupabaseCall {
            val cleanReference = reference.trim()
            if (cleanReference.isEmpty()) {
                throw AppErrorException(AppError.Validation("Payment reference is required."))
            }

            val body = buildJsonObject {
                put("reference", cleanReference)
            }
            val response = supabaseClient.functions.invoke(
                function = "paystack-verify",
                body = body,
            )
            SupabaseConfig.ChowDashJson.decodeFromString<PaystackVerifyResult>(response.bodyAsText())
        }
}
