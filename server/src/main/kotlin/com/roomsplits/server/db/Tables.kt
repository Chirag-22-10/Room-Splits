package com.roomsplits.server.db

import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.split.SplitMode
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

object UsersTable : Table("users") {
    val id = uuid("id")
    val email = varchar("email", 254)
    val name = varchar("name", 60)
    val passwordHash = varchar("password_hash", 100)
    val defaultCurrency = char("default_currency", 3)
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object RefreshTokensTable : Table("refresh_tokens") {
    val id = uuid("id")
    val userId = uuid("user_id").references(UsersTable.id)
    val tokenHash = varchar("token_hash", 64)
    val expiresAt = timestampWithTimeZone("expires_at")
    val createdAt = timestampWithTimeZone("created_at")
    val revokedAt = timestampWithTimeZone("revoked_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object GroupsTable : Table("split_groups") {
    val id = uuid("id")
    val name = varchar("name", 50)
    val type = enumerationByName<GroupType>("type", 16)
    val currency = char("currency", 3)
    val simplifyDebts = bool("simplify_debts")
    val createdBy = uuid("created_by").references(UsersTable.id)
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object GroupMembersTable : Table("split_group_members") {
    val id = uuid("id")
    val groupId = uuid("group_id").references(GroupsTable.id)
    val userId = uuid("user_id").references(UsersTable.id).nullable()
    val name = varchar("name", 60)
    val email = varchar("email", 254).nullable()
    val role = enumerationByName<MemberRole>("role", 16)
    val joinedAt = timestampWithTimeZone("joined_at")
    val removedAt = timestampWithTimeZone("removed_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object GroupInvitesTable : Table("group_invites") {
    val code = varchar("code", 16)
    val groupId = uuid("group_id").references(GroupsTable.id)
    val createdBy = uuid("created_by").references(UsersTable.id)
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at")
    val revokedAt = timestampWithTimeZone("revoked_at").nullable()
    override val primaryKey = PrimaryKey(code)
}

object ExpensesTable : Table("expenses") {
    val id = uuid("id")
    val groupId = uuid("group_id").references(GroupsTable.id)
    val description = varchar("description", 100)
    val amount = long("amount")
    val currency = char("currency", 3)
    val spentOn = date("spent_on")
    val splitMode = enumerationByName<SplitMode>("split_mode", 16)
    val notes = varchar("notes", 500).nullable()
    val category = varchar("category", 24)
    val receiptType = varchar("receipt_type", 16).nullable()
    val receiptUploadedAt = timestampWithTimeZone("receipt_uploaded_at").nullable()
    val version = integer("version")
    val createdBy = uuid("created_by").references(UsersTable.id)
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object ExpensePayersTable : Table("expense_payers") {
    val expenseId = uuid("expense_id").references(ExpensesTable.id)
    val memberId = uuid("member_id").references(GroupMembersTable.id)
    val amount = long("amount")
    override val primaryKey = PrimaryKey(expenseId, memberId)
}

object ExpenseSplitsTable : Table("expense_splits") {
    val expenseId = uuid("expense_id").references(ExpensesTable.id)
    val memberId = uuid("member_id").references(GroupMembersTable.id)
    val position = integer("position")
    val value = long("split_value")
    val amount = long("amount")
    override val primaryKey = PrimaryKey(expenseId, memberId)
}

object SettlementsTable : Table("settlements") {
    val id = uuid("id")
    val groupId = uuid("group_id").references(GroupsTable.id)
    val fromMember = uuid("from_member").references(GroupMembersTable.id)
    val toMember = uuid("to_member").references(GroupMembersTable.id)
    val amount = long("amount")
    val currency = char("currency", 3)
    val paidOn = date("paid_on")
    val note = varchar("note", 200).nullable()
    val method = varchar("method", 30).nullable()
    val createdBy = uuid("created_by").references(UsersTable.id)
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object ActivityTable : Table("activity") {
    val id = uuid("id")
    val groupId = uuid("group_id").references(GroupsTable.id)
    val actorId = uuid("actor_id").references(UsersTable.id)
    val type = varchar("type", 32)
    val entityId = uuid("entity_id").nullable()
    val details = text("details")
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}

fun Instant.toDb(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)

fun OffsetDateTime.fromDb(): Instant = toInstant().toKotlinInstant()
