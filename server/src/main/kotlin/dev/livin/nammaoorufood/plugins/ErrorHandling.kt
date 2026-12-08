package dev.livin.nammaoorufood.plugins

import kotlinx.serialization.Serializable
import org.springframework.http.HttpStatus

@Serializable
data class ErrorResponse(val code: String, val message: String)

open class ApiException(val status: HttpStatus, val code: String, message: String) : RuntimeException(message)

class ValidationException(message: String) : ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message)
class NotFoundException(message: String) : ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", message)
class ConflictException(message: String) : ApiException(HttpStatus.CONFLICT, "CONFLICT", message)
class UnauthorizedException(message: String = "Authentication required") :
    ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message)
class ForbiddenException(message: String = "Access denied") :
    ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message)
