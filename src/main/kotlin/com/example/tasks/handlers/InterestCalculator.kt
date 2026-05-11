package com.example.tasks.handlers

import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.math.RoundingMode

@Component
class InterestCalculator : TaskHandler {
    override val type = "calculate_interest"

    override fun handle(payload: Map<String, Any>): Any {
        // `BigDecimal(string)` (not `BigDecimal(double)`) to avoid binary-float rounding artifacts
        // such as 0.015 → 0.01499999... — critical for any monetary calculation.
        val principal = BigDecimal(payload["principal"].toString())
        val annualRate = BigDecimal(payload["annualRate"].toString())
        val days = BigDecimal(payload["days"].toString())
        val daysInYear = BigDecimal("365")
        val interest = principal.multiply(annualRate)
            .multiply(days)
            .divide(daysInYear, 4, RoundingMode.HALF_UP)
        val total = principal.add(interest).setScale(4, RoundingMode.HALF_UP)
        return mapOf(
            "principal" to principal,
            "annualRate" to annualRate,
            "days" to days.toInt(),
            "interest" to interest,
            "total" to total
        )
    }
}
