package com.roomsplits.app.ui.screens.expenses

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.CategorySuggester
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.split.SplitEngine
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import com.roomsplits.shared.split.SplitResult
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class ExpenseEditorState(
    val groupId: String,
    /** The expense being edited; null when adding a new one. */
    val editing: LocalExpense? = null,
    val group: Group? = null,
    /** The signed-in user's member id in this group. */
    val currentMemberId: String? = null,
    val description: String = "",
    val category: ExpenseCategory = ExpenseCategory.GENERAL,
    /** Set once the person picks a category; until then it follows the description. */
    val categoryChosen: Boolean = false,
    val amountText: String = "",
    val date: LocalDate,
    /** The single payer. Ignored while [multiplePayers] is on. */
    val paidBy: String? = null,
    /** Several people paid; [paidTexts] says how much each. */
    val multiplePayers: Boolean = false,
    val paidTexts: Map<String, String> = emptyMap(),
    /** Member ids taking part in an equal split. */
    val participants: Set<String> = emptySet(),
    val splitMode: SplitMode = SplitMode.EQUAL,
    /** What was typed per member for each non-equal mode, kept so switching modes back and forth loses nothing. */
    val splitTexts: Map<SplitMode, Map<String, String>> = emptyMap(),
    /** Field key ("description", "amount", "payers", "splits") to message. */
    val errors: Map<String, String> = emptyMap(),
    val formError: String? = null,
    val saving: Boolean = false,
    val chosenCurrency: String? = null,
) {
    val isEditing: Boolean get() = editing != null

    /** Picked in the editor; otherwise an edited expense keeps its own and a new one uses the group's. */
    val currency: String get() = chosenCurrency ?: editing?.expense?.currency ?: group?.currency ?: "INR"

    val decimals: Int get() = Money.decimalsOf(currency)

    /** The amount in minor units, or null while the field is empty or not a number. */
    val amount: Long? get() = MoneyFormat.parse(amountText, decimals)

    /** Group members in group order, limited to those taking part in an equal split. */
    val participantIds: List<String> get() = group?.members?.map { it.id }?.filter { it in participants }.orEmpty()

    /** Decimal places the per-member field accepts in [mode]: money, hundredths of a percent, whole shares. */
    fun valueDecimals(mode: SplitMode = splitMode): Int = when (mode) {
        SplitMode.EXACT -> decimals
        SplitMode.PERCENT -> 2
        SplitMode.SHARES, SplitMode.EQUAL -> 0
    }

    fun splitText(memberId: String): String = splitTexts[splitMode]?.get(memberId).orEmpty()

    /** What goes to the split engine: everyone ticked (equal), or everyone with a value above zero. */
    val splitInputs: List<SplitInput>
        get() = if (splitMode == SplitMode.EQUAL) {
            participantIds.map { SplitInput(it) }
        } else {
            group?.members.orEmpty().mapNotNull { member ->
                val value = MoneyFormat.parse(splitText(member.id), valueDecimals()) ?: return@mapNotNull null
                if (value > 0) SplitInput(member.id, value) else null
            }
        }

    private val splitResult: SplitResult? get() = amount?.let { SplitEngine.split(it, splitMode, splitInputs) }

    /** Live preview of what each person owes. Empty while the split can't be worked out yet. */
    val shares: Map<String, Long>
        get() = (splitResult as? SplitResult.Ok)?.shares?.associate { it.memberId to it.amount }.orEmpty()

    /** A one-line status under the split: how much is left to assign, or that it adds up. */
    val splitProgress: SplitProgress?
        get() {
            val total = amount?.takeIf { it > 0 } ?: return null
            val inputs = splitInputs
            fun money(minor: Long) = MoneyFormat.display(Money(minor, currency))
            return when (splitMode) {
                SplitMode.EQUAL -> {
                    val people = inputs.size
                    if (people == 0) return SplitProgress("Choose who to split with.", SplitProgress.Status.Incomplete)
                    val each = shares.values.minOrNull() ?: return null
                    val text = if (people ==
                        1
                    ) {
                        "${money(total)} for one person"
                    } else {
                        "${money(each)} each · $people people"
                    }
                    SplitProgress(text, SplitProgress.Status.Complete)
                }

                SplitMode.EXACT -> {
                    val left = total - inputs.sumOf { it.value }
                    when {
                        left == 0L -> SplitProgress("All ${money(total)} assigned", SplitProgress.Status.Complete)

                        left > 0 -> SplitProgress(
                            "${money(left)} left of ${money(total)}",
                            SplitProgress.Status.Incomplete,
                        )

                        else -> SplitProgress("${money(-left)} over the total", SplitProgress.Status.Over)
                    }
                }

                SplitMode.PERCENT -> {
                    val left = SplitEngine.PERCENT_TOTAL - inputs.sumOf { it.value }
                    fun pct(bp: Long) = MoneyFormat.editable(bp, 2) + "%"
                    when {
                        left == 0L -> SplitProgress("100% assigned", SplitProgress.Status.Complete)
                        left > 0 -> SplitProgress("${pct(left)} left", SplitProgress.Status.Incomplete)
                        else -> SplitProgress("${pct(-left)} over 100%", SplitProgress.Status.Over)
                    }
                }

                SplitMode.SHARES -> {
                    val count = inputs.sumOf { it.value }
                    if (count == 0L) {
                        SplitProgress("Give at least one person a share.", SplitProgress.Status.Incomplete)
                    } else {
                        SplitProgress(
                            "$count ${if (count == 1L) "share" else "shares"} in total",
                            SplitProgress.Status.Complete,
                        )
                    }
                }
            }
        }

    /** Who paid how much, in minor units. */
    val payers: List<Payment>
        get() = if (multiplePayers) {
            group?.members.orEmpty().mapNotNull { member ->
                val paid = MoneyFormat.parse(paidTexts[member.id].orEmpty(), decimals) ?: return@mapNotNull null
                if (paid > 0) Payment(member.id, paid) else null
            }
        } else {
            listOfNotNull(paidBy?.let { Payment(it, amount ?: 0) })
        }

    /** With several payers: how much of the total is still to be covered. */
    val payerProgress: SplitProgress?
        get() {
            if (!multiplePayers) return null
            val total = amount?.takeIf { it > 0 } ?: return null
            val left = total - payers.sumOf { it.amount }
            fun money(minor: Long) = MoneyFormat.display(Money(minor, currency))
            return when {
                left == 0L -> SplitProgress("Payments add up to ${money(total)}", SplitProgress.Status.Complete)
                left > 0 -> SplitProgress("${money(left)} still to cover", SplitProgress.Status.Incomplete)
                else -> SplitProgress("${money(-left)} more than the total", SplitProgress.Status.Over)
            }
        }

    fun toRequest(): ExpenseRequest {
        val total = amount ?: 0
        return ExpenseRequest(
            id = "",
            description = description,
            amount = total,
            currency = currency,
            date = date,
            splitMode = splitMode,
            payers = payers,
            splits = splitInputs,
            category = category,
        )
    }
}

