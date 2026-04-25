package com.riskengine.repository;

import com.riskengine.domain.RiskRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RiskRuleRepository extends JpaRepository<RiskRule, UUID> {
    List<RiskRule> findByEnabledTrue();
}
