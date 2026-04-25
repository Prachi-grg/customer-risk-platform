package com.riskengine.kafka.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.riskengine.domain.CustomerStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CustomerRiskEvent {
    private String customerId;
    private CustomerStatus fromStatus;
    private CustomerStatus toStatus;
    private int riskScore;
    private String triggeredBy;
    private Instant timestamp;
}
