package com.roomsplits.app.ui.screens.people

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.platform.PickedContact
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.AuthValidation
import com.roomsplits.shared.validation.GroupValidation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Someone who could be added: from your other groups, your contacts, or typed in. */
data class Candidate(
    /** Stable identity for selection: user id, "member:<id>", "contact:<id>" or "new:<text>". */
    val key: String,
    val name: String,
    val email: String? = null,
    val phone: String? = null,
    /** True when they already use Room Splits (we know their account). */
    val onRoomSplits: Boolean = false,
    val source: Source = Source.Typed,
) {
    enum class Source { People, Contacts, Typed }
}

data class AddPeopleState(
    /** Null when adding a friend for one-to-one splitting rather than to a group. */
    val groupId: String?,
    val group: Group? = null,
    val query: String = "",
    /** People you already split with elsewhere. */
    val known: List<Candidate> = emptyList(),
    /** People picked from the phone's contacts (#110). */
    val contacts: List<Candidate> = emptyList(),
    val selected: List<Candidate> = emptyList(),
    /** Per candidate key: why they couldn't be added. */
    val errors: Map<String, String> = emptyMap(),
    val saving: Boolean = false,
    val invite: GroupInvite? = null,
    val loadingInvite: Boolean = false,
) {
    val isFriendMode: Boolean get() = groupId == null

    private val existingKeys: Set<String>
        get() = group?.members.orEmpty().flatMap { listOfNotNull(it.userId, "member:${it.id}", it.email) }.toSet()

    /** Known people and contacts matching the search, minus who's already in the group or selected. */
    val suggestions: List<Candidate>
        get() {
            val q = query.trim().lowercase()
            val chosen = selected.map { it.key }.toSet()
            val chosenEmails = selected.mapNotNull { it.email?.lowercase() }.toSet()
            return (contacts + known)
                .distinctBy { it.email?.lowercase() ?: it.key }
                .filter { it.key !in chosen && it.key !in existingKeys }
                .filter { it.email == null || (it.email !in existingKeys && it.email.lowercase() !in chosenEmails) }
                .filter { q.isEmpty() || q in it.name.lowercase() || q in it.email.orEmpty().lowercase() }
        }

    /** "Add “Meera” as a new person", offered for whatever has been typed. */
    val typedCandidate: Candidate?
        get() {
            val text = query.trim()
            if (text.isEmpty()) return null
            val isEmail = AuthValidation.emailError(text) == null
            return if (isEmail) {
                Candidate(
                    "new:${text.lowercase()}",
                    text.substringBefore('@'),
                    email = AuthValidation.normalizeEmail(text),
                )
            } else {
                Candidate("new:${text.lowercase()}", AuthValidation.normalizeName(text))
            }
        }

    val canSave: Boolean get() = selected.isNotEmpty() && !saving
}

sealed interface AddPeopleIntent {
    data class QueryChanged(val value: String) : AddPeopleIntent

    data class Toggle(val candidate: Candidate) : AddPeopleIntent

    /** People chosen in the phone's contact picker. */
    data class ContactsPicked(val contacts: List<Candidate>) : AddPeopleIntent

    data object Save : AddPeopleIntent

    data object LoadInvite : AddPeopleIntent
}

sealed interface AddPeopleEffect {
    /** Everyone was added. [openFriendKey] is set when one friend was added from the Friends tab. */
    data class Done(val message: String, val openFriendKey: String? = null) : AddPeopleEffect

    data class ShowMessage(val message: String) : AddPeopleEffect
}

