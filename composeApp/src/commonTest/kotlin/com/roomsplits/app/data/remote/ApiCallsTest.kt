package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiCallsTest {
    @Serializable
    data class Pong(val message: String)

    private val config = AppConfig(apiBaseUrl = "https://api.test", debug = false)
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun client(status: HttpStatusCode, body: String) =
        createHttpClient(MockEngine { respond(body, status, json) }, config)

    @Test
    fun successBodyIsDecoded() = runTest {
        val result =
            apiCall { client(HttpStatusCode.OK, """{"message":"pong","extra":1}""").get("ping").toResult<Pong>() }
        assertEquals(AppResult.Success(Pong("pong")), result)
    }

    @Test
    fun requestsUseTheConfiguredBaseUrl() = runTest {
        var seen = ""
        val http = createHttpClient(
            MockEngine { request ->
                seen = request.url.toString()
                respond("")
            },
            config,
        )
        apiCall { http.get("groups/1").toResult<Unit>() }
        assertEquals("https://api.test/groups/1", seen)
    }

    @Test
    fun validationErrorsKeepFieldMessages() = runTest {
        val body = AppJson.encodeToString(
            ApiErrorBody.serializer(),
            ApiErrorBody("validation", "Check the form", mapOf("email" to "Already registered")),
        )
        val result = apiCall { client(HttpStatusCode.UnprocessableEntity, body).get("x").toResult<Pong>() }
        assertEquals(
            AppResult.Failure(AppError.Validation("Check the form", mapOf("email" to "Already registered"))),
            result,
        )
    }

    @Test
    fun statusCodesMapToErrors() = runTest {
        suspend fun errorFor(status: HttpStatusCode) =
            (apiCall { client(status, "not json").get("x").toResult<Pong>() } as AppResult.Failure).error

        assertEquals(AppError.Unauthorized(), errorFor(HttpStatusCode.Unauthorized))
        assertEquals(AppError.TooManyRequests(), errorFor(HttpStatusCode.TooManyRequests))
        assertEquals(AppError.NotFound(), errorFor(HttpStatusCode.NotFound))
        assertEquals(AppError.Server(), errorFor(HttpStatusCode.ServiceUnavailable))
    }

    @Test
    fun thrownExceptionsBecomeNetworkErrors() = runTest {
        val http = createHttpClient(MockEngine { throw IOException("no route to host") }, config)
        assertEquals(AppResult.Failure(AppError.Network), apiCall { http.get("x").toResult<Pong>() })
    }
}
