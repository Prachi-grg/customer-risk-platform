package com.riskengine.api.dto;

import com.riskengine.domain.Customer;
import com.riskengine.domain.CustomerStatus;

import java.time.Instant;
import java.util.UUID;

public record CustomerResponse(
    UUID id,
    String email,
    CustomerStatus status,
    int riskScore,
    Instant createdAt,
    Instant updatedAt
) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
            customer.getId(),
            customer.getEmail(),
            customer.getStatus(),
            customer.getRiskScore(),
            customer.getCreatedAt(),
            customer.getUpdatedAt()
        );
    }
}
