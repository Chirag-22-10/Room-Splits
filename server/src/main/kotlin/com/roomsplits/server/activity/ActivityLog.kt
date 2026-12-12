package com.roomsplits.server.activity

import com.roomsplits.server.db.ActivityTable
import com.roomsplits.server.db.toDb
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import org.jetbrains.exposed.v1.jdbc.insert
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Records an activity entry. Call it inside the transaction that makes the change, so the feed
 * and the data can never disagree (both happen, or neither does).
 */
fun recordActivity(
    groupId: Uuid,
    actorId: Uuid,
    type: ActivityType,
    at: Instant,
    entityId: Uuid? = null,
    details: ActivityDetails = ActivityDetails(),
) {
    ActivityTable.insert {
        it[id] = Uuid.random()
        it[ActivityTable.groupId] = groupId
        it[ActivityTable.actorId] = actorId
        it[ActivityTable.type] = type.name
        it[ActivityTable.entityId] = entityId
        it[ActivityTable.details] = AppJson.encodeToString(ActivityDetails.serializer(), details)
        it[createdAt] = at.toDb()
    }
}
