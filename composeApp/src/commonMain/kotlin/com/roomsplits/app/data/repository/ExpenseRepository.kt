package com.roomsplits.app.data.repository

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.RoomSplitsDatabase
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.ReceiptInfo
import com.roomsplits.shared.model.Receipts
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.ExpenseCheck
import com.roomsplits.shared.validation.ExpenseValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Whether the server has the latest version of an expense. */
enum class SyncState(val code: Long) {
    /** Confirmed by the server. */
    SYNCED(0),

    /** Shown already, being sent right now. */
    SAVING(1),

    /** Saved on this device; couldn't reach the server. Sent again on the next refresh. */
    LOCAL_ONLY(2),
    ;

    companion object {
        fun of(code: Long) = entries.firstOrNull { it.code == code } ?: SYNCED
    }
}

data class LocalExpense(val expense: Expense, val sync: SyncState)

/**
 * Expenses, offline-first and optimistic: a new or edited expense appears immediately, then the
 * server's copy replaces it. If the server can't be reached the change stays on this device and is
 * sent on the next refresh; if the server rejects it the change is rolled back and the error returned.
 */
class ExpenseRepository(
    private val api: ExpenseApi,
    private val database: DatabaseProvider,
    private val clock: Clock = Clock.System,
) {
    fun observeGroupExpenses(groupId: String): Flow<List<LocalExpense>> = flow {
        val queries = database.get().expenseQueries
        emitAll(
            queries.selectByGroup(groupId).asFlow().mapToList(Dispatchers.Default).map { rows ->
                rows.mapNotNull { decode(it.json, it.sync_state) }
            },
        )
    }

    fun observeAllExpenses(): Flow<List<LocalExpense>> = flow {
        val queries = database.get().expenseQueries
        emitAll(
            queries.selectAll().asFlow().mapToList(Dispatchers.Default).map { rows ->
                rows.mapNotNull { decode(it.json, it.sync_state) }
            },
        )
    }

    fun observeExpense(id: String): Flow<LocalExpense?> = flow {
        val queries = database.get().expenseQueries
        emitAll(
            queries.selectById(id).asFlow().mapToOneOrNull(Dispatchers.Default).map { row ->
                row?.let { decode(it.json, it.sync_state) }
            },
        )
    }

    /**
     * Sends anything still waiting, then replaces the group's confirmed expenses with the server's list.
     * Local changes the server hasn't accepted yet are kept as they are.
     */
    suspend fun refresh(groupId: String): AppResult<List<Expense>> {
        sendPending(groupId)
        val result = api.list(groupId)
        if (result is AppResult.Success) {
            val db = database.get()
            db.transaction {
                val keep = result.value.mapTo(mutableSetOf()) { it.id }
                db.expenseQueries.selectSyncedIdsByGroup(groupId).awaitAsList()
                    .filterNot { it in keep }
                    .forEach { db.expenseQueries.deleteById(it) }
                val unsynced = db.expenseQueries.selectUnsynced().awaitAsList()
                    .mapNotNullTo(mutableSetOf()) { decode(it.json, it.sync_state)?.expense?.id }
                result.value.filterNot { it.id in unsynced }.forEach { db.write(it, SyncState.SYNCED) }
            }
        }
        return result
    }

    /** Adds an expense. [memberIds] are the group's members, used to validate before anything is saved. */
    suspend fun add(
        groupId: String,
        request: ExpenseRequest,
        memberIds: Set<String>,
        currentUserId: String,
    ): AppResult<LocalExpense> {
        val fresh = request.copy(id = request.id.ifBlank { Uuid.random().toString() })
        val splits = when (val check = ExpenseValidation.check(fresh, memberIds)) {
            is ExpenseCheck.Invalid -> return invalid(check.fields)
            is ExpenseCheck.Valid -> check.splits
        }
        val now = clock.now()
        val optimistic = fresh.toExpense(groupId, splits, createdBy = currentUserId, createdAt = now, updatedAt = now)
        return send(optimistic, previous = null) { api.create(groupId, fresh) }
    }

    /** Replaces [original] with [request]. */
    suspend fun update(
        original: LocalExpense,
        request: ExpenseRequest,
        memberIds: Set<String>,
    ): AppResult<LocalExpense> {
        val expense = original.expense
        val edited = request.copy(id = expense.id)
        val splits = when (val check = ExpenseValidation.check(edited, memberIds)) {
            is ExpenseCheck.Invalid -> return invalid(check.fields)
            is ExpenseCheck.Valid -> check.splits
        }
        val optimistic =
            edited.toExpense(
                expense.groupId,
                splits,
                expense.createdBy,
                expense.createdAt,
                clock.now(),
                expense.receipt,
            )
        return send(optimistic, previous = original) { upload(expense.groupId, edited) }
    }

    /**
     * Deletes an expense. It disappears at once and comes back if the server says no.
     * Returns the deleted expense, e.g. for an undo.
     */
    suspend fun delete(local: LocalExpense): AppResult<Expense> {
        val expense = local.expense
        val db = database.get()
        db.expenseQueries.deleteById(expense.id)
        return when (val result = api.delete(expense.groupId, expense.id)) {
            is AppResult.Success -> AppResult.Success(expense)

            // Never reached the server (or already gone there): nothing left to undo remotely.
            is AppResult.Failure -> if (result.error is AppError.NotFound) {
                AppResult.Success(expense)
            } else {
                db.write(expense, local.sync)
                result
            }
        }
    }

    /** Undoes a delete. The expense reappears at once and disappears again if the server refuses. */
    suspend fun restore(expense: Expense): AppResult<LocalExpense> {
        val db = database.get()
        db.write(expense, SyncState.SAVING)
        return when (val result = api.restore(expense.groupId, expense.id)) {
            is AppResult.Success -> {
                db.write(result.value, SyncState.SYNCED)
                AppResult.Success(LocalExpense(result.value, SyncState.SYNCED))
            }

            is AppResult.Failure -> {
                db.expenseQueries.deleteById(expense.id)
                result
            }
        }
    }

    /** Attaches a receipt photo. Needs the server: an expense still waiting to sync has to be sent first. */
    suspend fun attachReceipt(local: LocalExpense, bytes: ByteArray): AppResult<LocalExpense> {
        if (local.sync != SyncState.SYNCED) {
            return AppResult.Failure(AppError.Conflict("Wait until this expense has synced, then add the receipt."))
        }
        val type = Receipts.detectType(bytes)
            ?: return AppResult.Failure(AppError.Validation("Choose a JPEG, PNG or WebP photo.", emptyMap()))
        if (bytes.size > Receipts.MAX_BYTES) {
            return AppResult.Failure(AppError.Validation("That photo is over 5 MB. Try a smaller one.", emptyMap()))
        }
        val expense = local.expense
        return when (val result = api.uploadReceipt(expense.groupId, expense.id, bytes, type)) {
            is AppResult.Success -> {
                receiptCache[cacheKey(result.value)] = bytes
                database.get().write(result.value, SyncState.SYNCED)
                AppResult.Success(LocalExpense(result.value, SyncState.SYNCED))
            }

            is AppResult.Failure -> result
        }
    }

    suspend fun removeReceipt(local: LocalExpense): AppResult<LocalExpense> {
        val expense = local.expense
        return when (val result = api.removeReceipt(expense.groupId, expense.id)) {
            is AppResult.Success -> {
                database.get().write(result.value, SyncState.SYNCED)
                AppResult.Success(LocalExpense(result.value, SyncState.SYNCED))
            }

            is AppResult.Failure -> result
        }
    }

    /** The receipt image, from memory if it was loaded this session. */
    suspend fun receiptImage(expense: Expense): AppResult<ByteArray> {
        if (expense.receipt == null) return AppResult.Failure(AppError.NotFound("This expense has no receipt."))
        val key = cacheKey(expense)
        receiptCache[key]?.let { return AppResult.Success(it) }
        return api.receipt(expense.groupId, expense.id).also { result ->
            if (result is AppResult.Success) {
                if (receiptCache.size >= RECEIPT_CACHE_SIZE) receiptCache.remove(receiptCache.keys.first())
                receiptCache[key] = result.value
            }
        }
    }

    /** Recently viewed receipts, oldest first. Keyed by upload time so a replaced receipt is fetched again. */
    private val receiptCache = linkedMapOf<String, ByteArray>()

    private fun cacheKey(expense: Expense) = "${expense.id}@${expense.receipt?.uploadedAt}"

    /** Retries every change in [groupId] that hasn't reached the server. */
    suspend fun sendPending(groupId: String) {
        val db = database.get()
        val pending = db.expenseQueries.selectUnsynced().awaitAsList()
            .mapNotNull { decode(it.json, it.sync_state) }
            .filter { it.expense.groupId == groupId }
        for (local in pending) {
            val result = upload(groupId, ExpenseRequest.from(local.expense))
            when {
                result is AppResult.Success -> db.write(result.value, SyncState.SYNCED)

                // The server refuses it for good (e.g. a member was removed meanwhile): don't retry forever.
                (result as AppResult.Failure).error.isPermanent() -> db.expenseQueries.deleteById(local.expense.id)

                else -> db.expenseQueries.setSyncState(SyncState.LOCAL_ONLY.code, local.expense.id)
            }
        }
    }

    /** Update, or create if the server has never seen it (it was added while offline). */
    private suspend fun upload(groupId: String, request: ExpenseRequest): AppResult<Expense> {
        val updated = api.update(groupId, request)
        val error = (updated as? AppResult.Failure)?.error
        return if (error is AppError.NotFound) api.create(groupId, request) else updated
    }

    private suspend fun send(
        optimistic: Expense,
        previous: LocalExpense?,
        call: suspend () -> AppResult<Expense>,
    ): AppResult<LocalExpense> {
        val db = database.get()
        db.write(optimistic, SyncState.SAVING)
        return when (val result = call()) {
            is AppResult.Success -> {
                db.write(result.value, SyncState.SYNCED)
                AppResult.Success(LocalExpense(result.value, SyncState.SYNCED))
            }

            is AppResult.Failure -> if (result.error is AppError.Network) {
                db.expenseQueries.setSyncState(SyncState.LOCAL_ONLY.code, optimistic.id)
                AppResult.Success(LocalExpense(optimistic, SyncState.LOCAL_ONLY))
            } else {
                if (previous ==
                    null
                ) {
                    db.expenseQueries.deleteById(optimistic.id)
                } else {
                    db.write(previous.expense, previous.sync)
                }
                result
            }
        }
    }

    suspend fun get(id: String): LocalExpense? =
        database.get().expenseQueries.selectById(id).awaitAsOneOrNull()?.let { decode(it.json, it.sync_state) }

    private suspend fun RoomSplitsDatabase.write(expense: Expense, sync: SyncState) {
        expenseQueries.upsert(
            id = expense.id,
            group_id = expense.groupId,
            date = expense.date.toString(),
            updated_at = expense.updatedAt.toEpochMilliseconds(),
            json = AppJson.encodeToString(Expense.serializer(), expense),
            sync_state = sync.code,
        )
    }

    private fun decode(json: String, sync: Long): LocalExpense? = runCatching {
        LocalExpense(AppJson.decodeFromString(Expense.serializer(), json), SyncState.of(sync))
    }.getOrNull()

    private fun <T> invalid(fields: Map<String, String>): AppResult<T> = AppResult.Failure(
        AppError.Validation(fields.values.firstOrNull() ?: "Please fix the highlighted fields.", fields),
    )
}

private const val RECEIPT_CACHE_SIZE = 12

private fun AppError.isPermanent() =
    this is AppError.Validation || this is AppError.NotFound || this is AppError.Forbidden || this is AppError.Conflict

private fun ExpenseRequest.toExpense(
    groupId: String,
    splits: List<ExpenseSplit>,
    createdBy: String,
    createdAt: Instant,
    updatedAt: Instant,
    receipt: ReceiptInfo? = null,
) = Expense(
    id = id,
    groupId = groupId,
    description = ExpenseValidation.normalizeDescription(description),
    amount = amount,
    currency = currency.uppercase(),
    date = date,
    splitMode = splitMode,
    payers = payers.filter { it.amount > 0 },
    splits = splits,
    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
    category = category,
    receipt = receipt,
    createdBy = createdBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
