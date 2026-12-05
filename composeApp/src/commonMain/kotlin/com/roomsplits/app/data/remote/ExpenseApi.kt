package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post

class ExpenseApi(private val http: HttpClient) {
    suspend fun list(groupId: String): AppResult<List<Expense>> =
        apiCall { http.get("groups/$groupId/expenses").toResult() }

    suspend fun get(groupId: String, id: String): AppResult<Expense> =
        apiCall { http.get("groups/$groupId/expenses/$id").toResult() }

    suspend fun create(groupId: String, request: ExpenseRequest): AppResult<Expense> =
        apiCall { http.post("groups/$groupId/expenses") { jsonBody(request) }.toResult() }

    suspend fun update(groupId: String, request: ExpenseRequest): AppResult<Expense> =
        apiCall { http.patch("groups/$groupId/expenses/${request.id}") { jsonBody(request) }.toResult() }

    suspend fun delete(groupId: String, id: String): AppResult<Unit> =
        apiCall { http.delete("groups/$groupId/expenses/$id").toResult() }

    suspend fun restore(groupId: String, id: String): AppResult<Expense> =
        apiCall { http.post("groups/$groupId/expenses/$id/restore").toResult() }
}
