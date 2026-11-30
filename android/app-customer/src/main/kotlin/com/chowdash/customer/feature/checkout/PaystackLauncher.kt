package com.chowdash.customer.feature.checkout

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

object PaystackLauncher {
    fun launch(context: Context, authorizationUrl: String) {
        val trimmed = authorizationUrl.trim()
        if (trimmed.isEmpty()) return
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, Uri.parse(trimmed))
    }
}