data class SplitProgress(val text: String, val status: Status) {
    enum class Status { Complete, Incomplete, Over }
}

sealed interface ExpenseEditorIntent {
    data class DescriptionChanged(val value: String) : ExpenseEditorIntent

    data class CategoryChanged(val category: ExpenseCategory) : ExpenseEditorIntent

    data class CurrencyChanged(val code: String) : ExpenseEditorIntent

    data class AmountChanged(val value: String) : ExpenseEditorIntent

    data class DateChanged(val date: LocalDate) : ExpenseEditorIntent

    data class PaidByChanged(val memberId: String) : ExpenseEditorIntent

    /** Switches between one payer and several. */
    data class MultiplePayersChanged(val enabled: Boolean) : ExpenseEditorIntent

    data class PaidAmountChanged(val memberId: String, val value: String) : ExpenseEditorIntent

    data class ParticipantToggled(val memberId: String) : ExpenseEditorIntent

    /** Selects everyone, or nobody when everyone is already selected. */
    data object AllParticipantsToggled : ExpenseEditorIntent

    data class SplitModeChanged(val mode: SplitMode) : ExpenseEditorIntent

    /** What was typed for [memberId] in the current non-equal mode. */
    data class SplitValueChanged(val memberId: String, val value: String) : ExpenseEditorIntent

