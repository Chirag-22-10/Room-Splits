package com.roomsplits.app.ui.screens.friends

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.domain.Friend
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/** A group you share with the friend: your balance there and the payments that would settle it. */
data class SharedGroup(val group: Group, val amounts: Map<String, Long>, val settle: List<Debt>)

data class FriendDetailState(
    val key: String,
    val friend: Friend? = null,
    val shared: List<SharedGroup> = emptyList(),
    val myUserId: String? = null,
    val opening: Boolean = false,
    /** True once the friends list has been read, so "not found" can be told apart from "still loading". */
    val loaded: Boolean = false,
)

sealed interface FriendDetailIntent {
    /** Add a 1:1 expense, creating the 1:1 group the first time. */
    data object AddExpense : FriendDetailIntent
}

sealed interface FriendDetailEffect {
    data class OpenExpenseEditor(val groupId: String) : FriendDetailEffect

    data class ShowMessage(val message: String) : FriendDetailEffect
}

class FriendDetailViewModel(
    key: String,
    private val groupRepository: GroupRepository,
    getFriends: GetFriends,
    auth: AuthRepository,
) : MviViewModel<FriendDetailState, FriendDetailIntent, FriendDetailEffect>(
    FriendDetailState(key = key, myUserId = auth.currentUser?.id),
) {
    init {
        viewModelScope.launch {
            combine(getFriends(), groupRepository.observeGroups()) { friends, groups -> friends to groups }
                .collect { (friends, groups) ->
                    val friend = friends.firstOrNull { it.key == key }
                    val me = currentState.myUserId
                    val shared = friend?.groupIds.orEmpty().mapNotNull { id ->
                        val group = groups.firstOrNull { it.id == id } ?: return@mapNotNull null
                        val amounts = friend?.byGroup?.get(id).orEmpty()
                        SharedGroup(group, amounts, amounts.keys.mapNotNull { debtIn(friend, group, me, it) })
                    }
                    setState { copy(friend = friend, shared = shared, loaded = true) }
                }
        }
    }

    override fun onIntent(intent: FriendDetailIntent) = when (intent) {
        FriendDetailIntent.AddExpense -> addExpense()
    }

    private fun addExpense() {
        val friend = currentState.friend ?: return
        friend.directGroupId?.let {
            sendEffect(FriendDetailEffect.OpenExpenseEditor(it))
            return
        }
        if (currentState.opening) return
        setState { copy(opening = true) }
        viewModelScope.launch {
            // Someone with an account is found by email; a placeholder by name.
            val result = groupRepository.addFriend(
                name = friend.name,
                email = friend.email.takeIf {
                    friend.hasAccount
                },
            )
            setState { copy(opening = false) }
            when (result) {
                is AppResult.Success -> sendEffect(FriendDetailEffect.OpenExpenseEditor(result.value.id))
                is AppResult.Failure -> sendEffect(FriendDetailEffect.ShowMessage(result.error.message))
            }
        }
    }

    /** The payment that would settle [group] between you and [friend] in [currency], if anything's owed. */
    private fun debtIn(friend: Friend?, group: Group, myUserId: String?, currency: String): Debt? {
        friend ?: return null
        val me = myUserId?.let(group::memberFor)?.id ?: return null
        val them = friend.memberIn(group) ?: return null
        val amount = friend.byGroup[group.id]?.get(currency)?.takeIf { it != 0L } ?: return null
        // Positive means they owe you.
        return if (amount > 0) Debt(them, me, amount, currency) else Debt(me, them, abs(amount), currency)
    }
}
