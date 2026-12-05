package com.roomsplits.server.groups

import com.roomsplits.server.activity.recordActivity
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.ExpensePayersTable
import com.roomsplits.server.db.ExpenseSplitsTable
import com.roomsplits.server.db.ExpensesTable
import com.roomsplits.server.db.GroupMembersTable
import com.roomsplits.server.db.GroupsTable
import com.roomsplits.server.db.SettlementsTable
import com.roomsplits.server.db.UsersTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.plugins.ConflictException
import com.roomsplits.server.plugins.ForbiddenException
import com.roomsplits.server.plugins.ResourceNotFoundException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.validation.AuthValidation
import com.roomsplits.shared.validation.GroupValidation
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Groups and their members. Every call is made on behalf of [userId], who must be an active member. */
class GroupService(private val db: AppDatabase, private val clock: Clock) {
    suspend fun list(userId: Uuid): List<Group> = db.query {
        val groupIds = GroupMembersTable.selectAll()
            .where { (GroupMembersTable.userId eq userId) and GroupMembersTable.removedAt.isNull() }
            .map { it[GroupMembersTable.groupId] }
        if (groupIds.isEmpty()) return@query emptyList()
        val membersByGroup = activeMembers(groupIds).groupBy { it.first }
        GroupsTable.selectAll()
            .where { (GroupsTable.id inList groupIds) and GroupsTable.deletedAt.isNull() }
            .map { it.toGroup(membersByGroup[it[GroupsTable.id]].orEmpty().map { (_, member) -> member }) }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun get(userId: Uuid, groupId: Uuid): Group = db.query { loadForMember(userId, groupId) }

    suspend fun create(userId: Uuid, request: CreateGroupRequest): Group {
        val errors = GroupValidation.createErrors(request)
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
        val groupId = runCatching { Uuid.parse(request.id) }.getOrNull()
            ?: throw ValidationException("That group id isn't valid.", mapOf("id" to "Invalid id"))
        return db.query {
            // Retrying an offline create must not fail or duplicate the group.
            findGroupRow(groupId)?.let { return@query loadForMember(userId, groupId) }
            val owner = UsersTable.selectAll().where { UsersTable.id eq userId }.single()
            val now = clock.now().toDb()
            GroupsTable.insert {
                it[id] = groupId
                it[name] = AuthValidation.normalizeName(request.name)
                it[type] = request.type
                it[currency] = request.currency.uppercase()
                it[simplifyDebts] = true
                it[createdBy] = userId
                it[createdAt] = now
                it[updatedAt] = now
            }
            GroupMembersTable.insert {
                it[id] = Uuid.random()
                it[GroupMembersTable.groupId] = groupId
                it[GroupMembersTable.userId] = userId
                it[name] = owner[UsersTable.name]
                it[email] = owner[UsersTable.email]
                it[role] = MemberRole.OWNER
                it[joinedAt] = now
            }
            recordActivity(
                groupId,
                userId,
                ActivityType.GROUP_CREATED,
                clock.now(),
                details = ActivityDetails(description = AuthValidation.normalizeName(request.name)),
            )
            loadForMember(userId, groupId)
        }
    }

    suspend fun update(userId: Uuid, groupId: Uuid, request: UpdateGroupRequest): Group {
        val errors = GroupValidation.updateErrors(request)
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
        return db.query {
            loadForMember(userId, groupId)
            GroupsTable.update({ GroupsTable.id eq groupId }) {
                request.name?.let { value -> it[name] = AuthValidation.normalizeName(value) }
                request.type?.let { value -> it[type] = value }
                request.currency?.let { value -> it[currency] = value.uppercase() }
                request.simplifyDebts?.let { value -> it[simplifyDebts] = value }
                it[updatedAt] = clock.now().toDb()
            }
            val updated = loadForMember(userId, groupId)
            recordActivity(
                groupId,
                userId,
                ActivityType.GROUP_UPDATED,
                clock.now(),
                details = ActivityDetails(description = updated.name),
            )
            updated
        }
    }

    suspend fun delete(userId: Uuid, groupId: Uuid) = db.query {
        val group = loadForMember(userId, groupId)
        if (group.memberFor(userId.toString())?.role != MemberRole.OWNER) {
            throw ForbiddenException("Only the person who created the group can delete it.")
        }
        val now = clock.now().toDb()
        GroupsTable.update({ GroupsTable.id eq groupId }) {
            it[deletedAt] = now
            it[updatedAt] = now
        }
    }

    suspend fun addMember(userId: Uuid, groupId: Uuid, request: AddMemberRequest): Group {
        val errors = GroupValidation.addMemberErrors(request)
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)
        val email = request.email?.takeIf { it.isNotBlank() }?.let(AuthValidation::normalizeEmail)
        return db.query {
            val group = loadForMember(userId, groupId)
            if (group.isDirect) {
                throw ConflictException("This is just the two of you. Create a group to split with more people.")
            }
            if (group.members.size >= GroupValidation.MEMBERS_MAX) {
                throw ConflictException("A group can have at most ${GroupValidation.MEMBERS_MAX} members.")
            }
            val account = email?.let { UsersTable.selectAll().where { UsersTable.email eq it }.singleOrNull() }
            val accountId = account?.get(UsersTable.id)
            if (accountId != null && group.memberFor(accountId.toString()) != null) {
                throw ConflictException("${account[UsersTable.name]} is already in this group.")
            }
            if (accountId == null && email != null && group.members.any { it.email == email }) {
                throw ConflictException("Someone with that email is already in this group.")
            }
            val memberId = Uuid.random()
            val memberName = account?.get(UsersTable.name)
                ?: AuthValidation.normalizeName(request.name ?: email.orEmpty().substringBefore('@'))
            GroupMembersTable.insert {
                it[id] = memberId
                it[GroupMembersTable.groupId] = groupId
                it[GroupMembersTable.userId] = accountId
                it[name] = memberName
                it[GroupMembersTable.email] = email
                it[role] = MemberRole.MEMBER
                it[joinedAt] = clock.now().toDb()
            }
            touch(groupId)
            recordActivity(
                groupId,
                userId,
                ActivityType.MEMBER_ADDED,
                clock.now(),
                memberId,
                ActivityDetails(memberName = memberName),
            )
            loadForMember(userId, groupId)
        }
    }

