package dev.livin.nammaoorufood.network

import kotlinx.serialization.Serializable

@Serializable
data class CustomerPushTokenRequest(val token: String)
