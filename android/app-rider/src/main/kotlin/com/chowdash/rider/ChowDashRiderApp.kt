package com.chowdash.rider

import android.app.Application
import com.chowdash.rider.di.RiderAppContainer

class ChowDashRiderApp : Application() {

    lateinit var container: RiderAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = RiderAppContainer(this)
    }
}