    suspend fun removeMember(userId: Uuid, groupId: Uuid, memberId: Uuid): Group = db.query {
        val group = loadForMember(userId, groupId)
        val member = group.members.firstOrNull { it.id == memberId.toString() }
            ?: throw ResourceNotFoundException("That person isn't in this group.")
        if (member.role == MemberRole.OWNER) throw ConflictException("The group's creator can't be removed.")
        unsettled(groupId, member.id)?.let { (owes, amounts) ->
            val who = member.name
            val position = if (owes) "still owes" else "is still owed"
            throw ConflictException("$who $position $amounts. Settle up before removing them.")
        }
        GroupMembersTable.update({ GroupMembersTable.id eq memberId }) { it[removedAt] = clock.now().toDb() }
        touch(groupId)
        recordActivity(
            groupId,
            userId,
            ActivityType.MEMBER_REMOVED,
            clock.now(),
            memberId,
            ActivityDetails(memberName = member.name),
        )
        loadForMember(userId, groupId)
    }

    /**
     * Leaves the group. An owner hands ownership to the longest-standing member with an account;
     * if there's nobody to hand it to, they're asked to delete the group instead.
     */
    suspend fun leave(userId: Uuid, groupId: Uuid) = db.query {
        val group = loadForMember(userId, groupId)
        val me = group.memberFor(userId.toString()) ?: throw ResourceNotFoundException()
        unsettled(groupId, me.id)?.let { (owes, amounts) ->
            val position = if (owes) "You still owe" else "You're still owed"
            throw ConflictException("$position $amounts. Settle up before leaving.")
        }
        if (me.role == MemberRole.OWNER) {
            val heir = group.members.firstOrNull { it.userId != null && it.id != me.id }
                ?: throw ConflictException("You're the only member with an account. Delete the group instead.")
            GroupMembersTable.update({ GroupMembersTable.id eq Uuid.parse(heir.id) }) { it[role] = MemberRole.OWNER }
        }
        GroupMembersTable.update({ GroupMembersTable.id eq Uuid.parse(me.id) }) {
            it[removedAt] = clock.now().toDb()
            it[role] = MemberRole.MEMBER
        }
        touch(groupId)
        recordActivity(
            groupId,
            userId,
            ActivityType.MEMBER_LEFT,
            clock.now(),
            Uuid.parse(me.id),
            ActivityDetails(memberName = me.name),
        )
    }

