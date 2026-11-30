package com.chowdash.vendor

import android.app.Application
import com.chowdash.vendor.di.VendorAppContainer

class ChowDashVendorApp : Application() {

    lateinit var container: VendorAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = VendorAppContainer(this)
    }
}
