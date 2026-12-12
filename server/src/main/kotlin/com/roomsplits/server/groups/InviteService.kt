package com.roomsplits.server.groups

import com.roomsplits.server.activity.recordActivity
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.GroupInvitesTable
import com.roomsplits.server.db.GroupMembersTable
import com.roomsplits.server.db.GroupsTable
import com.roomsplits.server.db.UsersTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.plugins.ConflictException
import com.roomsplits.server.plugins.ResourceNotFoundException
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.validation.InviteCodes
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.security.SecureRandom
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/** Shareable invite codes. Anyone signed in with a valid code can join the group. */
class InviteService(
    private val db: AppDatabase,
    private val groups: GroupService,
    private val clock: Clock,
    private val appBaseUrl: String,
    private val lifetime: Duration = 14.days,
) {
    private val random = SecureRandom()

    /** Returns the group's current invite, creating one if there's none (or it expired). */
    suspend fun createInvite(userId: Uuid, groupId: Uuid): GroupInvite {
        groups.get(userId, groupId) // members only
        return db.query {
            val now = clock.now()
            val existing = GroupInvitesTable.selectAll()
                .where {
                    (GroupInvitesTable.groupId eq groupId) and GroupInvitesTable.revokedAt.isNull() and
                        (GroupInvitesTable.expiresAt greater now.toDb())
                }
                .firstOrNull()
            if (existing != null) return@query existing.toInvite()
            val code = generateSequence { newCode() }.first { candidate ->
                GroupInvitesTable.selectAll().where { GroupInvitesTable.code eq candidate }.empty()
            }
            GroupInvitesTable.insert {
                it[GroupInvitesTable.code] = code
                it[GroupInvitesTable.groupId] = groupId
                it[createdBy] = userId
                it[createdAt] = now.toDb()
                it[expiresAt] = (now + lifetime).toDb()
            }
            GroupInvite(code, link(code), now + lifetime)
        }
    }

    suspend fun preview(userId: Uuid, rawCode: String): InvitePreview = db.query {
        val invite = activeInvite(rawCode)
        val groupId = invite[GroupInvitesTable.groupId]
        val group = GroupsTable.selectAll()
            .where { (GroupsTable.id eq groupId) and GroupsTable.deletedAt.isNull() }
            .singleOrNull() ?: throw expired()
        val members = GroupMembersTable.selectAll()
            .where { (GroupMembersTable.groupId eq groupId) and GroupMembersTable.removedAt.isNull() }
            .toList()
        val inviter = UsersTable.selectAll().where { UsersTable.id eq invite[GroupInvitesTable.createdBy] }.single()
        InvitePreview(
            code = invite[GroupInvitesTable.code],
            groupName = group[GroupsTable.name],
            groupType = group[GroupsTable.type],
            memberCount = members.size,
            invitedBy = inviter[UsersTable.name],
            alreadyMember = members.any { it[GroupMembersTable.userId] == userId },
        )
    }

    /** Joins the group. If someone added this person as a placeholder with their email, that entry is claimed. */
    suspend fun accept(userId: Uuid, rawCode: String): Group {
        val groupId = db.query {
            val invite = activeInvite(rawCode)
            val groupId = invite[GroupInvitesTable.groupId]
            val active = (GroupMembersTable.groupId eq groupId) and GroupMembersTable.removedAt.isNull()
            val alreadyIn = GroupMembersTable.selectAll().where {
                active and (GroupMembersTable.userId eq userId)
            }.any()
            if (!alreadyIn) {
                val user = UsersTable.selectAll().where { UsersTable.id eq userId }.single()
                val isDirect = GroupsTable.selectAll().where { GroupsTable.id eq groupId }.single()[GroupsTable.type] ==
                    GroupType.DIRECT
                val placeholder = GroupMembersTable.selectAll()
                    .where {
                        val unclaimed = active and GroupMembersTable.userId.isNull()
                        // A 1:1 invite is for the friend it was made for, whatever email they signed up with.
                        if (isDirect) unclaimed else unclaimed and (GroupMembersTable.email eq user[UsersTable.email])
                    }
                    .firstOrNull()
                if (isDirect && placeholder == null) {
                    throw ConflictException("This invite was for someone else.")
                }
                val now = clock.now().toDb()
                if (placeholder != null) {
                    GroupMembersTable.update({ GroupMembersTable.id eq placeholder[GroupMembersTable.id] }) {
                        it[GroupMembersTable.userId] = userId
                        it[name] = user[UsersTable.name]
                    }
                } else {
                    GroupMembersTable.insert {
                        it[id] = Uuid.random()
                        it[GroupMembersTable.groupId] = groupId
                        it[GroupMembersTable.userId] = userId
                        it[name] = user[UsersTable.name]
                        it[email] = user[UsersTable.email]
                        it[role] = MemberRole.MEMBER
                        it[joinedAt] = now
                    }
                }
                GroupsTable.update({ GroupsTable.id eq groupId }) { it[updatedAt] = now }
                recordActivity(
                    groupId,
                    userId,
                    ActivityType.MEMBER_JOINED,
                    clock.now(),
                    details = ActivityDetails(memberName = user[UsersTable.name]),
                )
            }
            groupId
        }
        return groups.get(userId, groupId)
    }

    private fun activeInvite(rawCode: String): ResultRow {
        val code = InviteCodes.normalize(rawCode) ?: throw expired()
        return GroupInvitesTable.selectAll()
            .where {
                (GroupInvitesTable.code eq code) and GroupInvitesTable.revokedAt.isNull() and
                    (GroupInvitesTable.expiresAt greater clock.now().toDb())
            }
            .singleOrNull() ?: throw expired()
    }

    private fun expired() = ResourceNotFoundException("This invite has expired or doesn't exist. Ask for a new one.")

    private fun newCode(): String = buildString {
        repeat(InviteCodes.LENGTH) { append(InviteCodes.ALPHABET[random.nextInt(InviteCodes.ALPHABET.length)]) }
    }

    private fun link(code: String) = "$appBaseUrl/join/$code"

    private fun ResultRow.toInvite() = GroupInvite(
        code = this[GroupInvitesTable.code],
        url = link(this[GroupInvitesTable.code]),
        expiresAt = this[GroupInvitesTable.expiresAt].fromDb(),
    )
}
