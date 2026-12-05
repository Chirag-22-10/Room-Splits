package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.isSuccess
import kotlin.time.Instant

class ExpenseApi(private val http: HttpClient) {
    /** All expenses, or with [updatedSince] only changes since then, deletions included as tombstones. */
    suspend fun list(groupId: String, updatedSince: Instant? = null): AppResult<List<Expense>> = apiCall {
        http.get("groups/$groupId/expenses") {
            updatedSince?.let { parameter("updatedSince", it.toString()) }
        }.toResult()
    }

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

    suspend fun uploadReceipt(groupId: String, id: String, bytes: ByteArray, contentType: String): AppResult<Expense> =
        apiCall {
            http.put("groups/$groupId/expenses/$id/receipt") {
                setBody(ByteArrayContent(bytes, ContentType.parse(contentType)))
            }.toResult()
        }

    suspend fun receipt(groupId: String, id: String): AppResult<ByteArray> = apiCall {
        val response = http.get("groups/$groupId/expenses/$id/receipt")
        if (response.status.isSuccess()) {
            AppResult.Success(
                response.readRawBytes(),
            )
        } else {
            AppResult.Failure(response.toAppError())
        }
    }

    suspend fun removeReceipt(groupId: String, id: String): AppResult<Expense> =
        apiCall { http.delete("groups/$groupId/expenses/$id/receipt").toResult() }
}
