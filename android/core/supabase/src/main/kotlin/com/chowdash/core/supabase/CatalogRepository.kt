package com.chowdash.core.supabase

import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.VendorDetail
import com.chowdash.core.model.VendorSummary

interface CatalogRepository {
    suspend fun getPlatformSettings(): Result<PlatformSettings>

    suspend fun getDeliveryZones(): Result<List<DeliveryZone>>

    suspend fun getCampusLocations(): Result<List<CampusLocation>>

    suspend fun getVendors(): Result<List<VendorSummary>>

    suspend fun getAllMenuItems(): Result<List<MenuItem>>

    suspend fun getVendorDetail(vendorId: Long): Result<VendorDetail>

    suspend fun getFavoriteVendorIds(): Result<Set<Long>>

    suspend fun setFavorite(vendorId: Long, isFavorite: Boolean): Result<Unit>
}
