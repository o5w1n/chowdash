package com.chowdash.rider.navigation

import kotlinx.serialization.Serializable

@Serializable
data object Auth

@Serializable
data object Gate

@Serializable
data class Application(
    val prefillExisting: Boolean = false,
)

@Serializable
data object Jobs

@Serializable
data object ActiveDelivery

@Serializable
data class OrderChat(
    val orderId: Long,
    val isChatWritable: Boolean,
)

@Serializable
data object Earnings

@Serializable
data object Profile
