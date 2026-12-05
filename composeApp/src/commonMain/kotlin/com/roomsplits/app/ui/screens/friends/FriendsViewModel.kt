package com.roomsplits.app.ui.screens.friends

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.domain.Friend
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.domain.RefreshEverything
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.app.ui.screens.groups.AddMemberForm
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class FriendsState(
    val friends: List<Friend> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Non-null while "Add a friend" is open. */
    val addFriend: AddMemberForm? = null,
)

sealed interface FriendsIntent {
    data object Refresh : FriendsIntent

    data object OpenAddFriend : FriendsIntent

    data class NameChanged(val value: String) : FriendsIntent

    data class EmailChanged(val value: String) : FriendsIntent

    data object SubmitAddFriend : FriendsIntent

    data object DismissAddFriend : FriendsIntent
}

sealed interface FriendsEffect {
    data class OpenFriend(val key: String) : FriendsEffect

    data class ShowMessage(val message: String) : FriendsEffect
}

class FriendsViewModel(
    private val groups: GroupRepository,
    private val refreshEverything: RefreshEverything,
    getFriends: GetFriends,
    private val auth: AuthRepository,
) : MviViewModel<FriendsState, FriendsIntent, FriendsEffect>(FriendsState()) {
    init {
        viewModelScope.launch { getFriends().collect { setState { copy(friends = it, loading = false) } } }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: FriendsIntent) = when (intent) {
        FriendsIntent.Refresh -> refresh(userInitiated = true)
        FriendsIntent.OpenAddFriend -> setState { copy(addFriend = AddMemberForm()) }
        is FriendsIntent.NameChanged -> updateForm { copy(name = intent.value, nameError = null, formError = null) }
        is FriendsIntent.EmailChanged -> updateForm { copy(email = intent.value, emailError = null, formError = null) }
        FriendsIntent.SubmitAddFriend -> addFriend()
        FriendsIntent.DismissAddFriend -> setState { if (addFriend?.saving == true) this else copy(addFriend = null) }
    }

    private fun updateForm(change: AddMemberForm.() -> AddMemberForm) = setState {
        copy(addFriend = addFriend?.change())
    }

    private fun addFriend() {
        val form = currentState.addFriend ?: return
        if (form.saving) return
        updateForm { copy(saving = true, formError = null) }
        viewModelScope.launch {
            when (val result = groups.addFriend(form.name, form.email)) {
                is AppResult.Success -> {
                    setState { copy(addFriend = null) }
                    val me = auth.currentUser?.id
                    val friend = me?.let(result.value::otherMember)
                    friend?.let { sendEffect(FriendsEffect.OpenFriend(it.userId ?: (Friend.MEMBER_PREFIX + it.id))) }
                }

                is AppResult.Failure -> {
                    val fields = (result.error as? AppError.Validation)?.fields.orEmpty()
                    updateForm {
                        copy(
                            saving = false,
                            nameError = fields["name"],
                            emailError = fields["email"],
                            formError = result.error.message.takeIf { fields.isEmpty() },
                        )
                    }
                }
            }
        }
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = userInitiated) }
        viewModelScope.launch {
            val result = refreshEverything()
            setState { copy(refreshing = false) }
            if (result is AppResult.Failure &&
                userInitiated
            ) {
                sendEffect(FriendsEffect.ShowMessage(result.error.message))
            }
        }
    }
}
