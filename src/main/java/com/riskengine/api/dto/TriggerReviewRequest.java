package com.riskengine.api.dto;

import jakarta.validation.constraints.NotBlank;

public record TriggerReviewRequest(
    @NotBlank(message = "adminId is required")
    String adminId
) {}
