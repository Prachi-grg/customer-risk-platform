package com.riskengine.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record UpdateRuleRequest(
    @NotNull(message = "threshold is required")
    @DecimalMin(value = "0", message = "threshold must be non-negative")
    BigDecimal threshold,

    Integer windowMinutes,

    Boolean enabled
) {}
