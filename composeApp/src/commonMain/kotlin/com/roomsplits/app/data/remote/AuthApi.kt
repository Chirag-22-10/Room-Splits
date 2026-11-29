package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.api.UpdateProfileRequest
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

class AuthApi(private val http: HttpClient) {
    suspend fun signup(request: SignupRequest): AppResult<AuthResponse> = postAuth("auth/signup", request)

    suspend fun login(request: LoginRequest): AppResult<AuthResponse> = postAuth("auth/login", request)

    suspend fun refresh(request: RefreshRequest): AppResult<AuthResponse> = postAuth("auth/refresh", request)

    suspend fun logout(request: RefreshRequest): AppResult<Unit> = postAuth("auth/logout", request)

    suspend fun me(): AppResult<User> = apiCall { http.get("me").toResult() }

    suspend fun updateProfile(request: UpdateProfileRequest): AppResult<User> =
        apiCall { http.patch("me") { jsonBody(request) }.toResult() }

    private suspend inline fun <reified B, reified T> postAuth(path: String, body: B): AppResult<T> = apiCall {
        http.post(path) {
            skipAuth()
            jsonBody(body)
        }.toResult()
    }
}

inline fun <reified T> HttpRequestBuilder.jsonBody(body: T) {
    contentType(ContentType.Application.Json)
    setBody(body)
}
