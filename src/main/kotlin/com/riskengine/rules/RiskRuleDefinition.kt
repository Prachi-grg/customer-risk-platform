package com.riskengine.rules

import java.math.BigDecimal
import java.time.Instant

data class RiskEventContext(
    val customerId: String,
    val eventType: String,
    val amount: BigDecimal?,
    val countryCode: String?,
    val timestamp: Instant,
    val recentEventCount: Int,
    val recentTransactionAmounts: List<BigDecimal>
)

data class RuleEvaluation(
    val ruleName: String,
    val matched: Boolean,
    val scoreContribution: Int,
    val reason: String
)

typealias RuleEvaluator = (RiskEventContext) -> RuleEvaluation

class RiskRuleDsl {
    private val evaluators = mutableListOf<RuleEvaluator>()

    fun velocityRule(
        name: String,
        maxEventsInWindow: Int,
        scoreContribution: Int
    ) {
        evaluators += { ctx ->
            val matched = ctx.recentEventCount > maxEventsInWindow
            RuleEvaluation(
                ruleName = name,
                matched = matched,
                scoreContribution = if (matched) scoreContribution else 0,
                reason = if (matched)
                    "Event count ${ctx.recentEventCount} exceeds threshold $maxEventsInWindow"
                else "Velocity within acceptable range"
            )
        }
    }

    fun amountThresholdRule(
        name: String,
        threshold: BigDecimal,
        scoreContribution: Int
    ) {
        evaluators += { ctx ->
            val amount = ctx.amount ?: BigDecimal.ZERO
            val matched = amount > threshold
            RuleEvaluation(
                ruleName = name,
                matched = matched,
                scoreContribution = if (matched) scoreContribution else 0,
                reason = if (matched)
                    "Transaction amount ${amount} exceeds threshold $threshold"
                else "Amount within acceptable range"
            )
        }
    }

    fun geoAnomalyRule(
        name: String,
        flaggedCountries: Set<String>,
        scoreContribution: Int
    ) {
        evaluators += { ctx ->
            val country = ctx.countryCode?.uppercase() ?: ""
            val matched = country.isNotEmpty() && flaggedCountries.contains(country)
            RuleEvaluation(
                ruleName = name,
                matched = matched,
                scoreContribution = if (matched) scoreContribution else 0,
                reason = if (matched)
                    "Geographic anomaly detected for country $country"
                else "No geographic anomaly"
            )
        }
    }

    fun build(): List<RuleEvaluator> = evaluators.toList()
}

fun riskRules(block: RiskRuleDsl.() -> Unit): List<RuleEvaluator> =
    RiskRuleDsl().apply(block).build()
