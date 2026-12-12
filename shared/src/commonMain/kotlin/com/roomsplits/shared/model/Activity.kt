package com.roomsplits.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class ActivityType {
    @SerialName("expense_added")
    EXPENSE_ADDED,

    @SerialName("expense_updated")
    EXPENSE_UPDATED,

    @SerialName("expense_deleted")
    EXPENSE_DELETED,

    @SerialName("expense_restored")
    EXPENSE_RESTORED,

    @SerialName("payment_added")
    PAYMENT_ADDED,

    @SerialName("payment_deleted")
    PAYMENT_DELETED,

    @SerialName("group_created")
    GROUP_CREATED,

    @SerialName("group_updated")
    GROUP_UPDATED,

    @SerialName("member_added")
    MEMBER_ADDED,

    @SerialName("member_removed")
    MEMBER_REMOVED,

    @SerialName("member_joined")
    MEMBER_JOINED,

    @SerialName("member_left")
    MEMBER_LEFT,
}

/**
 * What the activity was about, captured when it happened (names and amounts may change later).
 * For payments, [memberName] paid [otherMemberName]; for member changes, [memberName] is who changed.
 */
@Serializable
data class ActivityDetails(
    val description: String? = null,
    val amount: Long? = null,
    val currency: String? = null,
    val memberName: String? = null,
    val otherMemberName: String? = null,
)

/**
 * One entry in the feed. The app words it from the reader's point of view ("You added…" vs "Rahul added…"),
 * so only structured details are stored.
 */
@Serializable
data class Activity(
    val id: String,
    val groupId: String,
    val groupName: String,
    val actorUserId: String,
    val actorName: String,
    val type: ActivityType,
    /** The expense, payment or member it's about, if any. */
    val entityId: String? = null,
    val details: ActivityDetails = ActivityDetails(),
    val createdAt: Instant,
)

/** A page of the feed, newest first. Pass [nextCursor] back as `before` for the next page; null means the end. */
@Serializable
data class ActivityPage(val items: List<Activity>, val nextCursor: String? = null)
