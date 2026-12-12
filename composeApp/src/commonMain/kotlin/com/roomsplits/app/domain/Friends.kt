package com.roomsplits.app.domain

import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.shared.balance.FriendBalance
import com.roomsplits.shared.model.Group
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/** One person you split with, across all groups. */
data class Friend(
    /** Their user id, or "member:<id>" for someone without an account. */
    val key: String,
    val name: String,
    val email: String?,
    /** Per currency, from your side: positive means they owe you. */
    val amounts: Map<String, Long>,
    /** Per group id, per currency, from your side. */
    val byGroup: Map<String, Map<String, Long>>,
    /** Your 1:1 group with them, if you have one. */
    val directGroupId: String?,
    /** Every group you're both in, including the 1:1 one. */
    val groupIds: List<String>,
) {
    val hasAccount: Boolean get() = !key.startsWith(MEMBER_PREFIX)

    /** Their member id in [group]. */
    fun memberIn(group: Group): String? = if (hasAccount) {
        group.memberFor(key)?.id
    } else {
        key.removePrefix(MEMBER_PREFIX).takeIf { id ->
            group.members.any {
                it.id ==
                    id
            }
        }
    }

    companion object {
        const val MEMBER_PREFIX = "member:"
    }
}

/**
 * Everyone you share a group with, plus 1:1 friends, with your balance with each.
 * People with accounts are one entry however many groups you share; placeholders are per group,
 * and only listed when they're a 1:1 friend or have a balance with you.
 */
class GetFriends(
    private val groups: GroupRepository,
    private val overallBalances: GetOverallBalances,
    private val auth: AuthRepository,
) {
    operator fun invoke(): Flow<List<Friend>> = combine(groups.observeGroups(), overallBalances()) { all, balances ->
        val me = auth.currentUser?.id ?: return@combine emptyList()
        buildFriends(me, all, balances)
    }.flowOn(Dispatchers.Default)
}

/** The friend list for [me] from [all] cached groups and the overall balances. Pure, so it's easy to test. */
internal fun buildFriends(me: String, all: List<Group>, balances: List<FriendBalance>): List<Friend> {
    data class Entry(var name: String, var email: String?, val groupIds: MutableList<String>, var direct: String?)
    val people = linkedMapOf<String, Entry>()
    for (group in all) {
        if (group.memberFor(me) == null) continue
        for (member in group.members) {
            if (member.userId == me) continue
            val key = member.userId ?: (Friend.MEMBER_PREFIX + member.id)
            // Placeholders in ordinary groups are that group's business unless money is involved.
            if (member.userId == null && !group.isDirect && balances.none { it.key == key }) continue
            val entry = people.getOrPut(key) { Entry(member.name, member.email, mutableListOf(), null) }
            entry.groupIds += group.id
            if (group.isDirect) entry.direct = group.id
            if (entry.email == null) entry.email = member.email
        }
    }
    val byKey = balances.associateBy { it.key }
    return people.map { (key, entry) ->
        val balance = byKey[key]
        Friend(
            key = key,
            name = entry.name,
            email = entry.email,
            amounts = balance?.amounts.orEmpty(),
            byGroup = balance?.byGroup.orEmpty(),
            directGroupId = entry.direct,
            groupIds = entry.groupIds,
        )
    }.sortedWith(
        compareByDescending<Friend> { friend ->
            friend.amounts.values.sumOf { kotlin.math.abs(it) }
        }.thenBy { it.name.lowercase() },
    )
}
