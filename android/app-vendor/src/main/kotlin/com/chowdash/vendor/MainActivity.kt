package com.chowdash.vendor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chowdash.core.designsystem.theme.ChowDashTheme
import com.chowdash.vendor.navigation.VendorNavHost

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as ChowDashVendorApp).container
        setContent {
            ChowDashTheme {
                VendorNavHost(container = container)
            }
        }
    }
}
