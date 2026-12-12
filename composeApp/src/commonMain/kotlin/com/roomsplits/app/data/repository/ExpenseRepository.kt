package com.roomsplits.app.data.repository

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.RoomSplitsDatabase
import com.roomsplits.app.data.db.readMeta
import com.roomsplits.app.data.db.writeMeta
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.data.sync.OutboxOp
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.ReceiptInfo
import com.roomsplits.shared.model.Receipts
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.result.map
import com.roomsplits.shared.validation.ExpenseCheck
import com.roomsplits.shared.validation.ExpenseValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.serializer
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
    private val outbox: Outbox,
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
     * Sends anything waiting in the outbox, then catches up with the server: the first time with the full list,
     * afterwards only what changed since the last refresh (deletions arrive as tombstones). Local changes that
     * haven't been sent yet always win over the server's copy until they're sent (last write wins).
     */
    suspend fun refresh(groupId: String): AppResult<List<Expense>> {
        flushOutbox()
        val db = database.get()
        val since = database.readMeta(sinceKey(groupId), Long.serializer())?.let(Instant::fromEpochMilliseconds)
        val result = api.list(groupId, since)
        if (result is AppResult.Success) {
            val changes = result.value
            db.transaction {
                if (since == null) {
                    // Full list: anything confirmed earlier but missing now was deleted elsewhere.
                    val keep = changes.mapTo(mutableSetOf()) { it.id }
                    db.expenseQueries.selectSyncedIdsByGroup(groupId).awaitAsList()
                        .filterNot { it in keep }
                        .forEach { db.expenseQueries.deleteById(it) }
                }
                for (expense in changes) {
                    if (outbox.hasPending(expense.id)) continue
                    if (expense.deletedAt !=
                        null
                    ) {
                        db.expenseQueries.deleteById(expense.id)
                    } else {
                        db.write(expense, SyncState.SYNCED)
                    }
                }
            }
            // The server's own clock, so a phone with the wrong time never skips changes.
            val newest = changes.maxOfOrNull { it.updatedAt }
            val next = listOfNotNull(since, newest).maxOrNull()
            if (next != null) database.writeMeta(sinceKey(groupId), Long.serializer(), next.toEpochMilliseconds())
        }
        return result.map { list -> list.filter { it.deletedAt == null } }
    }

    private fun sinceKey(groupId: String) = "expenses-since:$groupId"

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

            is AppResult.Failure -> when (result.error) {
                // Never reached the server (or already gone there): nothing left to undo remotely.
                is AppError.NotFound -> AppResult.Success(expense)

                // Offline: it stays deleted here and the delete is sent when the connection is back.
                is AppError.Network -> {
                    outbox.enqueueDelete(expense.groupId, expense.id)
                    AppResult.Success(expense)
                }

                else -> {
                    db.write(expense, local.sync)
                    result
                }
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

    /**
     * Sends queued changes in order. Stops at the first one that can't be sent yet (offline or the server is
     * struggling) so later changes never overtake earlier ones, and schedules a retry with backoff.
     */
    suspend fun flushOutbox(): FlushResult {
        adoptUnqueued()
        val db = database.get()
        for (op in outbox.all()) {
            val now = clock.now()
            if (op.nextAttemptAt > now) return FlushResult.Waiting(op.nextAttemptAt)
            val result: AppResult<Expense?> = when (op) {
                is OutboxOp.UpsertExpense -> upload(op.groupId, op.request)
                is OutboxOp.DeleteExpense -> api.delete(op.groupId, op.entityId).map { null }
            }
            val error = (result as? AppResult.Failure)?.error
            when {
                error == null || (op is OutboxOp.DeleteExpense && error is AppError.NotFound) -> {
                    outbox.complete(op)
                    val saved = (result as? AppResult.Success)?.value
                    // A newer local edit may have been queued meanwhile; then that one decides what's shown.
                    if (saved != null && !outbox.hasPending(saved.id)) db.write(saved, SyncState.SYNCED)
                }

                // Refused for good (e.g. someone in it left the group): drop it; the next refresh shows the truth.
                error.isPermanent() -> {
                    outbox.complete(op)
                    if (op is OutboxOp.UpsertExpense && !outbox.hasPending(op.entityId)) {
                        db.expenseQueries.deleteById(op.entityId)
                    }
                }

                else -> return FlushResult.Waiting(outbox.retryLater(op, now, error.message))
            }
        }
        return FlushResult.Done
    }

    /** Changes saved offline by older versions of the app (before the outbox existed) are queued once. */
    private suspend fun adoptUnqueued() {
        val db = database.get()
        db.expenseQueries.selectUnsynced().awaitAsList()
            .mapNotNull { decode(it.json, it.sync_state) }
            .filter { it.sync == SyncState.LOCAL_ONLY && !outbox.hasPending(it.expense.id) }
            .forEach { outbox.enqueueUpsert(it.expense.groupId, ExpenseRequest.from(it.expense)) }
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
                outbox.enqueueUpsert(optimistic.groupId, ExpenseRequest.from(optimistic))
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

/** What flushing the outbox achieved. */
sealed interface FlushResult {
    data object Done : FlushResult

    /** Something is still waiting; try again at [retryAt]. */
    data class Waiting(val retryAt: Instant) : FlushResult
}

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
