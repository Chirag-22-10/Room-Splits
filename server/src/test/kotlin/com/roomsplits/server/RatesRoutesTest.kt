package com.roomsplits.server

import com.roomsplits.server.rates.RateProvider
import com.roomsplits.shared.money.ExchangeRates
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class RatesRoutesTest {
    private val clock = TestClock(Clock.System.now() - 5.minutes)
    private var available = true
    private val asked = mutableListOf<String>()
    private val provider = RateProvider { base ->
        asked += base
        if (available) mapOf("USD" to 0.012, "EUR" to 0.011, "XYZ" to 9.0, base to 1.0) else null
    }

    @Test
    fun ratesAreCachedAndRefreshedAfterTwelveHours() = serverTest(clock = clock, rateProvider = provider) { client ->
        val asha = client.signup()
        val rates = client.get("/rates?base=inr") { auth(asha) }.body<ExchangeRates>()
        assertEquals("INR", rates.base)
        assertEquals(mapOf("USD" to 0.012, "EUR" to 0.011), rates.rates, "Only other supported currencies")

        client.get("/rates?base=INR") { auth(asha) }
        assertEquals(listOf("INR"), asked, "Served from the cache")

        clock.advance(13.hours)
        client.get("/rates?base=INR") { auth(asha) }
        assertEquals(listOf("INR", "INR"), asked)
    }

    @Test
    fun theLastGoodRatesAreUsedWhenTheSourceIsDown() = serverTest(clock = clock, rateProvider = provider) { client ->
        val asha = client.signup()
        val fresh = client.get("/rates?base=INR") { auth(asha) }.body<ExchangeRates>()
        available = false
        clock.advance(13.hours)
        assertEquals(fresh, client.get("/rates?base=INR") { auth(asha) }.body<ExchangeRates>())
        assertEquals(
            HttpStatusCode.ServiceUnavailable,
            client.get("/rates?base=USD") {
                auth(asha)
            }.status,
            "Nothing cached for USD",
        )
    }

    @Test
    fun onlySupportedCurrenciesAndSignedInUsers() = serverTest(clock = clock, rateProvider = provider) { client ->
        val asha = client.signup()
        assertEquals(HttpStatusCode.UnprocessableEntity, client.get("/rates?base=XYZ") { auth(asha) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/rates?base=INR").status)
    }
}
