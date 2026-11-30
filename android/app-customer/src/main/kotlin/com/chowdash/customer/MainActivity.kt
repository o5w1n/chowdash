package com.chowdash.customer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chowdash.core.designsystem.theme.ChowDashTheme
import com.chowdash.customer.navigation.CustomerNavHost

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handlePaystackIntent(intent)
        }

        val container = (application as ChowDashCustomerApp).container
        setContent {
            ChowDashTheme {
                CustomerNavHost(container = container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePaystackIntent(intent)
    }

    private fun handlePaystackIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        val isPaystackCallback = uri.scheme.equals("chowdash", ignoreCase = true) &&
            uri.host.equals("paystack-callback", ignoreCase = true)
        if (!isPaystackCallback) return

        val reference = uri.getQueryParameter("reference")
            ?: uri.getQueryParameter("trxref")
            ?: return

        (application as ChowDashCustomerApp).container.emitPaystackCallbackReference(reference)
        intent.data = null
    }
}
