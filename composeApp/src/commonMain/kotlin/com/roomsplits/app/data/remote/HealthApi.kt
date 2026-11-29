package com.roomsplits.app.data.remote

import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get

class HealthApi(private val http: HttpClient) {
    suspend fun check(): AppResult<Unit> = apiCall { http.get("health").toResult() }
}
