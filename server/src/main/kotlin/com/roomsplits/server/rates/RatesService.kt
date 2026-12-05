package com.roomsplits.server.rates

import com.roomsplits.server.plugins.ApiException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.shared.api.ApiErrorCode
import com.roomsplits.shared.model.Currencies
import com.roomsplits.shared.money.ExchangeRates
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/** Where rates come from; swapped for a fake in tests. */
fun interface RateProvider {
    /** Rates for [base], or null if the source couldn't be reached or doesn't know it. */
    suspend fun fetch(base: String): Map<String, Double>?
}

/** open.er-api.com style source: free, no key, daily updates. */
class HttpRateProvider(private val http: HttpClient, private val urlTemplate: String) : RateProvider {
    @Serializable
    private data class Response(
        val result: String,
        val rates: Map<String, Double> = emptyMap(),
        @SerialName("base_code") val base: String? = null,
    )

    override suspend fun fetch(base: String): Map<String, Double>? = runCatching {
        val response = http.get(urlTemplate.replace("{base}", base))
        if (!response.status.isSuccess()) return null
        response.body<Response>().takeIf { it.result == "success" }?.rates
    }.onFailure { log.warn("Exchange rates for {} unavailable: {}", base, it.message) }.getOrNull()

    private companion object {
        val log = LoggerFactory.getLogger(HttpRateProvider::class.java)
    }
}

/**
 * Exchange rates for the supported currencies, cached for [ttl] per base currency. If the source is down,
 * the last good copy is served (rates are only used for "≈" totals, so slightly old is fine).
 */
class RatesService(
    private val provider: RateProvider,
    private val clock: Clock,
    private val ttl: kotlin.time.Duration = 12.hours,
) {
    private val cache = mutableMapOf<String, ExchangeRates>()
    private val mutex = Mutex()

    suspend fun rates(rawBase: String): ExchangeRates {
        val base = rawBase.uppercase()
        if (!Currencies.isSupported(base)) {
            throw ValidationException("We don't support $rawBase.", mapOf("base" to "Unsupported"))
        }
        return mutex.withLock {
            val cached = cache[base]
            if (cached != null && clock.now() - cached.fetchedAt < ttl) return@withLock cached
            val fetched = provider.fetch(base)?.filterKeys { Currencies.isSupported(it) && it != base }
            if (fetched != null && fetched.isNotEmpty()) {
                ExchangeRates(base, fetched, clock.now()).also { cache[base] = it }
            } else {
                cached ?: throw ApiException(
                    HttpStatusCode.ServiceUnavailable,
                    ApiErrorCode.INTERNAL,
                    "Exchange rates aren't available right now.",
                )
            }
        }
    }
}
