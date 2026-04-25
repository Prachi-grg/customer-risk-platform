package com.riskengine.api.dto;

import com.riskengine.domain.RiskEvent;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RiskEventResponse(
    UUID id,
    String eventId,
    UUID customerId,
    String eventType,
    Map<String, Object> payload,
    boolean processed,
    Instant timestamp
) {
    public static RiskEventResponse from(RiskEvent event) {
        return new RiskEventResponse(
            event.getId(),
            event.getEventId(),
            event.getCustomerId(),
            event.getEventType(),
            event.getPayload(),
            event.isProcessed(),
            event.getTimestamp()
        );
    }
}
