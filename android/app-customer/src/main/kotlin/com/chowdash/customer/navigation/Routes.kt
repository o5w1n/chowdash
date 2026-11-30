package com.chowdash.customer.navigation

import kotlinx.serialization.Serializable

@Serializable
object Home

@Serializable
data class Browse(val initialCategory: String? = null)

@Serializable
object Orders

@Serializable
object Account

@Serializable
data class Store(val vendorId: Long)

@Serializable
object Checkout

@Serializable
data class OrderTracking(val orderId: Long)

@Serializable
data class OrderChat(val orderId: Long)

@Serializable
data class Auth(val returnToCheckout: Boolean = false)
