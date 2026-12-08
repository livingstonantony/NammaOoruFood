package dev.livin.nammaoorufood.plugins

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class ApiExceptionHandler {
    private val log = LoggerFactory.getLogger(ApiExceptionHandler::class.java)

    @ExceptionHandler(ApiException::class)
    fun apiException(exception: ApiException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(exception.status)
            .body(ErrorResponse(exception.code, exception.message ?: exception.code))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun malformedRequest(): ResponseEntity<ErrorResponse> =
        ResponseEntity.badRequest().body(ErrorResponse("VALIDATION_ERROR", "Malformed request body"))

    @ExceptionHandler(NoResourceFoundException::class)
    fun notFound(): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse("NOT_FOUND", "Resource not found"))

    @ExceptionHandler(Throwable::class)
    fun unexpected(exception: Throwable): ResponseEntity<ErrorResponse> {
        log.error("Unhandled API error", exception)
        return ResponseEntity.internalServerError()
            .body(ErrorResponse("INTERNAL_ERROR", "Something went wrong"))
    }
}
