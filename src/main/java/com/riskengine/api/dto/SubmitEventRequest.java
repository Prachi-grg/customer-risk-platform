package com.riskengine.api.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public record SubmitEventRequest(
    @NotBlank(message = "eventId is required for idempotency")
    String eventId,

    @NotBlank(message = "eventType is required")
    String eventType,

    Map<String, Object> payload
) {}
