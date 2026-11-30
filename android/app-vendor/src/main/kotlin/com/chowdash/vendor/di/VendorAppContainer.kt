package com.chowdash.vendor.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.core.supabase.SupabaseAuthRepository
import com.chowdash.core.supabase.SupabaseCatalogRepository
import com.chowdash.core.supabase.SupabaseClientFactory
import com.chowdash.core.supabase.SupabaseConfig
import com.chowdash.core.supabase.SupabaseStorageRepository
import com.chowdash.core.supabase.SupabaseVendorRepository
import com.chowdash.core.supabase.VendorRepository
import com.chowdash.vendor.media.ImageCompressor
import com.chowdash.vendor.media.VendorImageCompressor

class VendorAppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val config = SupabaseConfig.fromBuildConfig()
    private val supabaseClient = SupabaseClientFactory.create(config)

    val authRepository: AuthRepository = SupabaseAuthRepository(supabaseClient)
    val catalogRepository: CatalogRepository = SupabaseCatalogRepository(supabaseClient)
    val vendorRepository: VendorRepository = SupabaseVendorRepository(supabaseClient)
    val storageRepository: StorageRepository = SupabaseStorageRepository(supabaseClient)
    val imageCompressor: ImageCompressor = VendorImageCompressor(appContext)

    fun <T : ViewModel> viewModelFactory(creator: () -> T): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
        }
}
