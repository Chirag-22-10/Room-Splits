package com.roomsplits.app.ui.screens.settle

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.app.ui.screens.expenses.ExpenseEditorViewModel
import com.roomsplits.shared.api.SettlementRequest
import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Where the screen was opened from: a suggested payment, or nothing in particular. */
data class SettleUpPrefill(
    val fromMemberId: String? = null,
    val toMemberId: String? = null,
    val amount: Long? = null,
    val currency: String? = null,
)

data class SettleUpState(
    val groupId: String,
    val group: Group? = null,
    val myMemberId: String? = null,
    val balances: GroupBalances = GroupBalances.Empty,
    val from: String? = null,
    val to: String? = null,
    val currency: String = "INR",
    val amountText: String = "",
    val method: String? = null,
    val note: String = "",
    val date: LocalDate,
    val errors: Map<String, String> = emptyMap(),
    val formError: String? = null,
    val saving: Boolean = false,
) {
    val decimals: Int get() = Money.decimalsOf(currency)

    val amount: Long? get() = MoneyFormat.parse(amountText, decimals)

    /** What [from] currently owes [to] according to the group's suggested payments, if anything. */
    val outstanding: Long?
        get() = balances.debts.firstOrNull { it.from == from && it.to == to && it.currency == currency }?.amount

    fun toRequest() = SettlementRequest(
        id = "",
        fromMemberId = from.orEmpty(),
        toMemberId = to.orEmpty(),
        amount = amount ?: 0,
        currency = currency,
        date = date,
        note = note,
        method = method,
    )
}

sealed interface SettleUpIntent {
    data class FromChanged(val memberId: String) : SettleUpIntent

    data class ToChanged(val memberId: String) : SettleUpIntent

    data object Swap : SettleUpIntent

    data class AmountChanged(val value: String) : SettleUpIntent

    /** Fills in the whole outstanding amount, or a fraction of it. */
    data class UseOutstanding(val fraction: Int = 1) : SettleUpIntent

    data class MethodChanged(val method: String?) : SettleUpIntent

    data class NoteChanged(val value: String) : SettleUpIntent

    data object Save : SettleUpIntent
}

sealed interface SettleUpEffect {
    data class Recorded(val message: String) : SettleUpEffect
}

class SettleUpViewModel(
    groupId: String,
    prefill: SettleUpPrefill,
    groups: GroupRepository,
    private val settlements: SettlementRepository,
    balances: GetGroupBalances,
    auth: AuthRepository,
    initialDate: LocalDate = today(),
) : MviViewModel<SettleUpState, SettleUpIntent, SettleUpEffect>(SettleUpState(groupId = groupId, date = initialDate)) {
    init {
        viewModelScope.launch {
            val group = groups.observeGroup(groupId).filterNotNull().first()
            val me = auth.currentUser?.id?.let(group::memberFor)?.id
            val current = balances(groupId).first()
            setState {
                val start = prefill.fromMemberId?.let { prefill } ?: suggestion(current, me, group)
                copy(
                    group = group,
                    myMemberId = me,
                    balances = current,
                    from = start.fromMemberId,
                    to = start.toMemberId,
                    currency = start.currency ?: group.currency,
                    amountText = start.amount?.let {
                        MoneyFormat.editable(it, Money.decimalsOf(start.currency ?: group.currency))
                    }.orEmpty(),
                )
            }
            balances(groupId).collect { setState { copy(balances = it) } }
        }
    }

    override fun onIntent(intent: SettleUpIntent) = when (intent) {
        is SettleUpIntent.FromChanged -> setState {
            copy(from = intent.memberId, to = if (to == intent.memberId) from else to, errors = errors - "from" - "to")
        }

        is SettleUpIntent.ToChanged -> setState {
            copy(
                to = intent.memberId,
                from = if (from ==
                    intent.memberId
                ) {
                    to
                } else {
                    from
                },
                errors = errors - "from" - "to",
            )
        }

        SettleUpIntent.Swap -> setState { copy(from = to, to = from, errors = errors - "from" - "to") }

        is SettleUpIntent.AmountChanged -> setState {
            if (ExpenseEditorViewModel.isAmountInput(intent.value, decimals)) {
                copy(amountText = intent.value, errors = errors - "amount")
            } else {
                this
            }
        }

        is SettleUpIntent.UseOutstanding -> setState {
            val owed = outstanding ?: return@setState this
            copy(amountText = MoneyFormat.editable(owed / intent.fraction, decimals), errors = errors - "amount")
        }

        is SettleUpIntent.MethodChanged -> setState { copy(method = intent.method) }

        is SettleUpIntent.NoteChanged -> setState { copy(note = intent.value, errors = errors - "note") }

        SettleUpIntent.Save -> save()
    }

    private fun save() {
        val state = currentState
        val group = state.group ?: return
        if (state.saving) return
        setState { copy(saving = true, formError = null) }
        viewModelScope.launch {
            val memberIds = group.members.mapTo(mutableSetOf()) { it.id }
            when (val result = settlements.record(group.id, state.toRequest(), memberIds)) {
                is AppResult.Success -> {
                    val payment = result.value
                    val amount = MoneyFormat.display(Money(payment.amount, payment.currency))
                    sendEffect(SettleUpEffect.Recorded("Payment of $amount recorded"))
                }

                is AppResult.Failure -> {
                    val fields = (result.error as? AppError.Validation)?.fields.orEmpty()
                    setState { copy(errors = fields, formError = result.error.message.takeIf { fields.isEmpty() }) }
                }
            }
            setState { copy(saving = false) }
        }
    }

    private companion object {
        /** With nothing prefilled: settle your biggest debt, else collect your biggest credit, else pay someone. */
        fun suggestion(balances: GroupBalances, me: String?, group: Group): SettleUpPrefill {
            val mine = balances.debts.filter { it.from == me || it.to == me }
            val debt = mine.filter { it.from == me }.maxByOrNull { it.amount } ?: mine.maxByOrNull { it.amount }
            if (debt != null) return SettleUpPrefill(debt.from, debt.to, debt.amount, debt.currency)
            val other = group.members.firstOrNull { it.id != me }?.id
            return SettleUpPrefill(fromMemberId = me, toMemberId = other)
        }
    }
}
