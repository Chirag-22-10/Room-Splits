package com.roomsplits.shared.model

import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.ExpenseRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExpenseCategoryTest {
    @Test
    fun suggestsFromCommonWords() {
        assertEquals(ExpenseCategory.GROCERIES, CategorySuggester.suggest("Groceries at DMart"))
        assertEquals(ExpenseCategory.DINING, CategorySuggester.suggest("Friday dinner"))
        assertEquals(ExpenseCategory.TRANSPORT, CategorySuggester.suggest("Uber to airport"))
        assertEquals(ExpenseCategory.UTILITIES, CategorySuggester.suggest("Electricity bill - Nov"))
        assertEquals(ExpenseCategory.RENT, CategorySuggester.suggest("RENT"))
        assertEquals(ExpenseCategory.TRAVEL, CategorySuggester.suggest("Goa hotel"))
        assertEquals(ExpenseCategory.ENTERTAINMENT, CategorySuggester.suggest("Netflix"))
    }

    @Test
    fun matchesWholeWordsOnly() {
        // "parent" contains "rent" and "teapot" contains "tea", but neither is about rent or drinks.
        assertNull(CategorySuggester.suggest("Card for parent"))
        assertNull(CategorySuggester.suggest("teapot"))
        assertNull(CategorySuggester.suggest(""))
    }

    @Test
    fun unknownStoredNamesFallBackToGeneral() {
        assertEquals(ExpenseCategory.HEALTH, ExpenseCategory.fromName("HEALTH"))
        assertEquals(ExpenseCategory.GENERAL, ExpenseCategory.fromName("PETS"))
        assertEquals(ExpenseCategory.GENERAL, ExpenseCategory.fromName(null))
    }

    @Test
    fun requestsFromOlderAppsDefaultToGeneral() {
        val json = """{"id":"e1","description":"x","amount":100,"currency":"INR","date":"2026-12-05",""" +
            """"splitMode":"equal","payers":[],"splits":[]}"""
        assertEquals(ExpenseCategory.GENERAL, AppJson.decodeFromString(ExpenseRequest.serializer(), json).category)
        assertEquals("\"dining\"", AppJson.encodeToString(ExpenseCategory.serializer(), ExpenseCategory.DINING))
    }
}
