package com.riskengine.unit;

import com.riskengine.rules.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RiskScoreCalculatorTest {

    private final List<RuleEvaluator> evaluators = DefaultRuleSet.INSTANCE.build(
        10,
        new BigDecimal("5000"),
        new BigDecimal("50000"),
        Set.of("XX", "YY")
    );

    private final RiskScoreCalculator calculator = new RiskScoreCalculator(evaluators);

    @Test
    void lowRiskContext_producesZeroScore() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("50"), "DE",
            Instant.now(), 2,
            List.of(new BigDecimal("50"))
        );

        ScoreResult result = calculator.calculate(ctx);
        assertThat(result.getScore()).isEqualTo(0);
        assertThat(result.getEvaluations()).allMatch(e -> !e.getMatched());
    }

    @Test
    void highAmountEvent_triggersAmountRule() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("10000"), "DE",
            Instant.now(), 2,
            List.of(new BigDecimal("10000"))
        );

        ScoreResult result = calculator.calculate(ctx);
        assertThat(result.getScore()).isGreaterThan(0);

        boolean highAmountMatched = result.getEvaluations().stream()
            .anyMatch(e -> e.getRuleName().equals("high-amount-threshold") && e.getMatched());
        assertThat(highAmountMatched).isTrue();
    }

    @Test
    void criticalAmountEvent_producesMaxScore() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("100000"), "DE",
            Instant.now(), 2,
            List.of(new BigDecimal("100000"))
        );

        ScoreResult result = calculator.calculate(ctx);
        assertThat(result.getScore()).isEqualTo(100);
    }

    @Test
    void velocityBreach_triggersVelocityRule() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("50"), "DE",
            Instant.now(), 15,
            List.of()
        );

        ScoreResult result = calculator.calculate(ctx);
        boolean velocityMatched = result.getEvaluations().stream()
            .anyMatch(e -> e.getRuleName().equals("velocity-check") && e.getMatched());
        assertThat(velocityMatched).isTrue();
        assertThat(result.getScore()).isGreaterThan(0);
    }

    @Test
    void flaggedCountry_triggersGeoRule() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("50"), "XX",
            Instant.now(), 2,
            List.of()
        );

        ScoreResult result = calculator.calculate(ctx);
        boolean geoMatched = result.getEvaluations().stream()
            .anyMatch(e -> e.getRuleName().equals("geo-anomaly") && e.getMatched());
        assertThat(geoMatched).isTrue();
    }

    @Test
    void scoreIsCappedAt100() {
        RiskEventContext ctx = new RiskEventContext(
            "customer-1", "TRANSACTION",
            new BigDecimal("100000"), "XX",
            Instant.now(), 50,
            List.of()
        );

        ScoreResult result = calculator.calculate(ctx);
        assertThat(result.getScore()).isLessThanOrEqualTo(100);
    }
}
