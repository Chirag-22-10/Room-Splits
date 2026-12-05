package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess

class GroupApi(private val http: HttpClient) {
    suspend fun list(): AppResult<List<Group>> = apiCall { http.get("groups").toResult() }

    suspend fun get(id: String): AppResult<Group> = apiCall { http.get("groups/$id").toResult() }

    suspend fun create(request: CreateGroupRequest): AppResult<Group> =
        apiCall { http.post("groups") { jsonBody(request) }.toResult() }

    suspend fun update(id: String, request: UpdateGroupRequest): AppResult<Group> =
        apiCall { http.patch("groups/$id") { jsonBody(request) }.toResult() }

    suspend fun delete(id: String): AppResult<Unit> = apiCall { http.delete("groups/$id").toResult() }

    suspend fun addMember(groupId: String, request: AddMemberRequest): AppResult<Group> =
        apiCall { http.post("groups/$groupId/members") { jsonBody(request) }.toResult() }

    suspend fun leave(groupId: String): AppResult<Unit> = apiCall { http.post("groups/$groupId/leave").toResult() }

    suspend fun createInvite(groupId: String): AppResult<GroupInvite> =
        apiCall { http.post("groups/$groupId/invites").toResult() }

    suspend fun previewInvite(code: String): AppResult<InvitePreview> = apiCall { http.get("invites/$code").toResult() }

    suspend fun acceptInvite(code: String): AppResult<Group> = apiCall { http.post("invites/$code/accept").toResult() }

    /** The printable PDF summary of a group. */
    suspend fun summaryPdf(groupId: String): AppResult<ByteArray> = apiCall {
        val response = http.get("groups/$groupId/summary.pdf")
        if (response.status.isSuccess()) {
            AppResult.Success(
                response.readRawBytes(),
            )
        } else {
            AppResult.Failure(response.toAppError())
        }
    }

    suspend fun addFriend(request: AddMemberRequest): AppResult<Group> =
        apiCall { http.post("friends") { jsonBody(request) }.toResult() }

    suspend fun removeMember(groupId: String, memberId: String): AppResult<Group> =
        apiCall { http.delete("groups/$groupId/members/$memberId").toResult() }
}
