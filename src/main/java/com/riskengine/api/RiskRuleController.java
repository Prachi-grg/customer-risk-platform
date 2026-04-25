package com.riskengine.api;

import com.riskengine.api.dto.UpdateRuleRequest;
import com.riskengine.domain.RiskRule;
import com.riskengine.repository.RiskRuleRepository;
import com.riskengine.service.RiskScoringService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/rules")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Risk Rules", description = "Manage configurable risk evaluation rules")
public class RiskRuleController {

    private final RiskRuleRepository riskRuleRepository;
    private final RiskScoringService riskScoringService;

    @GetMapping
    @Operation(summary = "List all risk rules")
    public ResponseEntity<List<RiskRule>> listRules() {
        return ResponseEntity.ok(riskRuleRepository.findAll());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a risk rule configuration")
    public ResponseEntity<RiskRule> updateRule(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateRuleRequest request
    ) {
        RiskRule rule = riskRuleRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rule not found: " + id));

        rule.setThreshold(request.threshold());
        if (request.windowMinutes() != null) rule.setWindowMinutes(request.windowMinutes());
        if (request.enabled() != null) rule.setEnabled(request.enabled());
        rule.setUpdatedAt(Instant.now());

        RiskRule saved = riskRuleRepository.save(rule);
        riskScoringService.evictRulesCache();

        log.info("Risk rule updated ruleId={} name={}", id, rule.getName());
        return ResponseEntity.ok(saved);
    }
}
