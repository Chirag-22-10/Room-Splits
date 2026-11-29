package com.roomsplits.server

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.ApiErrorCode
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.model.User
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthRoutesTest {
    @Test
    fun signupCreatesAccountWithNormalisedEmail() = serverTest { client ->
        val response = client.post("/auth/signup") {
            json(SignupRequest("  Asha   Mehta ", "Asha@Example.com", "splitwise1"))
        }
        assertEquals(HttpStatusCode.Created, response.status)
        val session = response.body<AuthResponse>()
        assertEquals("Asha Mehta", session.user.name)
        assertEquals("asha@example.com", session.user.email)
        assertEquals("INR", session.user.defaultCurrency)
        assertTrue(session.tokens.accessToken.isNotBlank() && session.tokens.refreshToken.isNotBlank())
    }

    @Test
    fun signupRejectsDuplicatesAndBadInput() = serverTest { client ->
        client.signup()
        val duplicate = client.post("/auth/signup") { json(SignupRequest("Other", "ASHA@example.com", "another1")) }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)

        val invalid = client.post("/auth/signup") { json(SignupRequest("", "nope", "short")) }
        assertEquals(HttpStatusCode.UnprocessableEntity, invalid.status)
        val error = invalid.body<ApiErrorBody>()
        assertEquals(ApiErrorCode.VALIDATION, error.code)
        assertEquals(setOf("name", "email", "password"), error.fields.keys)
    }

    @Test
    fun loginChecksPasswordWithoutRevealingAccounts() = serverTest { client ->
        client.signup()
        val wrongPassword = client.post("/auth/login") { json(LoginRequest("asha@example.com", "wrongpass1")) }
        val unknownEmail = client.post("/auth/login") { json(LoginRequest("nobody@example.com", "splitwise1")) }
        assertEquals(HttpStatusCode.Unauthorized, wrongPassword.status)
        assertEquals(HttpStatusCode.Unauthorized, unknownEmail.status)
        assertEquals(wrongPassword.body<ApiErrorBody>().message, unknownEmail.body<ApiErrorBody>().message)

        val ok = client.post("/auth/login") { json(LoginRequest(" ASHA@example.com", "splitwise1")) }
        assertEquals(HttpStatusCode.OK, ok.status)
    }

    @Test
    fun meRequiresAValidAccessToken() = serverTest { client ->
        val session = client.signup()
        assertEquals(HttpStatusCode.Unauthorized, client.get("/me").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/me") { bearerAuth("not-a-jwt") }.status)

        val me = client.get("/me") { auth(session) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals(session.user, me.body<User>())
    }

    @Test
    fun refreshRotatesAndDetectsReuse() = serverTest { client ->
        val session = client.signup()
        val first = client.post("/auth/refresh") { json(RefreshRequest(session.tokens.refreshToken)) }
        assertEquals(HttpStatusCode.OK, first.status)
        val rotated = first.body<AuthResponse>()
        assertNotEquals(session.tokens.refreshToken, rotated.tokens.refreshToken)

        // Replaying the consumed token looks like theft: it fails and kills the newer token too.
        val replay = client.post("/auth/refresh") { json(RefreshRequest(session.tokens.refreshToken)) }
        assertEquals(HttpStatusCode.Unauthorized, replay.status)
        val afterReuse = client.post("/auth/refresh") { json(RefreshRequest(rotated.tokens.refreshToken)) }
        assertEquals(HttpStatusCode.Unauthorized, afterReuse.status)
    }

    @Test
    fun logoutRevokesTheRefreshToken() = serverTest { client ->
        val session = client.signup()
        val logout = client.post("/auth/logout") { json(RefreshRequest(session.tokens.refreshToken)) }
        assertEquals(HttpStatusCode.NoContent, logout.status)
        val refresh = client.post("/auth/refresh") { json(RefreshRequest(session.tokens.refreshToken)) }
        assertEquals(HttpStatusCode.Unauthorized, refresh.status)
    }

    @Test
    fun authEndpointsAreRateLimited() = serverTest(testConfig(authRequestsPerMinute = 3)) { client ->
        repeat(3) { client.post("/auth/login") { json(LoginRequest("a@b.co", "whatever1")) } }
        val limited = client.post("/auth/login") { json(LoginRequest("a@b.co", "whatever1")) }
        assertEquals(HttpStatusCode.TooManyRequests, limited.status)
        assertEquals("rate_limited", limited.body<ApiErrorBody>().code)
    }
}
