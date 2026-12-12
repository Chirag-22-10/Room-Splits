package com.roomsplits.server.activity

import com.roomsplits.server.db.ActivityTable
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.GroupMembersTable
import com.roomsplits.server.db.GroupsTable
import com.roomsplits.server.db.UsersTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.model.Activity
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityPage
import com.roomsplits.shared.model.ActivityType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The feed for everything in the groups a user is currently in, newest first. */
class ActivityService(private val db: AppDatabase) {
    suspend fun page(userId: Uuid, before: String?, limit: Int): ActivityPage = db.query {
        val size = limit.coerceIn(1, MAX_PAGE)
        val cursor = before?.let(::parseCursor)
        val groupIds = GroupMembersTable.selectAll()
            .where { (GroupMembersTable.userId eq userId) and GroupMembersTable.removedAt.isNull() }
            .map { it[GroupMembersTable.groupId] }
        val groups = if (groupIds.isEmpty()) {
            emptyMap()
        } else {
            GroupsTable.selectAll()
                .where { (GroupsTable.id inList groupIds) and GroupsTable.deletedAt.isNull() }
                .associate { it[GroupsTable.id] to it[GroupsTable.name] }
        }
        if (groups.isEmpty()) return@query ActivityPage(emptyList())

        // Keyset paging: (created_at, id) strictly before the cursor, so new activity never shifts pages.
        val rows = ActivityTable.selectAll()
            .where {
                val inGroups = ActivityTable.groupId inList groups.keys
                if (cursor == null) {
                    inGroups
                } else {
                    val (time, id) = cursor
                    inGroups and (
                        (ActivityTable.createdAt less time.toDb()) or
                            ((ActivityTable.createdAt eq time.toDb()) and (ActivityTable.id less id))
                        )
                }
            }
            .orderBy(ActivityTable.createdAt to SortOrder.DESC, ActivityTable.id to SortOrder.DESC)
            .limit(size + 1)
            .toList()
        val page = rows.take(size)
        val actors = page.map { it[ActivityTable.actorId] }.distinct().let { ids ->
            if (ids.isEmpty()) {
                emptyMap()
            } else {
                UsersTable.selectAll().where { UsersTable.id inList ids }.associate {
                    it[UsersTable.id] to
                        it[UsersTable.name]
                }
            }
        }
        val items = page.map { row ->
            Activity(
                id = row[ActivityTable.id].toString(),
                groupId = row[ActivityTable.groupId].toString(),
                groupName = groups.getValue(row[ActivityTable.groupId]),
                actorUserId = row[ActivityTable.actorId].toString(),
                actorName = actors[row[ActivityTable.actorId]] ?: "Someone",
                type = ActivityType.valueOf(row[ActivityTable.type]),
                entityId = row[ActivityTable.entityId]?.toString(),
                details = runCatching {
                    AppJson.decodeFromString(ActivityDetails.serializer(), row[ActivityTable.details])
                }.getOrDefault(ActivityDetails()),
                createdAt = row[ActivityTable.createdAt].fromDb(),
            )
        }
        val next = if (rows.size >
            size
        ) {
            page.last().let { cursorOf(it[ActivityTable.createdAt].fromDb(), it[ActivityTable.id]) }
        } else {
            null
        }
        ActivityPage(items, next)
    }

    private fun cursorOf(time: Instant, id: Uuid) = "${time.toEpochMilliseconds()}_$id"

    private fun parseCursor(raw: String): Pair<Instant, Uuid> {
        val (millis, id) = raw.split('_', limit = 2).takeIf { it.size == 2 }
            ?: throw ValidationException("That page link isn't valid.")
        return runCatching { Instant.fromEpochMilliseconds(millis.toLong()) to Uuid.parse(id) }.getOrNull()
            ?: throw ValidationException("That page link isn't valid.")
    }

    companion object {
        const val MAX_PAGE = 100
    }
}
