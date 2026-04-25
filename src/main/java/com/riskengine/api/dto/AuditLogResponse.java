package com.riskengine.api.dto;

import com.riskengine.domain.AuditLog;
import com.riskengine.domain.CustomerStatus;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(
    UUID id,
    UUID customerId,
    CustomerStatus fromStatus,
    CustomerStatus toStatus,
    String triggeredBy,
    Integer riskScoreAtTransition,
    Instant timestamp
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
            log.getId(),
            log.getCustomerId(),
            log.getFromStatus(),
            log.getToStatus(),
            log.getTriggeredBy(),
            log.getRiskScoreAtTransition(),
            log.getTimestamp()
        );
    }
}