    data object Save : ExpenseEditorIntent
}

sealed interface ExpenseEditorEffect {
    /** Saved; [offline] means it's on this device only and will be sent later. */
    data class Saved(val offline: Boolean) : ExpenseEditorEffect
}

class ExpenseEditorViewModel(
    groupId: String,
    expenseId: String?,
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    private val auth: AuthRepository,
    initialDate: LocalDate = today(),
) : MviViewModel<ExpenseEditorState, ExpenseEditorIntent, ExpenseEditorEffect>(
    ExpenseEditorState(groupId = groupId, date = initialDate),
) {
    init {
        viewModelScope.launch {
            val group = groups.observeGroup(groupId).filterNotNull().first()
            val me = auth.currentUser?.id?.let(group::memberFor)
            val existing = expenseId?.let { expenses.get(it) }
            setState {
                val base = copy(group = group, currentMemberId = me?.id)
                if (existing != null) {
                    base.filledFrom(existing)
                } else {
                    base.copy(
                        paidBy = paidBy ?: me?.id ?: group.members.firstOrNull()?.id,
                        participants = participants.ifEmpty { group.members.mapTo(mutableSetOf()) { it.id } },
                    )
                }
            }
        }
    }

    override fun onIntent(intent: ExpenseEditorIntent) = when (intent) {
        is ExpenseEditorIntent.DescriptionChanged -> setState {
            val suggested = if (categoryChosen) {
                category
            } else {
                CategorySuggester.suggest(intent.value)
                    ?: ExpenseCategory.GENERAL
            }
            copy(description = intent.value, category = suggested, errors = errors - "description", formError = null)
        }

        is ExpenseEditorIntent.CategoryChanged -> setState { copy(category = intent.category, categoryChosen = true) }

        is ExpenseEditorIntent.CurrencyChanged -> setState {
            // Amounts typed so far keep their digits; anything with too many decimals for the new currency is cleared.
            val next = copy(chosenCurrency = intent.code)
            fun fits(text: String) = isAmountInput(text, next.decimals)
            next.copy(
                amountText = amountText.takeIf(::fits).orEmpty(),
                paidTexts = paidTexts.filterValues(::fits),
                splitTexts = splitTexts.mapValues { (mode, texts) ->
                    if (mode == SplitMode.EXACT) texts.filterValues(::fits) else texts
                },
                errors = errors - "amount" - "payers" - "splits",
            )
        }

        is ExpenseEditorIntent.AmountChanged -> setState {
            if (isAmountInput(intent.value, decimals)) {
                copy(amountText = intent.value, errors = errors - "amount" - "payers" - "splits", formError = null)
            } else {
                this
            }
        }

        is ExpenseEditorIntent.DateChanged -> setState { copy(date = intent.date) }

        is ExpenseEditorIntent.PaidByChanged -> setState {
            copy(paidBy = intent.memberId, multiplePayers = false, errors = errors - "payers")
        }

        is ExpenseEditorIntent.MultiplePayersChanged -> setState {
            // Start from the single payer covering everything, so the numbers add up until edited.
            val start = if (intent.enabled && paidTexts.isEmpty()) {
                listOfNotNull(paidBy?.let { it to amountText }).toMap()
            } else {
                paidTexts
            }
            copy(multiplePayers = intent.enabled, paidTexts = start, errors = errors - "payers")
        }

        is ExpenseEditorIntent.PaidAmountChanged -> setState {
            if (isAmountInput(intent.value, decimals)) {
                copy(paidTexts = paidTexts + (intent.memberId to intent.value), errors = errors - "payers")
            } else {
                this
            }
        }

        is ExpenseEditorIntent.ParticipantToggled -> setState {
            val next = if (intent.memberId in
                participants
            ) {
                participants - intent.memberId
            } else {
                participants + intent.memberId
            }
            copy(participants = next, errors = errors - "splits")
        }

        ExpenseEditorIntent.AllParticipantsToggled -> setState {
            val everyone = group?.members?.mapTo(mutableSetOf()) { it.id }.orEmpty()
            copy(participants = if (participants == everyone) emptySet() else everyone, errors = errors - "splits")
        }

        is ExpenseEditorIntent.SplitModeChanged -> setState {
            // Shares start at one each for everyone, the most common starting point.
            val texts = if (intent.mode == SplitMode.SHARES && splitTexts[SplitMode.SHARES].isNullOrEmpty()) {
                splitTexts + (SplitMode.SHARES to group?.members.orEmpty().associate { it.id to "1" })
            } else {
                splitTexts
            }
            copy(splitMode = intent.mode, splitTexts = texts, errors = errors - "splits")
        }

        is ExpenseEditorIntent.SplitValueChanged -> setState {
            if (splitMode == SplitMode.EQUAL || !isAmountInput(intent.value, valueDecimals())) {
                this
            } else {
                val current = splitTexts[splitMode].orEmpty() + (intent.memberId to intent.value)
                copy(splitTexts = splitTexts + (splitMode to current), errors = errors - "splits")
            }
        }

        ExpenseEditorIntent.Save -> save()
    }

    private fun save() {
        val state = currentState
        val group = state.group ?: return
        if (state.saving) return
        val userId = auth.currentUser?.id ?: return
        setState { copy(saving = true, formError = null) }
        viewModelScope.launch {
            val memberIds = group.members.mapTo(mutableSetOf()) { it.id }
            val result = when (val original = state.editing) {
                null -> expenses.add(group.id, state.toRequest(), memberIds, userId)
                else -> expenses.update(original, state.toRequest(), memberIds)
            }
            when (result) {
                is AppResult.Success -> sendEffect(ExpenseEditorEffect.Saved(result.value.sync == SyncState.LOCAL_ONLY))

                is AppResult.Failure -> {
                    val fields = (result.error as? AppError.Validation)?.fields.orEmpty()
                    setState { copy(errors = fields, formError = result.error.message.takeIf { fields.isEmpty() }) }
                }
            }
            setState { copy(saving = false) }
        }
    }

    companion object {
        /** Accepts partial input while typing ("", "12", "12.", "12.5") but nothing that can't become an amount. */
        fun isAmountInput(text: String, decimals: Int): Boolean {
            if (text.isEmpty()) return true
            val pattern = if (decimals == 0) Regex("\\d{1,12}") else Regex("\\d{0,12}(\\.\\d{0,$decimals})?")
            return pattern.matches(text)
        }
    }
}

