package com.roomsplits.app.ui.screens.expenses

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.api.ExpenseRequest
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
    val group: Group? = null,
    /** The signed-in user's member id in this group. */
    val currentMemberId: String? = null,
    val description: String = "",
    val amountText: String = "",
    val date: LocalDate,
    val paidBy: String? = null,
    /** Member ids taking part in the split. */
    val participants: Set<String> = emptySet(),
    /** Field key ("description", "amount", "payers", "splits") to message. */
    val errors: Map<String, String> = emptyMap(),
    val formError: String? = null,
    val saving: Boolean = false,
) {
    val currency: String get() = group?.currency ?: "INR"

    val decimals: Int get() = Money.decimalsOf(currency)

    /** The amount in minor units, or null while the field is empty or not a number. */
    val amount: Long? get() = MoneyFormat.parse(amountText, decimals)

    /** Group members in group order, limited to those taking part. */
    val participantIds: List<String> get() = group?.members?.map { it.id }?.filter { it in participants }.orEmpty()

    /** Live preview of what each participant owes. Empty until there's an amount and someone to split with. */
    val shares: Map<String, Long>
        get() {
            val total = amount ?: return emptyMap()
            return when (val result = SplitEngine.equal(total, participantIds)) {
                is SplitResult.Ok -> result.shares.associate { it.memberId to it.amount }
                is SplitResult.Invalid -> emptyMap()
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
            splitMode = SplitMode.EQUAL,
            payers = listOfNotNull(paidBy?.let { Payment(it, total) }),
            splits = participantIds.map { SplitInput(it) },
        )
    }
}

sealed interface ExpenseEditorIntent {
    data class DescriptionChanged(val value: String) : ExpenseEditorIntent

    data class AmountChanged(val value: String) : ExpenseEditorIntent

    data class DateChanged(val date: LocalDate) : ExpenseEditorIntent

    data class PaidByChanged(val memberId: String) : ExpenseEditorIntent

    data class ParticipantToggled(val memberId: String) : ExpenseEditorIntent

    /** Selects everyone, or nobody when everyone is already selected. */
    data object AllParticipantsToggled : ExpenseEditorIntent

    data object Save : ExpenseEditorIntent
}

sealed interface ExpenseEditorEffect {
    /** Saved; [offline] means it's on this device only and will be sent later. */
    data class Saved(val offline: Boolean) : ExpenseEditorEffect
}

class ExpenseEditorViewModel(
    groupId: String,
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
            setState {
                copy(
                    group = group,
                    currentMemberId = me?.id,
                    paidBy = paidBy ?: me?.id ?: group.members.firstOrNull()?.id,
                    participants = participants.ifEmpty { group.members.mapTo(mutableSetOf()) { it.id } },
                )
            }
        }
    }

    override fun onIntent(intent: ExpenseEditorIntent) = when (intent) {
        is ExpenseEditorIntent.DescriptionChanged -> setState {
            copy(description = intent.value, errors = errors - "description", formError = null)
        }

        is ExpenseEditorIntent.AmountChanged -> setState {
            if (isAmountInput(intent.value, decimals)) {
                copy(amountText = intent.value, errors = errors - "amount" - "payers" - "splits", formError = null)
            } else {
                this
            }
        }

        is ExpenseEditorIntent.DateChanged -> setState { copy(date = intent.date) }

        is ExpenseEditorIntent.PaidByChanged -> setState { copy(paidBy = intent.memberId, errors = errors - "payers") }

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
            when (val result = expenses.add(group.id, state.toRequest(), memberIds, userId)) {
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
