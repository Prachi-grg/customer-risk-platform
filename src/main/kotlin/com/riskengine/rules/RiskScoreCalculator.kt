package com.riskengine.rules

import org.slf4j.LoggerFactory
import java.math.BigDecimal

data class ScoreResult(
    val score: Int,
    val evaluations: List<RuleEvaluation>
)

class RiskScoreCalculator(private val evaluators: List<RuleEvaluator>) {

    private val log = LoggerFactory.getLogger(RiskScoreCalculator::class.java)

    fun calculate(context: RiskEventContext): ScoreResult {
        val evaluations = evaluators.map { evaluate ->
            runCatching { evaluate(context) }.getOrElse { ex ->
                log.warn("Rule evaluation failed for customer=${context.customerId}", ex)
                RuleEvaluation(
                    ruleName = "unknown",
                    matched = false,
                    scoreContribution = 0,
                    reason = "Evaluation error: ${ex.message}"
                )
            }
        }

        val rawScore = evaluations.sumOf { it.scoreContribution }
        val clampedScore = rawScore.coerceIn(0, 100)

        log.debug(
            "Risk score calculated customerId={} score={} matchedRules={}",
            context.customerId,
            clampedScore,
            evaluations.filter { it.matched }.map { it.ruleName }
        )

        return ScoreResult(score = clampedScore, evaluations = evaluations)
    }
}
