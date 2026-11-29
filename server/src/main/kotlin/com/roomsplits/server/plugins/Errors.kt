package com.roomsplits.server.plugins

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.ApiErrorCode
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.NotFoundException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond

/** Throw from any route to answer with a typed [ApiErrorBody]. */
open class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    val fields: Map<String, String> = emptyMap(),
) : RuntimeException(message)

class ValidationException(message: String, fields: Map<String, String> = emptyMap()) :
    ApiException(HttpStatusCode.UnprocessableEntity, ApiErrorCode.VALIDATION, message, fields)

class UnauthorizedException(message: String = "Please log in to continue.") :
    ApiException(HttpStatusCode.Unauthorized, ApiErrorCode.UNAUTHORIZED, message)

class ForbiddenException(message: String = "You don't have access to this.") :
    ApiException(HttpStatusCode.Forbidden, ApiErrorCode.FORBIDDEN, message)

class ResourceNotFoundException(message: String = "We couldn't find that.") :
    ApiException(HttpStatusCode.NotFound, ApiErrorCode.NOT_FOUND, message)

class ConflictException(message: String) : ApiException(HttpStatusCode.Conflict, ApiErrorCode.CONFLICT, message)

fun Application.configureErrors() {
    install(StatusPages) {
        exception<ApiException> { call, e ->
            call.respond(e.status, ApiErrorBody(e.code, e.message, e.fields))
        }
        exception<BadRequestException> { call, _ ->
            call.respond(
                HttpStatusCode.BadRequest,
                ApiErrorBody(ApiErrorCode.VALIDATION, "The request couldn't be read. Check the data and try again."),
            )
        }
        exception<NotFoundException> { call, _ ->
            call.respond(HttpStatusCode.NotFound, ApiErrorBody(ApiErrorCode.NOT_FOUND, "We couldn't find that."))
        }
        exception<Throwable> { call, e ->
            call.application.log.error("Unhandled error on ${call.request.local.uri}", e)
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiErrorBody(ApiErrorCode.INTERNAL, "Something went wrong on our side. Please try again."),
            )
        }
        status(HttpStatusCode.TooManyRequests) { call, status ->
            call.respond(
                status,
                ApiErrorBody(ApiErrorCode.RATE_LIMITED, "Too many attempts. Wait a minute and try again."),
            )
        }
        status(HttpStatusCode.NotFound) { call, status ->
            call.respond(status, ApiErrorBody(ApiErrorCode.NOT_FOUND, "There's nothing at this address."))
        }
    }
}