    /** Non-members get 404, not 403, so group ids can't be probed. Shared with services nested in groups. */
    internal fun JdbcTransaction.loadForMember(userId: Uuid, groupId: Uuid): Group {
        val row = findGroupRow(groupId) ?: throw ResourceNotFoundException("We couldn't find that group.")
        val members = activeMembers(listOf(groupId)).map { it.second }
        if (members.none {
                it.userId == userId.toString()
            }
        ) {
            throw ResourceNotFoundException("We couldn't find that group.")
        }
        return row.toGroup(members)
    }

    private fun findGroupRow(groupId: Uuid): ResultRow? = GroupsTable.selectAll()
        .where { (GroupsTable.id eq groupId) and GroupsTable.deletedAt.isNull() }
        .singleOrNull()

    private fun activeMembers(groupIds: List<Uuid>): List<Pair<Uuid, Member>> = GroupMembersTable.selectAll()
        .where { (GroupMembersTable.groupId inList groupIds) and GroupMembersTable.removedAt.isNull() }
        .orderBy(GroupMembersTable.joinedAt)
        .map { row ->
            row[GroupMembersTable.groupId] to Member(
                id = row[GroupMembersTable.id].toString(),
                userId = row[GroupMembersTable.userId]?.toString(),
                name = row[GroupMembersTable.name],
                email = row[GroupMembersTable.email],
                role = row[GroupMembersTable.role],
                joinedAt = row[GroupMembersTable.joinedAt].fromDb(),
            )
        }

    /**
     * Null when [memberId] is square in every currency. Otherwise whether they owe (vs. are owed) and the
     * amounts, formatted. Leaving or being removed with money outstanding would leave balances nobody can settle.
     */
    private fun unsettled(groupId: Uuid, memberId: String): Pair<Boolean, String>? {
        val expenseRows = ExpensesTable.selectAll()
            .where { (ExpensesTable.groupId eq groupId) and ExpensesTable.deletedAt.isNull() }
            .associate { it[ExpensesTable.id] to it[ExpensesTable.currency] }
        val net = mutableMapOf<String, Long>()
        fun add(currency: String, delta: Long) {
            net[currency] = (net[currency] ?: 0) + delta
        }
        val member = Uuid.parse(memberId)
        if (expenseRows.isNotEmpty()) {
            ExpensePayersTable.selectAll()
                .where {
                    (ExpensePayersTable.expenseId inList expenseRows.keys) and
                        (ExpensePayersTable.memberId eq member)
                }
                .forEach { add(expenseRows.getValue(it[ExpensePayersTable.expenseId]), it[ExpensePayersTable.amount]) }
            ExpenseSplitsTable.selectAll()
                .where {
                    (ExpenseSplitsTable.expenseId inList expenseRows.keys) and
                        (ExpenseSplitsTable.memberId eq member)
                }
                .forEach { add(expenseRows.getValue(it[ExpenseSplitsTable.expenseId]), -it[ExpenseSplitsTable.amount]) }
        }
        SettlementsTable.selectAll()
            .where {
                (SettlementsTable.groupId eq groupId) and SettlementsTable.deletedAt.isNull() and
                    ((SettlementsTable.fromMember eq member) or (SettlementsTable.toMember eq member))
            }
            .forEach {
                val sign = if (it[SettlementsTable.fromMember] == member) 1 else -1
                add(it[SettlementsTable.currency], sign * it[SettlementsTable.amount])
            }
        val outstanding = net.filterValues { it != 0L }
        if (outstanding.isEmpty()) return null
        val owes = outstanding.values.sum() < 0
        val text = outstanding.entries.joinToString(" and ") { (currency, amount) ->
            MoneyFormat.display(Money(kotlin.math.abs(amount), currency))
        }
        return owes to text
    }

    internal fun touch(groupId: Uuid) {
        GroupsTable.update({ GroupsTable.id eq groupId }) { it[updatedAt] = clock.now().toDb() }
    }

    private fun ResultRow.toGroup(members: List<Member>) = Group(
        id = this[GroupsTable.id].toString(),
        name = this[GroupsTable.name],
        type = this[GroupsTable.type],
        currency = this[GroupsTable.currency],
        simplifyDebts = this[GroupsTable.simplifyDebts],
        createdBy = this[GroupsTable.createdBy].toString(),
        createdAt = this[GroupsTable.createdAt].fromDb(),
        updatedAt = this[GroupsTable.updatedAt].fromDb(),
        members = members,
    )
}
