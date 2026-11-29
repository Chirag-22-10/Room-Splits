package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.SerializationException
import kotlin.coroutines.cancellation.CancellationException

/** Runs a network call and turns thrown exceptions into [AppError]s. */
suspend inline fun <T> apiCall(block: () -> AppResult<T>): AppResult<T> = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: SerializationException) {
    AppResult.Failure(AppError.Unexpected())
} catch (e: Exception) {
    AppResult.Failure(AppError.Network)
}

suspend inline fun <reified T> HttpResponse.toResult(): AppResult<T> = if (status.isSuccess()) {
    @Suppress("UNCHECKED_CAST")
    AppResult.Success(if (T::class == Unit::class) Unit as T else body<T>())
} else {
    AppResult.Failure(toAppError())
}

suspend fun HttpResponse.toAppError(): AppError {
    val body = try {
        body<ApiErrorBody>()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    val message = body?.message
    return when (status.value) {
        400, 422 -> AppError.Validation(message ?: "Please check what you entered.", body?.fields.orEmpty())
        401 -> message?.let { AppError.Unauthorized(it) } ?: AppError.Unauthorized()
        429 -> message?.let { AppError.TooManyRequests(it) } ?: AppError.TooManyRequests()
        403 -> message?.let { AppError.Forbidden(it) } ?: AppError.Forbidden()
        404 -> message?.let { AppError.NotFound(it) } ?: AppError.NotFound()
        409 -> AppError.Conflict(message ?: "That conflicts with a change someone else made. Refresh and try again.")
        in 500..599 -> AppError.Server()
        else -> AppError.Unexpected()
    }
}