class AddPeopleViewModel(
    groupId: String?,
    private val groups: GroupRepository,
    getFriends: GetFriends,
    private val auth: AuthRepository,
) : MviViewModel<AddPeopleState, AddPeopleIntent, AddPeopleEffect>(AddPeopleState(groupId = groupId)) {
    init {
        viewModelScope.launch {
            val groupFlow = groupId?.let(groups::observeGroup) ?: flowOf(null)
            combine(groupFlow, getFriends()) { group, friends -> group to friends }.collect { (group, friends) ->
                val known = friends.map { friend ->
                    Candidate(
                        friend.key,
                        friend.name,
                        friend.email,
                        onRoomSplits = friend.hasAccount,
                        source = Candidate.Source.People,
                    )
                }
                setState { copy(group = group, known = known) }
            }
        }
    }

    override fun onIntent(intent: AddPeopleIntent) = when (intent) {
        is AddPeopleIntent.QueryChanged -> setState { copy(query = intent.value) }

        is AddPeopleIntent.Toggle -> setState {
            val key = intent.candidate.key
            if (selected.any { it.key == key }) {
                copy(selected = selected.filterNot { it.key == key }, errors = errors - key)
            } else {
                // Picking what was typed clears the search, ready for the next person.
                val clear = intent.candidate.source == Candidate.Source.Typed
                copy(selected = selected + intent.candidate, query = if (clear) "" else query)
            }
        }

        is AddPeopleIntent.ContactsPicked -> setState {
            val fresh = intent.contacts.filter { c -> selected.none { it.key == c.key } }
            copy(contacts = (contacts + fresh).distinctBy { it.key }, selected = selected + fresh)
        }

        AddPeopleIntent.Save -> save()

        AddPeopleIntent.LoadInvite -> loadInvite()
    }

    private fun save() {
        val state = currentState
        if (!state.canSave) return
        if (!state.isFriendMode && state.group != null) {
            val room = GroupValidation.MEMBERS_MAX - state.group.members.size
            if (state.selected.size > room) {
                sendEffect(
                    AddPeopleEffect.ShowMessage(
                        "A group can have at most ${GroupValidation.MEMBERS_MAX} people. You can add $room more.",
                    ),
                )
                return
            }
        }
        setState { copy(saving = true, errors = emptyMap()) }
        viewModelScope.launch {
            val failed = mutableMapOf<String, String>()
            var lastFriendKey: String? = null
            for (candidate in state.selected) {
                // Someone already on Room Splits is found by email; anyone else joins by name (and email if known).
                val name = candidate.name.takeIf { candidate.email == null || !candidate.onRoomSplits }
                val result = if (state.groupId == null) {
                    groups.addFriend(name, candidate.email)
                } else {
                    groups.addMember(state.groupId, name, candidate.email)
                }
                when (result) {
                    is AppResult.Success -> if (state.isFriendMode) {
                        val other = auth.currentUser?.id?.let(result.value::otherMember)
                        lastFriendKey = other?.let { it.userId ?: "member:${it.id}" }
                    }

                    is AppResult.Failure -> {
                        val fields = (result.error as? AppError.Validation)?.fields.orEmpty()
                        failed[candidate.key] = fields["email"] ?: fields["name"] ?: result.error.message
                    }
                }
            }
            val added = state.selected.size - failed.size
            if (failed.isEmpty()) {
                val who = if (added == 1) state.selected.single().name else "$added people"
                val base = if (state.isFriendMode) "$who added to friends" else "$who added to the group"
                // Contacts without an email can't be linked to an account: they need the invite link.
                val noEmail = state.selected.filter { it.source == Candidate.Source.Contacts && it.email == null }
                val message = if (noEmail.isEmpty() || state.isFriendMode) {
                    base
                } else {
                    "$base. Share the invite link with ${noEmail.joinToString { it.name }} so they can join."
                }
                sendEffect(AddPeopleEffect.Done(message, openFriendKey = lastFriendKey.takeIf { added == 1 }))
            }
            // Whoever couldn't be added stays selected, with the reason next to them.
            setState { copy(saving = false, selected = selected.filter { it.key in failed }, errors = failed) }
        }
    }

    private fun loadInvite() {
        val groupId = currentState.groupId ?: return
        if (currentState.loadingInvite || currentState.invite != null) return
        setState { copy(loadingInvite = true) }
        viewModelScope.launch {
            when (val result = groups.createInvite(groupId)) {
                is AppResult.Success -> setState { copy(invite = result.value, loadingInvite = false) }

                is AppResult.Failure -> {
                    setState { copy(loadingInvite = false) }
                    sendEffect(AddPeopleEffect.ShowMessage(result.error.message))
                }
            }
        }
    }
}

/** A picked contact as someone to add. Their email (if any) links them to their Room Splits account. */
fun PickedContact.toCandidate() = Candidate(
    key = "contact:${email?.lowercase() ?: id}",
    name = name,
    email = email?.trim()?.lowercase(),
    phone = phone,
    source = Candidate.Source.Contacts,
)
