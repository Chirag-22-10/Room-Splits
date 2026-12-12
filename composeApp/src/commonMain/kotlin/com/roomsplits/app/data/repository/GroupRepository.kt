package com.roomsplits.app.data.repository

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.RoomSplitsDatabase
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.result.onSuccess
import com.roomsplits.shared.validation.AuthValidation
import com.roomsplits.shared.validation.GroupValidation
import com.roomsplits.shared.validation.InviteCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

/**
 * Groups, offline-first: screens observe the local database, and every successful server call writes the
 * returned group back into it, so all observers update together.
 */
class GroupRepository(private val api: GroupApi, private val database: DatabaseProvider) {
    fun observeGroups(): Flow<List<Group>> = flow {
        val queries = database.get().groupQueries
        emitAll(
            queries.selectActive().asFlow().mapToList(Dispatchers.Default).map { rows ->
                rows.mapNotNull(::decode)
            },
        )
    }

    fun observeGroup(id: String): Flow<Group?> = flow {
        val queries = database.get().groupQueries
        emitAll(queries.selectById(id).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.let(::decode) })
    }

    /** Replaces the cache with the server's list; on failure (e.g. offline) the cache is left as it was. */
    suspend fun refresh(): AppResult<List<Group>> = api.list().onSuccess { groups ->
        val db = database.get()
        db.transaction {
            val keep = groups.mapTo(mutableSetOf()) { it.id }
            db.groupQueries.selectAllIds().awaitAsList().filterNot { it in keep }.forEach {
                db.groupQueries.deleteById(it)
            }
            groups.forEach { db.save(it) }
        }
    }

    suspend fun refreshGroup(id: String): AppResult<Group> {
        val result = api.get(id)
        when (result) {
            is AppResult.Success -> database.get().save(result.value)

            // Deleted on the server, or we were removed: drop it locally too.
            is AppResult.Failure -> if (result.error is AppError.NotFound) database.get().groupQueries.deleteById(id)
        }
        return result
    }

    suspend fun create(name: String, type: GroupType, currency: String): AppResult<Group> {
        val request = CreateGroupRequest(Uuid.random().toString(), AuthValidation.normalizeName(name), type, currency)
        val errors = GroupValidation.createErrors(request)
        if (errors.isNotEmpty()) return invalid(errors)
        return api.create(request).onSuccess { database.get().save(it) }
    }

    suspend fun update(id: String, request: UpdateGroupRequest): AppResult<Group> {
        val errors = GroupValidation.updateErrors(request)
        if (errors.isNotEmpty()) return invalid(errors)
        return api.update(id, request).onSuccess { database.get().save(it) }
    }

    suspend fun delete(id: String): AppResult<Unit> = api.delete(id).onSuccess { forget(id) }

    suspend fun addMember(groupId: String, name: String?, email: String?): AppResult<Group> {
        val request =
            AddMemberRequest(name?.trim()?.takeIf { it.isNotEmpty() }, email?.trim()?.takeIf { it.isNotEmpty() })
        val errors = GroupValidation.addMemberErrors(request)
        if (errors.isNotEmpty()) return invalid(errors)
        return api.addMember(groupId, request).onSuccess { database.get().save(it) }
    }

    suspend fun summaryPdf(groupId: String): AppResult<ByteArray> = api.summaryPdf(groupId)

    /** The 1:1 group with a friend, created the first time. */
    suspend fun addFriend(name: String?, email: String?): AppResult<Group> {
        val request =
            AddMemberRequest(name?.trim()?.takeIf { it.isNotEmpty() }, email?.trim()?.takeIf { it.isNotEmpty() })
        val errors = GroupValidation.addMemberErrors(request)
        if (errors.isNotEmpty()) return invalid(errors)
        return api.addFriend(request).onSuccess { database.get().save(it) }
    }

    suspend fun removeMember(groupId: String, memberId: String): AppResult<Group> =
        api.removeMember(groupId, memberId).onSuccess { database.get().save(it) }

    suspend fun leave(groupId: String): AppResult<Unit> = api.leave(groupId).onSuccess { forget(groupId) }

    suspend fun createInvite(groupId: String): AppResult<GroupInvite> = api.createInvite(groupId)

    suspend fun previewInvite(code: String): AppResult<InvitePreview> = withCode(code) { api.previewInvite(it) }

    /** Joins via an invite code and caches the group so it's ready to open. */
    suspend fun join(code: String): AppResult<Group> =
        withCode(code) { api.acceptInvite(it) }.onSuccess { database.get().save(it) }

    private inline fun <T> withCode(raw: String, call: (String) -> AppResult<T>): AppResult<T> {
        val code =
            InviteCodes.fromText(raw) ?: return invalid(mapOf("code" to "That doesn't look like an invite code."))
        return call(code)
    }

    /** Drops a group and everything cached under it (after leaving or deleting it). */
    suspend fun forget(id: String) {
        val db = database.get()
        db.transaction {
            db.groupQueries.deleteById(id)
            db.expenseQueries.deleteByGroup(id)
            db.settlementQueries.deleteByGroup(id)
        }
    }

    private suspend fun RoomSplitsDatabase.save(group: Group) {
        groupQueries.upsert(
            id = group.id,
            updated_at = group.updatedAt.toEpochMilliseconds(),
            archived = 0,
            json = AppJson.encodeToString(Group.serializer(), group),
        )
    }

    private fun decode(json: String): Group? = runCatching {
        AppJson.decodeFromString(Group.serializer(), json)
    }.getOrNull()

    private fun <T> invalid(fields: Map<String, String>): AppResult<T> =
        AppResult.Failure(AppError.Validation("Please fix the highlighted fields.", fields))
}
