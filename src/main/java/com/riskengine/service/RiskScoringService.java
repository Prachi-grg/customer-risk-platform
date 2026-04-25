package com.riskengine.service;

import com.riskengine.domain.RiskEvent;
import com.riskengine.domain.RiskRule;
import com.riskengine.repository.RiskEventRepository;
import com.riskengine.repository.RiskRuleRepository;
import com.riskengine.rules.DefaultRuleSet;
import com.riskengine.rules.RiskEventContext;
import com.riskengine.rules.RiskScoreCalculator;
import com.riskengine.rules.ScoreResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class RiskScoringService {

    private final RiskRuleRepository riskRuleRepository;
    private final RiskEventRepository riskEventRepository;
    private final Counter scoreCalculatedCounter;

    @Value("${risk.cache.rules-ttl-seconds:300}")
    private int rulesCacheTtlSeconds;

    public RiskScoringService(
        RiskRuleRepository riskRuleRepository,
        RiskEventRepository riskEventRepository,
        MeterRegistry meterRegistry
    ) {
        this.riskRuleRepository = riskRuleRepository;
        this.riskEventRepository = riskEventRepository;
        this.scoreCalculatedCounter = Counter.builder("risk_score_calculated_total")
            .description("Total number of risk scores calculated")
            .register(meterRegistry);
    }

    public ScoreResult calculateScore(UUID customerId, RiskEventContext context) {
        List<RiskRule> rules = getEnabledRules();
        RiskScoreCalculator calculator = buildCalculator(rules);
        ScoreResult result = calculator.calculate(context);
        scoreCalculatedCounter.increment();
        log.info("Risk score calculated customerId={} score={}", customerId, result.getScore());
        return result;
    }

    public RiskEventContext buildContext(UUID customerId, String eventType,
                                         BigDecimal amount, String countryCode) {
        Instant windowStart = Instant.now().minusSeconds(3600);
        List<RiskEvent> recentEvents = riskEventRepository.findByCustomerIdSince(customerId, windowStart);

        List<BigDecimal> recentAmounts = recentEvents.stream()
            .map(e -> extractAmount(e.getPayload()))
            .toList();

        return new RiskEventContext(
            customerId.toString(),
            eventType,
            amount,
            countryCode,
            Instant.now(),
            recentEvents.size(),
            recentAmounts
        );
    }

    @Cacheable(value = "risk-rules", key = "'enabled-rules'")
    public List<RiskRule> getEnabledRules() {
        return riskRuleRepository.findByEnabledTrue();
    }

    @CacheEvict(value = "risk-rules", allEntries = true)
    public void evictRulesCache() {
        log.info("Risk rules cache evicted");
    }

    private RiskScoreCalculator buildCalculator(List<RiskRule> rules) {
        BigDecimal highAmountThreshold = rules.stream()
            .filter(r -> "high-amount-threshold".equals(r.getName()))
            .map(RiskRule::getThreshold)
            .findFirst()
            .orElse(new BigDecimal("5000"));

        BigDecimal criticalAmountThreshold = rules.stream()
            .filter(r -> "critical-amount".equals(r.getName()))
            .map(RiskRule::getThreshold)
            .findFirst()
            .orElse(new BigDecimal("50000"));

        int velocityMax = rules.stream()
            .filter(r -> "velocity-check".equals(r.getName()))
            .map(r -> r.getThreshold().intValue())
            .findFirst()
            .orElse(10);

        return new RiskScoreCalculator(
            DefaultRuleSet.INSTANCE.build(velocityMax, highAmountThreshold, criticalAmountThreshold, java.util.Set.of("XX", "YY"))
        );
    }

    @SuppressWarnings("unchecked")
    private BigDecimal extractAmount(Map<String, Object> payload) {
        if (payload == null) return BigDecimal.ZERO;
        Object amountObj = payload.get("amount");
        if (amountObj instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return BigDecimal.ZERO;
    }
}
