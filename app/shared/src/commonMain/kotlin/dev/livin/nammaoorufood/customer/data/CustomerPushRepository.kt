package dev.livin.nammaoorufood.customer.data

import dev.livin.nammaoorufood.auth.ApiResult
import dev.livin.nammaoorufood.network.CustomerPushTokenRequest
import dev.livin.nammaoorufood.network.apiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.path

interface CustomerPushRepository {
    suspend fun registerPushToken(token: String): ApiResult<Unit>
}

class KtorCustomerPushRepository(private val client: HttpClient) : CustomerPushRepository {
    override suspend fun registerPushToken(token: String) = client.apiCall<Unit> {
        method = HttpMethod.Post
        url.path("customer/push-tokens")
        contentType(ContentType.Application.Json)
        setBody(CustomerPushTokenRequest(token))
    }
}
