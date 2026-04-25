package com.riskengine.rules

import java.math.BigDecimal

object DefaultRuleSet {

    fun build(
        velocityMaxEvents: Int = 10,
        highAmountThreshold: BigDecimal = BigDecimal("5000"),
        criticalAmountThreshold: BigDecimal = BigDecimal("50000"),
        flaggedCountries: Set<String> = setOf("XX", "YY")
    ): List<RuleEvaluator> = riskRules {
        velocityRule(
            name = "velocity-check",
            maxEventsInWindow = velocityMaxEvents,
            scoreContribution = 30
        )
        amountThresholdRule(
            name = "high-amount-threshold",
            threshold = highAmountThreshold,
            scoreContribution = 40
        )
        amountThresholdRule(
            name = "critical-amount",
            threshold = criticalAmountThreshold,
            scoreContribution = 95
        )
        geoAnomalyRule(
            name = "geo-anomaly",
            flaggedCountries = flaggedCountries,
            scoreContribution = 35
        )
    }
}
