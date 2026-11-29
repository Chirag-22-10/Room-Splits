package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

class AuthApi(private val http: HttpClient) {
    suspend fun signup(request: SignupRequest): AppResult<AuthResponse> =
        apiCall { http.post("auth/signup") { jsonBody(request) }.toResult() }

    suspend fun login(request: LoginRequest): AppResult<AuthResponse> =
        apiCall { http.post("auth/login") { jsonBody(request) }.toResult() }

    suspend fun refresh(request: RefreshRequest): AppResult<AuthResponse> =
        apiCall { http.post("auth/refresh") { jsonBody(request) }.toResult() }

    suspend fun logout(request: RefreshRequest): AppResult<Unit> =
        apiCall { http.post("auth/logout") { jsonBody(request) }.toResult() }

    suspend fun me(): AppResult<User> = apiCall { http.get("me").toResult() }
}

inline fun <reified T> HttpRequestBuilder.jsonBody(body: T) {
    contentType(ContentType.Application.Json)
    setBody(body)
}
