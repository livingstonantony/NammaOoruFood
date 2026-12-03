package dev.livin.nammaoorufood.push

import dev.livin.nammaoorufood.auth.JWT_AUTH
import dev.livin.nammaoorufood.auth.principalOrThrow
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.customerPushRoutes(service: CustomerPushTokenService) {
    authenticate(JWT_AUTH) {
        route("/customer/push-tokens") {
            post {
                service.register(call.principalOrThrow(), call.receive<CustomerPushTokenRequest>().token)
                call.respond(HttpStatusCode.NoContent)
            }
            delete {
                service.remove(call.principalOrThrow(), call.receive<CustomerPushTokenRequest>().token)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
