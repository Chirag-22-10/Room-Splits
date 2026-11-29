package com.roomsplits.server

import com.roomsplits.server.routes.HealthResponse
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.ApiErrorCode
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ApplicationTest {
    @Test
    fun healthReportsDatabaseStatus() = serverTest { client ->
        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(HealthResponse("ok", "ok", AppInfo.VERSION), response.body())
    }

    @Test
    fun unknownRoutesReturnJsonErrors() = serverTest { client ->
        val response = client.get("/nope")
        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals(ApiErrorCode.NOT_FOUND, response.body<ApiErrorBody>().code)
    }

    @Test
    fun everyResponseCarriesARequestId() = serverTest { client ->
        assertNotNull(client.get("/").headers[HttpHeaders.XRequestId])
        val echoed = client.get("/") { header(HttpHeaders.XRequestId, "trace-123") }
        assertEquals("trace-123", echoed.headers[HttpHeaders.XRequestId])
    }

    @Test
    fun corsAllowsOnlyConfiguredOrigins() = serverTest { client ->
        val allowed = client.options("/health") {
            header(HttpHeaders.Origin, "http://localhost:3000")
            header(HttpHeaders.AccessControlRequestMethod, "GET")
        }
        assertEquals("http://localhost:3000", allowed.headers[HttpHeaders.AccessControlAllowOrigin])

        val denied = client.get("/health") { header(HttpHeaders.Origin, "https://evil.example") }
        assertNull(denied.headers[HttpHeaders.AccessControlAllowOrigin])
    }
}
