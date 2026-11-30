package com.chowdash.core.supabase

import kotlinx.serialization.json.Json

data class SupabaseConfig(
    val supabaseUrl: String,
    val supabasePublishableKey: String,
    val paystackCallbackUrl: String?,
) {
    companion object {
        val ChowDashJson: Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = false
        }

        fun fromBuildConfig(): SupabaseConfig = SupabaseConfig(
            supabaseUrl = BuildConfig.CHOWDASH_SUPABASE_URL.trim(),
            supabasePublishableKey = BuildConfig.CHOWDASH_SUPABASE_PUBLISHABLE_KEY.trim(),
            paystackCallbackUrl = PaystackRequestBuilder.normalizeCallbackUrl(
                BuildConfig.CHOWDASH_PAYSTACK_CALLBACK_URL,
            ),
        )
    }
}
