package com.roomsplits.server.expenses

import com.roomsplits.server.activity.recordActivity
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.ExpensePayersTable
import com.roomsplits.server.db.ExpenseSplitsTable
import com.roomsplits.server.db.ExpensesTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.groups.GroupService
import com.roomsplits.server.plugins.ConflictException
import com.roomsplits.server.plugins.ResourceNotFoundException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.ReceiptInfo
import com.roomsplits.shared.model.Receipts
import com.roomsplits.shared.validation.ExpenseCheck
import com.roomsplits.shared.validation.ExpenseValidation
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Expenses inside a group. Any active member can add, edit or delete them; everyone else gets 404.
 * Amounts per member are always computed here with the shared split engine, never trusted from clients.
 */
class ExpenseService(
    private val db: AppDatabase,
    private val groups: GroupService,
    private val clock: Clock,
    private val receipts: ReceiptStore,
) {
    /**
     * The group's expenses. With [updatedSince], only those changed at or after that time, **including deleted
     * ones** (as tombstones with `deletedAt`), so a client can catch up without downloading everything.
     */
    suspend fun list(userId: Uuid, groupId: Uuid, updatedSince: Instant? = null): List<Expense> = db.query {
        requireGroup(userId, groupId)
        val rows = ExpensesTable.selectAll()
            .where {
                if (updatedSince == null) {
                    (ExpensesTable.groupId eq groupId) and ExpensesTable.deletedAt.isNull()
                } else {
                    (ExpensesTable.groupId eq groupId) and (ExpensesTable.updatedAt greaterEq updatedSince.toDb())
                }
            }
            .orderBy(ExpensesTable.spentOn to SortOrder.DESC, ExpensesTable.createdAt to SortOrder.DESC)
            .toList()
        load(rows)
    }

    suspend fun get(userId: Uuid, groupId: Uuid, expenseId: Uuid): Expense = db.query {
        requireGroup(userId, groupId)
        load(listOf(findRow(groupId, expenseId))).single()
    }

    suspend fun create(userId: Uuid, groupId: Uuid, request: ExpenseRequest): Expense = db.query {
        val group = requireGroup(userId, groupId)
        val expenseId = runCatching { Uuid.parse(request.id) }.getOrNull()
            ?: throw ValidationException("That expense id isn't valid.", mapOf("id" to "Invalid id"))
        // A retried create (flaky network, offline queue) returns the expense instead of duplicating it.
        ExpensesTable.selectAll().where { ExpensesTable.id eq expenseId }.singleOrNull()?.let { existing ->
            if (existing[ExpensesTable.groupId] != groupId) throw ResourceNotFoundException()
            if (existing[ExpensesTable.deletedAt] != null) throw ConflictException("This expense was deleted.")
            return@query load(listOf(existing)).single()
        }
        val splits = validate(request, group)
        val now = clock.now().toDb()
        ExpensesTable.insert {
            it[id] = expenseId
            it[ExpensesTable.groupId] = groupId
            it[createdBy] = userId
            it[createdAt] = now
            it[updatedAt] = now
            it[version] = 1
            writeFields(it, request)
        }
        writeParts(expenseId, request.payers, splits)
        groups.touch(groupId)
        recordActivity(groupId, userId, ActivityType.EXPENSE_ADDED, clock.now(), expenseId, request.activityDetails())
        get(expenseId)
    }

    suspend fun update(userId: Uuid, groupId: Uuid, expenseId: Uuid, request: ExpenseRequest): Expense = db.query {
        val group = requireGroup(userId, groupId)
        findRow(groupId, expenseId)
        val splits = validate(request, group)
        ExpensesTable.update({ ExpensesTable.id eq expenseId }) {
            it[updatedAt] = clock.now().toDb()
            it[version] = version + 1
            writeFields(it, request)
        }
        ExpensePayersTable.deleteWhere { ExpensePayersTable.expenseId eq expenseId }
        ExpenseSplitsTable.deleteWhere { ExpenseSplitsTable.expenseId eq expenseId }
        writeParts(expenseId, request.payers, splits)
        groups.touch(groupId)
        recordActivity(groupId, userId, ActivityType.EXPENSE_UPDATED, clock.now(), expenseId, request.activityDetails())
        get(expenseId)
    }

    suspend fun delete(userId: Uuid, groupId: Uuid, expenseId: Uuid) = db.query {
        requireGroup(userId, groupId)
        val row = findRow(groupId, expenseId)
        val now = clock.now().toDb()
        ExpensesTable.update({ ExpensesTable.id eq expenseId }) {
            it[deletedAt] = now
            it[updatedAt] = now
            it[version] = version + 1
        }
        groups.touch(groupId)
        recordActivity(groupId, userId, ActivityType.EXPENSE_DELETED, clock.now(), expenseId, row.activityDetails())
    }

    /** Brings back a deleted expense (undo). Restoring one that isn't deleted is a no-op. */
    suspend fun restore(userId: Uuid, groupId: Uuid, expenseId: Uuid): Expense = db.query {
        val group = requireGroup(userId, groupId)
        val row = ExpensesTable.selectAll()
            .where { (ExpensesTable.id eq expenseId) and (ExpensesTable.groupId eq groupId) }
            .singleOrNull() ?: throw ResourceNotFoundException("We couldn't find that expense.")
        if (row[ExpensesTable.deletedAt] != null) {
            // Everyone involved must still be in the group, or the balances would point at strangers.
            val members = group.members.mapTo(mutableSetOf()) { it.id }
            val expense = load(listOf(row)).single()
            val involved = expense.payers.map { it.memberId } + expense.splits.map { it.memberId }
            if (involved.any { it !in members }) {
                throw ConflictException("Someone in this expense has left the group, so it can't be restored.")
            }
            ExpensesTable.update({ ExpensesTable.id eq expenseId }) {
                it[deletedAt] = null
                it[updatedAt] = clock.now().toDb()
                it[version] = version + 1
            }
            groups.touch(groupId)
            recordActivity(
                groupId,
                userId,
                ActivityType.EXPENSE_RESTORED,
                clock.now(),
                expenseId,
                row.activityDetails(),
            )
        }
        get(expenseId)
    }

    /** Attaches or replaces the receipt photo. Only JPEG, PNG and WebP images under the size limit are kept. */
    suspend fun attachReceipt(userId: Uuid, groupId: Uuid, expenseId: Uuid, bytes: ByteArray): Expense {
        if (bytes.size > Receipts.MAX_BYTES) {
            throw ValidationException("Receipts must be under 5 MB.", mapOf("receipt" to "Too large"))
        }
        val type = Receipts.detectType(bytes)
            ?: throw ValidationException(
                "That file isn't a JPEG, PNG or WebP image.",
                mapOf("receipt" to "Not an image"),
            )
        db.query {
            requireGroup(userId, groupId)
            findRow(groupId, expenseId)
        }
        receipts.write(expenseId, bytes)
        return db.query {
            ExpensesTable.update({ ExpensesTable.id eq expenseId }) {
                it[receiptType] = type
                it[receiptUploadedAt] = clock.now().toDb()
                it[updatedAt] = clock.now().toDb()
                it[version] = version + 1
            }
            get(expenseId)
        }
    }

    /** The receipt image and its content type. */
    suspend fun receipt(userId: Uuid, groupId: Uuid, expenseId: Uuid): Pair<ByteArray, String> {
        val type = db.query {
            requireGroup(userId, groupId)
            findRow(groupId, expenseId)[ExpensesTable.receiptType]
        } ?: throw ResourceNotFoundException("This expense has no receipt.")
        val bytes = receipts.read(expenseId) ?: throw ResourceNotFoundException("This expense has no receipt.")
        return bytes to type
    }

    suspend fun removeReceipt(userId: Uuid, groupId: Uuid, expenseId: Uuid): Expense {
        val expense = db.query {
            requireGroup(userId, groupId)
            findRow(groupId, expenseId)
            ExpensesTable.update({ ExpensesTable.id eq expenseId }) {
                it[receiptType] = null
                it[receiptUploadedAt] = null
                it[updatedAt] = clock.now().toDb()
                it[version] = version + 1
            }
            get(expenseId)
        }
        receipts.delete(expenseId)
        return expense
    }

    private fun ExpenseRequest.activityDetails() = ActivityDetails(
        description = ExpenseValidation.normalizeDescription(description),
        amount = amount,
        currency = currency.uppercase(),
    )

    private fun ResultRow.activityDetails() = ActivityDetails(
        description = this[ExpensesTable.description],
        amount = this[ExpensesTable.amount],
        currency = this[ExpensesTable.currency],
    )

    private fun JdbcTransaction.requireGroup(userId: Uuid, groupId: Uuid): Group =
        with(groups) { loadForMember(userId, groupId) }

    private fun validate(request: ExpenseRequest, group: Group): List<ExpenseSplit> =
        when (val check = ExpenseValidation.check(request, group.members.map { it.id }.toSet())) {
            is ExpenseCheck.Valid -> check.splits
            is ExpenseCheck.Invalid -> throw ValidationException("Please fix the highlighted fields.", check.fields)
        }

    private fun findRow(groupId: Uuid, expenseId: Uuid): ResultRow = ExpensesTable.selectAll()
        .where {
            (ExpensesTable.id eq expenseId) and (ExpensesTable.groupId eq groupId) and ExpensesTable.deletedAt.isNull()
        }
        .singleOrNull() ?: throw ResourceNotFoundException("We couldn't find that expense.")

    private fun writeFields(row: UpdateBuilder<*>, request: ExpenseRequest) {
        row[ExpensesTable.description] = ExpenseValidation.normalizeDescription(request.description)
        row[ExpensesTable.amount] = request.amount
        row[ExpensesTable.currency] = request.currency.uppercase()
        row[ExpensesTable.spentOn] = request.date.toJavaLocalDate()
        row[ExpensesTable.splitMode] = request.splitMode
        row[ExpensesTable.notes] = request.notes?.trim()?.takeIf { it.isNotEmpty() }
        row[ExpensesTable.category] = request.category.name
    }

    private fun writeParts(expenseId: Uuid, payers: List<Payment>, splits: List<ExpenseSplit>) {
        ExpensePayersTable.batchInsert(payers.filter { it.amount > 0 }) { payer ->
            this[ExpensePayersTable.expenseId] = expenseId
            this[ExpensePayersTable.memberId] = Uuid.parse(payer.memberId)
            this[ExpensePayersTable.amount] = payer.amount
        }
        ExpenseSplitsTable.batchInsert(splits.withIndex()) { (index, split) ->
            this[ExpenseSplitsTable.expenseId] = expenseId
            this[ExpenseSplitsTable.memberId] = Uuid.parse(split.memberId)
            this[ExpenseSplitsTable.position] = index
            this[ExpenseSplitsTable.value] = split.value
            this[ExpenseSplitsTable.amount] = split.amount
        }
    }

    private fun get(expenseId: Uuid): Expense =
        load(ExpensesTable.selectAll().where { ExpensesTable.id eq expenseId }.toList()).single()

    /** Loads payers and splits for all [rows] in two queries. */
    private fun load(rows: List<ResultRow>): List<Expense> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it[ExpensesTable.id] }
        val payers = ExpensePayersTable.selectAll().where { ExpensePayersTable.expenseId inList ids }
            .groupBy({ it[ExpensePayersTable.expenseId] }) {
                Payment(it[ExpensePayersTable.memberId].toString(), it[ExpensePayersTable.amount])
            }
        val splits = ExpenseSplitsTable.selectAll().where { ExpenseSplitsTable.expenseId inList ids }
            .orderBy(ExpenseSplitsTable.position)
            .groupBy({ it[ExpenseSplitsTable.expenseId] }) {
                ExpenseSplit(
                    it[ExpenseSplitsTable.memberId].toString(),
                    it[ExpenseSplitsTable.value],
                    it[ExpenseSplitsTable.amount],
                )
            }
        return rows.map { row ->
            val id = row[ExpensesTable.id]
            Expense(
                id = id.toString(),
                groupId = row[ExpensesTable.groupId].toString(),
                description = row[ExpensesTable.description],
                amount = row[ExpensesTable.amount],
                currency = row[ExpensesTable.currency],
                date = row[ExpensesTable.spentOn].toKotlinLocalDate(),
                splitMode = row[ExpensesTable.splitMode],
                payers = payers[id].orEmpty(),
                splits = splits[id].orEmpty(),
                notes = row[ExpensesTable.notes],
                category = ExpenseCategory.fromName(row[ExpensesTable.category]),
                receipt = row[ExpensesTable.receiptType]?.let { type ->
                    row[ExpensesTable.receiptUploadedAt]?.let { ReceiptInfo(type, it.fromDb()) }
                },
                createdBy = row[ExpensesTable.createdBy].toString(),
                createdAt = row[ExpensesTable.createdAt].fromDb(),
                updatedAt = row[ExpensesTable.updatedAt].fromDb(),
                version = row[ExpensesTable.version],
                deletedAt = row[ExpensesTable.deletedAt]?.fromDb(),
            )
        }
    }
}
