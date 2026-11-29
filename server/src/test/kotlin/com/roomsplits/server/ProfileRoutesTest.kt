package com.roomsplits.server

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.UpdateProfileRequest
import com.roomsplits.shared.model.User
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileRoutesTest {
    @Test
    fun updatesNameAndCurrencyAndPersists() = serverTest { client ->
        val session = client.signup()
        val response = client.patch("/me") {
            auth(session)
            json(UpdateProfileRequest(name = "  Asha   M ", defaultCurrency = "usd"))
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val updated = response.body<User>()
        assertEquals("Asha M", updated.name)
        assertEquals("USD", updated.defaultCurrency)

        // A fresh login (another device) sees the change.
        val relogin = client.post("/auth/login") { json(LoginRequest("asha@example.com", "splitwise1")) }
        assertEquals("USD", relogin.body<com.roomsplits.shared.api.AuthResponse>().user.defaultCurrency)
        assertEquals(updated, client.get("/me") { auth(session) }.body<User>())
    }

    @Test
    fun partialUpdateKeepsOtherFields() = serverTest { client ->
        val session = client.signup()
        val updated = client.patch("/me") {
            auth(session)
            json(UpdateProfileRequest(defaultCurrency = "EUR"))
        }.body<User>()
        assertEquals(session.user.name, updated.name)
        assertEquals("EUR", updated.defaultCurrency)
    }

    @Test
    fun rejectsInvalidValuesAndAnonymousCalls() = serverTest { client ->
        val session = client.signup()
        val invalid = client.patch("/me") {
            auth(session)
            json(UpdateProfileRequest(name = " ", defaultCurrency = "XYZ"))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, invalid.status)
        assertEquals(setOf("name", "defaultCurrency"), invalid.body<ApiErrorBody>().fields.keys)

        assertEquals(HttpStatusCode.Unauthorized, client.patch("/me") { json(UpdateProfileRequest(name = "X")) }.status)
    }
}
