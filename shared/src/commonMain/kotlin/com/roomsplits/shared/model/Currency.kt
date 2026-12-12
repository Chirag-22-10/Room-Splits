package com.roomsplits.shared.model

/** ISO-4217 currency with how many minor units (decimal places) amounts use. */
data class CurrencyInfo(val code: String, val symbol: String, val name: String, val decimals: Int = 2)

object Currencies {
    val all: List<CurrencyInfo> = listOf(
        CurrencyInfo("INR", "₹", "Indian rupee"),
        CurrencyInfo("USD", "$", "US dollar"),
        CurrencyInfo("EUR", "€", "Euro"),
        CurrencyInfo("GBP", "£", "British pound"),
        CurrencyInfo("AED", "AED", "UAE dirham"),
        CurrencyInfo("AUD", "A$", "Australian dollar"),
        CurrencyInfo("CAD", "C$", "Canadian dollar"),
        CurrencyInfo("SGD", "S$", "Singapore dollar"),
        CurrencyInfo("JPY", "¥", "Japanese yen", decimals = 0),
        CurrencyInfo("CNY", "CN¥", "Chinese yuan"),
        CurrencyInfo("CHF", "CHF", "Swiss franc"),
        CurrencyInfo("NZD", "NZ$", "New Zealand dollar"),
        CurrencyInfo("HKD", "HK$", "Hong Kong dollar"),
        CurrencyInfo("SAR", "SAR", "Saudi riyal"),
        CurrencyInfo("THB", "฿", "Thai baht"),
        CurrencyInfo("MYR", "RM", "Malaysian ringgit"),
        CurrencyInfo("IDR", "Rp", "Indonesian rupiah", decimals = 0),
        CurrencyInfo("KRW", "₩", "South Korean won", decimals = 0),
        CurrencyInfo("ZAR", "R", "South African rand"),
        CurrencyInfo("BRL", "R$", "Brazilian real"),
        CurrencyInfo("MXN", "MX$", "Mexican peso"),
        CurrencyInfo("NPR", "Rs", "Nepalese rupee"),
        CurrencyInfo("LKR", "Rs", "Sri Lankan rupee"),
        CurrencyInfo("BDT", "Tk", "Bangladeshi taka"),
        CurrencyInfo("PKR", "Rs", "Pakistani rupee"),
    )

    private val byCode = all.associateBy { it.code }

    fun find(code: String): CurrencyInfo? = byCode[code.uppercase()]

    fun isSupported(code: String): Boolean = find(code) != null
}
