package com.roomsplits.app.ui.screens.activity

import com.roomsplits.shared.model.Activity
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat

/** One sentence for an activity, from the reader's point of view: "You added…", "Rahul paid Asha…". */
fun Activity.sentence(myUserId: String?): String {
    val actor = if (actorUserId == myUserId) "You" else actorName
    val what = details.description?.let { "“$it”" } ?: "an expense"
    val member = details.memberName ?: "someone"
    val other = details.otherMemberName ?: "someone"
    return when (type) {
        ActivityType.EXPENSE_ADDED -> "$actor added $what in $groupName"
        ActivityType.EXPENSE_UPDATED -> "$actor updated $what in $groupName"
        ActivityType.EXPENSE_DELETED -> "$actor deleted $what from $groupName"
        ActivityType.EXPENSE_RESTORED -> "$actor restored $what in $groupName"
        ActivityType.PAYMENT_ADDED -> "$member paid $other in $groupName"
        ActivityType.PAYMENT_DELETED -> "$actor deleted a payment from $member to $other in $groupName"
        ActivityType.GROUP_CREATED -> "$actor created $groupName"
        ActivityType.GROUP_UPDATED -> "$actor updated the settings of $groupName"
        ActivityType.MEMBER_ADDED -> "$actor added $member to $groupName"
        ActivityType.MEMBER_REMOVED -> "$actor removed $member from $groupName"
        ActivityType.MEMBER_JOINED -> "$actor joined $groupName"
        ActivityType.MEMBER_LEFT -> "$actor left $groupName"
    }
}

/** The amount involved, if any: "₹600.00". */
fun Activity.amountText(): String? {
    val amount = details.amount ?: return null
    val currency = details.currency ?: return null
    return MoneyFormat.display(Money(amount, currency))
}

/** Whether tapping should open the expense itself (it still exists) rather than the group. */
val Activity.opensExpense: Boolean
    get() = entityId != null &&
        type in setOf(ActivityType.EXPENSE_ADDED, ActivityType.EXPENSE_UPDATED, ActivityType.EXPENSE_RESTORED)
