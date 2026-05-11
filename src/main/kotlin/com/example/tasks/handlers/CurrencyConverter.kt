package com.example.tasks.handlers

import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.math.RoundingMode

@Component
class CurrencyConverter : TaskHandler {
    override val type = "convert_currency"

    // Static rates against USD — keeps the demo offline-runnable. A real handler would call an
    // FX provider (cached) and would need timeout, retry, and a circuit breaker (Resilience4j).
    // BigDecimal everywhere — never use `Double` for money: 0.1 + 0.2 != 0.3 in IEEE-754.
    private val ratesToUsd = mapOf(
        "USD" to BigDecimal("1.0000"),
        "EUR" to BigDecimal("1.0850"),
        "GBP" to BigDecimal("1.2700"),
        "JPY" to BigDecimal("0.0064")
    )

    override fun handle(payload: Map<String, Any>): Any {
        val amount = BigDecimal(payload["amount"].toString())
        val from = (payload["fromCurrency"] as String).uppercase()
        val to = (payload["toCurrency"] as String).uppercase()
        val fromRate = ratesToUsd[from] ?: error("Unsupported currency: $from")
        val toRate = ratesToUsd[to] ?: error("Unsupported currency: $to")
        val converted = amount.multiply(fromRate).divide(toRate, 4, RoundingMode.HALF_UP)
        return mapOf(
            "amount" to amount,
            "fromCurrency" to from,
            "toCurrency" to to,
            "convertedAmount" to converted
        )
    }
}
