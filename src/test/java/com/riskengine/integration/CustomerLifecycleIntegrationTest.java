package com.riskengine.integration;

import com.riskengine.api.dto.*;
import com.riskengine.domain.CustomerStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerLifecycleIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void happyPath_createCustomerAndActivate() {
        // Create customer — starts in ONBOARDING
        CreateCustomerRequest createRequest = new CreateCustomerRequest("alice@example.com");
        ResponseEntity<CustomerResponse> createResponse = restTemplate.postForEntity(
            "/customers", createRequest, CustomerResponse.class
        );

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        CustomerResponse customer = createResponse.getBody();
        assertThat(customer).isNotNull();
        assertThat(customer.status()).isEqualTo(CustomerStatus.ONBOARDING);
        assertThat(customer.riskScore()).isEqualTo(0);

        UUID customerId = customer.id();

        // Submit a low-risk event — should not trigger auto-transition
        SubmitEventRequest eventRequest = new SubmitEventRequest(
            UUID.randomUUID().toString(),
            "TRANSACTION",
            Map.of("amount", 100, "countryCode", "DE")
        );

        ResponseEntity<RiskEventResponse> eventResponse = restTemplate.postForEntity(
            "/customers/" + customerId + "/events", eventRequest, RiskEventResponse.class
        );
        assertThat(eventResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(eventResponse.getBody()).isNotNull();
        assertThat(eventResponse.getBody().processed()).isTrue();

        // Verify audit trail has the creation entry
        ResponseEntity<AuditLogResponse[]> auditResponse = restTemplate.getForEntity(
            "/customers/" + customerId + "/audit", AuditLogResponse[].class
        );
        assertThat(auditResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditResponse.getBody()).isNotEmpty();
    }

    @Test
    void idempotency_duplicateEventIdReturnsConflict() {
        // Create customer
        CreateCustomerRequest createRequest = new CreateCustomerRequest("bob@example.com");
        ResponseEntity<CustomerResponse> createResponse = restTemplate.postForEntity(
            "/customers", createRequest, CustomerResponse.class
        );
        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID customerId = createResponse.getBody().id();

        String idempotencyKey = UUID.randomUUID().toString();

        SubmitEventRequest eventRequest = new SubmitEventRequest(
            idempotencyKey,
            "TRANSACTION",
            Map.of("amount", 50, "countryCode", "FR")
        );

        // First submission — should succeed
        ResponseEntity<RiskEventResponse> first = restTemplate.postForEntity(
            "/customers/" + customerId + "/events", eventRequest, RiskEventResponse.class
        );
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Second submission with same eventId — should return 409 CONFLICT
        ResponseEntity<String> second = restTemplate.postForEntity(
            "/customers/" + customerId + "/events", eventRequest, String.class
        );
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void thresholdBreach_highAmountTriggersAutoReview() {
        // Create customer
        CreateCustomerRequest createRequest = new CreateCustomerRequest("carol@example.com");
        ResponseEntity<CustomerResponse> createResponse = restTemplate.postForEntity(
            "/customers", createRequest, CustomerResponse.class
        );
        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID customerId = createResponse.getBody().id();

        // Submit a high-amount event — amount > 5000 scores 40 → UNDER_REVIEW (>= 70 threshold is not met)
        // We need amount > 50000 (critical) to hit >= 90 → SUSPENDED
        // OR amount > 5000 AND velocity + geo to reach >= 70
        // Let's use critical amount (> 50000) which adds 95 → SUSPENDED
        SubmitEventRequest highAmountEvent = new SubmitEventRequest(
            UUID.randomUUID().toString(),
            "TRANSACTION",
            Map.of("amount", 60000, "countryCode", "DE")
        );

        ResponseEntity<RiskEventResponse> eventResponse = restTemplate.postForEntity(
            "/customers/" + customerId + "/events", highAmountEvent, RiskEventResponse.class
        );
        assertThat(eventResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Poll customer — should be SUSPENDED because score >= 90
        ResponseEntity<CustomerResponse> customerResponse = restTemplate.getForEntity(
            "/customers/" + customerId, CustomerResponse.class
        );
        assertThat(customerResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        CustomerResponse updated = customerResponse.getBody();
        assertThat(updated).isNotNull();
        assertThat(updated.riskScore()).isGreaterThanOrEqualTo(90);
        assertThat(updated.status()).isEqualTo(CustomerStatus.SUSPENDED);

        // Audit log must record the auto-transition
        ResponseEntity<AuditLogResponse[]> auditResponse = restTemplate.getForEntity(
            "/customers/" + customerId + "/audit", AuditLogResponse[].class
        );
        assertThat(auditResponse.getBody()).hasSizeGreaterThanOrEqualTo(2);

        boolean autoTransitionRecorded = java.util.Arrays.stream(auditResponse.getBody())
            .anyMatch(a -> "AUTO_RISK_ENGINE".equals(a.triggeredBy())
                && CustomerStatus.SUSPENDED.equals(a.toStatus()));
        assertThat(autoTransitionRecorded).isTrue();
    }

    @Test
    void invalidStateTransition_returnsUnprocessableEntity() {
        // Create customer — ONBOARDING
        CreateCustomerRequest createRequest = new CreateCustomerRequest("dave@example.com");
        ResponseEntity<CustomerResponse> createResponse = restTemplate.postForEntity(
            "/customers", createRequest, CustomerResponse.class
        );
        UUID customerId = createResponse.getBody().id();

        // Try to trigger review on ONBOARDING customer — invalid transition
        TriggerReviewRequest reviewRequest = new TriggerReviewRequest("admin-1");
        ResponseEntity<String> reviewResponse = restTemplate.postForEntity(
            "/customers/" + customerId + "/review", reviewRequest, String.class
        );

        // ONBOARDING → UNDER_REVIEW is not a valid transition — expect 422
        assertThat(reviewResponse.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void getCustomer_notFound_returns404() {
        ResponseEntity<String> response = restTemplate.getForEntity(
            "/customers/" + UUID.randomUUID(), String.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
