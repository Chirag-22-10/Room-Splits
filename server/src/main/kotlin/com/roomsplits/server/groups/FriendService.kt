package com.roomsplits.server.groups

import com.roomsplits.server.activity.recordActivity
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.GroupMembersTable
import com.roomsplits.server.db.GroupsTable
import com.roomsplits.server.db.UsersTable
import com.roomsplits.server.db.toDb
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.validation.AuthValidation
import com.roomsplits.shared.validation.GroupValidation
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * One-to-one splitting. Each pair of people shares a single hidden two-person group (type DIRECT), so
 * expenses, payments and balances work exactly like in any other group and count towards overall balances.
 */
class FriendService(private val db: AppDatabase, private val groups: GroupService, private val clock: Clock) {
    /** Returns the 1:1 group with this person, creating it the first time. */
    suspend fun addFriend(userId: Uuid, request: AddMemberRequest): Group {
        val errors = GroupValidation.addMemberErrors(request)
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
        val email = request.email?.takeIf { it.isNotBlank() }?.let(AuthValidation::normalizeEmail)
        return db.query {
            val me = UsersTable.selectAll().where { UsersTable.id eq userId }.single()
            val account = email?.let { UsersTable.selectAll().where { UsersTable.email eq it }.singleOrNull() }
            if (email != null && email == me[UsersTable.email]) {
                throw ValidationException("That's your own email.", mapOf("email" to "That's you"))
            }
            val friendName = account?.get(UsersTable.name)
                ?: AuthValidation.normalizeName(request.name ?: email.orEmpty().substringBefore('@'))

            existingDirectGroup(userId, account?.get(UsersTable.id), email, friendName)?.let { groupId ->
                return@query with(groups) { loadForMember(userId, groupId) }
            }

            val groupId = Uuid.random()
            val now = clock.now().toDb()
            GroupsTable.insert {
                it[id] = groupId
                // Both names, so the group reads well in either person's activity feed.
                it[name] = "${me[UsersTable.name]} & $friendName".take(GroupValidation.NAME_MAX)
                it[type] = GroupType.DIRECT
                it[currency] = me[UsersTable.defaultCurrency]
                it[simplifyDebts] = true
                it[createdBy] = userId
                it[createdAt] = now
                it[updatedAt] = now
            }
            GroupMembersTable.insert {
                it[id] = Uuid.random()
                it[GroupMembersTable.groupId] = groupId
                it[GroupMembersTable.userId] = userId
                it[name] = me[UsersTable.name]
                it[GroupMembersTable.email] = me[UsersTable.email]
                it[role] = MemberRole.OWNER
                it[joinedAt] = now
            }
            GroupMembersTable.insert {
                it[id] = Uuid.random()
                it[GroupMembersTable.groupId] = groupId
                it[GroupMembersTable.userId] = account?.get(UsersTable.id)
                it[name] = friendName
                it[GroupMembersTable.email] = email
                it[role] = MemberRole.MEMBER
                it[joinedAt] = now
            }
            recordActivity(
                groupId,
                userId,
                ActivityType.MEMBER_ADDED,
                clock.now(),
                details = ActivityDetails(memberName = friendName),
            )
            with(groups) { loadForMember(userId, groupId) }
        }
    }

    /**
     * The 1:1 group [userId] already has with this person: the same account, or, for someone without one,
     * a placeholder with the same email (or the same name when there's no email).
     */
    private fun existingDirectGroup(userId: Uuid, friendUserId: Uuid?, email: String?, name: String): Uuid? {
        val mine = GroupMembersTable.selectAll()
            .where { (GroupMembersTable.userId eq userId) and GroupMembersTable.removedAt.isNull() }
            .map { it[GroupMembersTable.groupId] }
        if (mine.isEmpty()) return null
        val direct = GroupsTable.selectAll()
            .where {
                (GroupsTable.id inList mine) and (GroupsTable.type eq GroupType.DIRECT) and
                    GroupsTable.deletedAt.isNull()
            }
            .map { it[GroupsTable.id] }
        if (direct.isEmpty()) return null
        return GroupMembersTable.selectAll()
            .where { (GroupMembersTable.groupId inList direct) and GroupMembersTable.removedAt.isNull() }
            .firstOrNull { row ->
                val other = row[GroupMembersTable.userId]
                when {
                    friendUserId != null -> other == friendUserId
                    other != null -> false
                    email != null -> row[GroupMembersTable.email] == email
                    else -> row[GroupMembersTable.name].equals(name, ignoreCase = true)
                }
            }
            ?.get(GroupMembersTable.groupId)
    }
}
