package com.chowdash.rider.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.ChatRepository
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.RiderRepository
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.core.supabase.SupabaseAuthRepository
import com.chowdash.core.supabase.SupabaseCatalogRepository
import com.chowdash.core.supabase.SupabaseChatRepository
import com.chowdash.core.supabase.SupabaseClientFactory
import com.chowdash.core.supabase.SupabaseConfig
import com.chowdash.core.supabase.SupabaseOrderRepository
import com.chowdash.core.supabase.SupabaseRiderRepository
import com.chowdash.core.supabase.SupabaseStorageRepository
import com.chowdash.rider.location.AndroidLocationTracker
import com.chowdash.rider.location.LocationTracker
import com.chowdash.rider.media.AndroidRiderImageCompressor
import com.chowdash.rider.media.RiderImageCompressor

class RiderAppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val config = SupabaseConfig.fromBuildConfig()
    private val supabaseClient = SupabaseClientFactory.create(config)

    val authRepository: AuthRepository = SupabaseAuthRepository(supabaseClient)
    val catalogRepository: CatalogRepository = SupabaseCatalogRepository(supabaseClient)
    val orderRepository: OrderRepository = SupabaseOrderRepository(supabaseClient)
    val chatRepository: ChatRepository = SupabaseChatRepository(supabaseClient)
    val riderRepository: RiderRepository = SupabaseRiderRepository(supabaseClient)
    val storageRepository: StorageRepository = SupabaseStorageRepository(supabaseClient)
    val imageCompressor: RiderImageCompressor = AndroidRiderImageCompressor(appContext)
    val locationTracker: LocationTracker = AndroidLocationTracker(appContext)

    fun <T : ViewModel> viewModelFactory(creator: () -> T): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
        }
}