/** The editor's fields for an existing expense, so it can be changed in the same screen it was added with. */
internal fun ExpenseEditorState.filledFrom(local: LocalExpense): ExpenseEditorState {
    val expense = local.expense
    val moneyDecimals = Money.decimalsOf(expense.currency)
    fun money(minor: Long) = MoneyFormat.editable(minor, moneyDecimals)
    val withSplit = copy(editing = local, splitMode = expense.splitMode)
    val singlePayer = expense.payers.singleOrNull()
    return withSplit.copy(
        description = expense.description,
        category = expense.category,
        categoryChosen = true,
        amountText = money(expense.amount),
        date = expense.date,
        participants = if (expense.splitMode ==
            SplitMode.EQUAL
        ) {
            expense.splits.mapTo(mutableSetOf()) { it.memberId }
        } else {
            participants
        },
        splitTexts = if (expense.splitMode == SplitMode.EQUAL) {
            emptyMap()
        } else {
            val decimals = withSplit.valueDecimals(expense.splitMode)
            mapOf(
                expense.splitMode to
                    expense.splits.associate { it.memberId to MoneyFormat.editable(it.value, decimals) },
            )
        },
        paidBy = singlePayer?.memberId ?: expense.payers.firstOrNull()?.memberId,
        multiplePayers = singlePayer == null,
        paidTexts = if (singlePayer ==
            null
        ) {
            expense.payers.associate { it.memberId to money(it.amount) }
        } else {
            emptyMap()
        },
    )
}
