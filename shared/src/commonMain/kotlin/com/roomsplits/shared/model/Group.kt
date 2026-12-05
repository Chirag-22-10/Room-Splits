package com.roomsplits.shared.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class GroupType(val label: String) {
    HOME("Home"),
    TRIP("Trip"),
    COUPLE("Couple"),
    OTHER("Other"),

    /** A two-person "group" for splitting with one friend outside any group. Shown under Friends, not Groups. */
    DIRECT("Friend"),
    ;

    companion object {
        /** The types people can choose when creating a group. */
        val selectable: List<GroupType> = listOf(HOME, TRIP, COUPLE, OTHER)
    }
}

@Serializable
enum class MemberRole { OWNER, MEMBER }

/**
 * Someone in a group. [userId] is null for a placeholder: a person added by name who hasn't joined yet.
 * Expenses refer to members by [id], so placeholders can owe and be owed like anyone else.
 */
@Serializable
data class Member(
    val id: String,
    val userId: String?,
    val name: String,
    val email: String? = null,
    val role: MemberRole = MemberRole.MEMBER,
    val joinedAt: Instant,
) {
    val isPlaceholder: Boolean get() = userId == null
}

@Serializable
data class Group(
    val id: String,
    val name: String,
    val type: GroupType,
    /** ISO-4217 code new expenses in this group default to. */
    val currency: String,
    val simplifyDebts: Boolean = true,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val members: List<Member>,
) {
    fun memberFor(userId: String): Member? = members.firstOrNull { it.userId == userId }

    val isDirect: Boolean get() = type == GroupType.DIRECT

    /** What to call the group: the friend's name for a 1:1 group, otherwise its name. */
    fun titleFor(userId: String?): String = userId?.let(::otherMember)?.name ?: name

    /** For a 1:1 group: the other person, from [userId]'s side. */
    fun otherMember(userId: String): Member? = if (isDirect) members.firstOrNull { it.userId != userId } else null
}
