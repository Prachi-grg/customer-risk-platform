package com.riskengine.repository;

import com.riskengine.domain.RiskEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RiskEventRepository extends JpaRepository<RiskEvent, UUID> {

    Optional<RiskEvent> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    @Query("SELECT e FROM RiskEvent e WHERE e.customerId = :customerId AND e.timestamp >= :since ORDER BY e.timestamp DESC")
    List<RiskEvent> findByCustomerIdSince(UUID customerId, Instant since);

    List<RiskEvent> findByCustomerIdOrderByTimestampDesc(UUID customerId);
}
