package com.chowdash.vendor.navigation

import kotlinx.serialization.Serializable

@Serializable
data object Auth

@Serializable
data object Gate

@Serializable
data class Application(val prefillVendorId: Long? = null)

@Serializable
data object Orders

@Serializable
data class OrderDetail(val orderId: Long)

@Serializable
data object Menu

@Serializable
data class MenuItemEditor(
    val vendorId: Long,
    val itemId: Long? = null,
)

@Serializable
data class OptionGroupsEditor(
    val vendorId: Long,
    val menuItemId: Long,
    val itemName: String,
)

@Serializable
data object Earnings

@Serializable
data object StoreSettings
