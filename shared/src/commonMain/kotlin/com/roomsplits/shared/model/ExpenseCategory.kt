package com.roomsplits.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ExpenseCategory(val label: String) {
    @SerialName("general")
    GENERAL("General"),

    @SerialName("groceries")
    GROCERIES("Groceries"),

    @SerialName("dining")
    DINING("Food & drink"),

    @SerialName("rent")
    RENT("Rent"),

    @SerialName("utilities")
    UTILITIES("Utilities"),

    @SerialName("household")
    HOUSEHOLD("Household"),

    @SerialName("transport")
    TRANSPORT("Transport"),

    @SerialName("travel")
    TRAVEL("Travel"),

    @SerialName("entertainment")
    ENTERTAINMENT("Entertainment"),

    @SerialName("shopping")
    SHOPPING("Shopping"),

    @SerialName("health")
    HEALTH("Health"),
    ;

    companion object {
        /** Lenient lookup for stored values; unknown ones (from a newer app version) fall back to [GENERAL]. */
        fun fromName(name: String?): ExpenseCategory = entries.firstOrNull { it.name == name } ?: GENERAL
    }
}

/** Guesses a category from what people usually type. Deliberately simple: whole words, first match wins. */
object CategorySuggester {
    private val keywords: List<Pair<ExpenseCategory, Set<String>>> = listOf(
        ExpenseCategory.RENT to setOf("rent", "lease", "deposit", "maintenance", "society"),
        ExpenseCategory.UTILITIES to setOf(
            "electricity", "power", "water", "gas", "internet", "wifi", "broadband", "phone", "mobile",
            "recharge", "bill", "bills", "dth", "cylinder", "lpg",
        ),
        ExpenseCategory.GROCERIES to setOf(
            "groceries", "grocery", "vegetables", "veggies", "fruits", "milk", "dmart", "bigbasket", "blinkit",
            "zepto", "instamart", "supermarket", "kirana", "eggs", "bread",
        ),
        ExpenseCategory.DINING to setOf(
            "dinner", "lunch", "breakfast", "brunch", "restaurant", "cafe", "coffee", "tea", "chai", "snacks",
            "pizza", "burger", "biryani", "zomato", "swiggy", "drinks", "beer", "bar", "food", "takeaway",
        ),
        ExpenseCategory.TRANSPORT to setOf(
            "uber", "ola", "rapido", "taxi", "cab", "auto", "metro", "bus", "fuel", "petrol", "diesel",
            "parking", "toll",
        ),
        ExpenseCategory.TRAVEL to setOf(
            "flight", "flights", "train", "hotel", "airbnb", "hostel", "trip", "tickets", "visa", "booking",
        ),
        ExpenseCategory.ENTERTAINMENT to setOf(
            "movie", "movies", "netflix", "spotify", "prime", "hotstar", "concert", "game", "games", "party",
        ),
        ExpenseCategory.HOUSEHOLD to setOf(
            "cleaning", "maid", "cook", "laundry", "detergent", "furniture", "repair", "plumber", "electrician",
            "supplies",
        ),
        ExpenseCategory.SHOPPING to setOf("amazon", "flipkart", "myntra", "clothes", "shoes", "gift", "gifts"),
        ExpenseCategory.HEALTH to setOf("medicine", "medicines", "pharmacy", "doctor", "hospital", "gym", "clinic"),
    )

    fun suggest(description: String): ExpenseCategory? {
        val words = description.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
        if (words.isEmpty()) return null
        return keywords.firstOrNull { (_, set) -> words.any { it in set } }?.first
    }
}
