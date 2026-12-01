package com.chowdash.rider

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chowdash.core.designsystem.theme.ChowDashTheme
import com.chowdash.rider.navigation.RiderNavHost

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as ChowDashRiderApp).container
        setContent {
            ChowDashTheme {
                RiderNavHost(container = container)
            }
        }
    }
}
