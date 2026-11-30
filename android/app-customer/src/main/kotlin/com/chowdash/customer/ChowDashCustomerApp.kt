package com.chowdash.customer

import android.app.Application
import com.chowdash.customer.di.CustomerAppContainer

class ChowDashCustomerApp : Application() {

    lateinit var container: CustomerAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = CustomerAppContainer(this)
    }
}
