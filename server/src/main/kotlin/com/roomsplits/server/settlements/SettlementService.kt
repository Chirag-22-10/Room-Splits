package com.roomsplits.server.settlements

import com.roomsplits.server.activity.recordActivity
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.SettlementsTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.groups.GroupService
import com.roomsplits.server.plugins.ConflictException
import com.roomsplits.server.plugins.ResourceNotFoundException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.SettlementRequest
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.validation.SettlementValidation
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Payments between members of a group. Any member can record or delete one; outsiders get 404. */
class SettlementService(private val db: AppDatabase, private val groups: GroupService, private val clock: Clock) {
    suspend fun list(userId: Uuid, groupId: Uuid): List<Settlement> = db.query {
        with(groups) { loadForMember(userId, groupId) }
        SettlementsTable.selectAll()
            .where { (SettlementsTable.groupId eq groupId) and SettlementsTable.deletedAt.isNull() }
            .orderBy(SettlementsTable.paidOn to SortOrder.DESC, SettlementsTable.createdAt to SortOrder.DESC)
            .map { it.toSettlement() }
    }

    suspend fun create(userId: Uuid, groupId: Uuid, request: SettlementRequest): Settlement = db.query {
        val group = with(groups) { loadForMember(userId, groupId) }
        val id = runCatching { Uuid.parse(request.id) }.getOrNull()
            ?: throw ValidationException("That payment id isn't valid.", mapOf("id" to "Invalid id"))
        SettlementsTable.selectAll().where { SettlementsTable.id eq id }.singleOrNull()?.let { existing ->
            if (existing[SettlementsTable.groupId] != groupId) throw ResourceNotFoundException()
            if (existing[SettlementsTable.deletedAt] != null) throw ConflictException("This payment was deleted.")
            return@query existing.toSettlement()
        }
        val errors = SettlementValidation.errors(request, group.members.mapTo(mutableSetOf()) { it.id })
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
        val now = clock.now().toDb()
        SettlementsTable.insert {
            it[SettlementsTable.id] = id
            it[SettlementsTable.groupId] = groupId
            it[fromMember] = Uuid.parse(request.fromMemberId)
            it[toMember] = Uuid.parse(request.toMemberId)
            it[amount] = request.amount
            it[currency] = request.currency.uppercase()
            it[paidOn] = request.date.toJavaLocalDate()
            it[note] = request.note?.trim()?.takeIf(String::isNotEmpty)
            it[method] = request.method?.trim()?.takeIf(String::isNotEmpty)
            it[createdBy] = userId
            it[createdAt] = now
            it[updatedAt] = now
        }
        groups.touch(groupId)
        val names = group.members.associate { it.id to it.name }
        recordActivity(
            groupId,
            userId,
            ActivityType.PAYMENT_ADDED,
            clock.now(),
            id,
            ActivityDetails(
                amount = request.amount,
                currency = request.currency.uppercase(),
                memberName = names[request.fromMemberId],
                otherMemberName = names[request.toMemberId],
                description = request.note?.trim()?.takeIf(String::isNotEmpty),
            ),
        )
        SettlementsTable.selectAll().where { SettlementsTable.id eq id }.single().toSettlement()
    }

    suspend fun delete(userId: Uuid, groupId: Uuid, settlementId: Uuid) = db.query {
        val group = with(groups) { loadForMember(userId, groupId) }
        val existing = SettlementsTable.selectAll()
            .where { (SettlementsTable.id eq settlementId) and (SettlementsTable.groupId eq groupId) }
            .singleOrNull()
        val updated = SettlementsTable.update({
            (SettlementsTable.id eq settlementId) and (SettlementsTable.groupId eq groupId) and
                SettlementsTable.deletedAt.isNull()
        }) {
            it[deletedAt] = clock.now().toDb()
            it[updatedAt] = clock.now().toDb()
        }
        if (updated == 0 || existing == null) throw ResourceNotFoundException("We couldn't find that payment.")
        groups.touch(groupId)
        // Names from the member list where possible; a removed member's name is still in the activity it was added with.
        val names = group.members.associate { it.id to it.name }
        recordActivity(
            groupId,
            userId,
            ActivityType.PAYMENT_DELETED,
            clock.now(),
            settlementId,
            ActivityDetails(
                amount = existing[SettlementsTable.amount],
                currency = existing[SettlementsTable.currency],
                memberName = names[existing[SettlementsTable.fromMember].toString()],
                otherMemberName = names[existing[SettlementsTable.toMember].toString()],
            ),
        )
    }

    private fun ResultRow.toSettlement() = Settlement(
        id = this[SettlementsTable.id].toString(),
        groupId = this[SettlementsTable.groupId].toString(),
        fromMemberId = this[SettlementsTable.fromMember].toString(),
        toMemberId = this[SettlementsTable.toMember].toString(),
        amount = this[SettlementsTable.amount],
        currency = this[SettlementsTable.currency],
        date = this[SettlementsTable.paidOn].toKotlinLocalDate(),
        note = this[SettlementsTable.note],
        method = this[SettlementsTable.method],
        createdBy = this[SettlementsTable.createdBy].toString(),
        createdAt = this[SettlementsTable.createdAt].fromDb(),
        updatedAt = this[SettlementsTable.updatedAt].fromDb(),
    )
}
