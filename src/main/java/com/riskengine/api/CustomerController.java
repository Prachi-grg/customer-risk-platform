package com.riskengine.api;

import com.riskengine.api.dto.*;
import com.riskengine.domain.Customer;
import com.riskengine.service.CustomerLifecycleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Customers", description = "Customer lifecycle and risk management")
public class CustomerController {

    private final CustomerLifecycleService customerLifecycleService;

    @PostMapping
    @Operation(summary = "Create a new customer", description = "Creates a customer and starts ONBOARDING flow")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Customer created"),
        @ApiResponse(responseCode = "400", description = "Invalid request body"),
        @ApiResponse(responseCode = "409", description = "Email already exists")
    })
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CreateCustomerRequest request) {
        Customer customer = customerLifecycleService.createCustomer(request.email());
        return ResponseEntity.status(HttpStatus.CREATED).body(CustomerResponse.from(customer));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get customer by ID")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Customer found"),
        @ApiResponse(responseCode = "404", description = "Customer not found")
    })
    public ResponseEntity<CustomerResponse> getCustomer(
        @Parameter(description = "Customer UUID") @PathVariable UUID id
    ) {
        MDC.put("customerId", id.toString());
        try {
            Customer customer = customerLifecycleService.getCustomer(id);
            return ResponseEntity.ok(CustomerResponse.from(customer));
        } finally {
            MDC.remove("customerId");
        }
    }

    @PostMapping("/{id}/events")
    @Operation(
        summary = "Submit a risk event",
        description = "Idempotent: re-submitting the same eventId returns 409"
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Event submitted and processed"),
        @ApiResponse(responseCode = "404", description = "Customer not found"),
        @ApiResponse(responseCode = "409", description = "Duplicate event")
    })
    public ResponseEntity<RiskEventResponse> submitEvent(
        @PathVariable UUID id,
        @Valid @RequestBody SubmitEventRequest request
    ) {
        MDC.put("customerId", id.toString());
        MDC.put("eventId", request.eventId());
        try {
            var event = customerLifecycleService.submitEvent(
                id,
                request.eventId(),
                request.eventType(),
                request.payload()
            );
            return ResponseEntity.status(HttpStatus.CREATED).body(RiskEventResponse.from(event));
        } finally {
            MDC.remove("customerId");
            MDC.remove("eventId");
        }
    }

    @GetMapping("/{id}/audit")
    @Operation(summary = "Get full state transition audit history")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Audit history retrieved"),
        @ApiResponse(responseCode = "404", description = "Customer not found")
    })
    public ResponseEntity<List<AuditLogResponse>> getAuditHistory(@PathVariable UUID id) {
        MDC.put("customerId", id.toString());
        try {
            List<AuditLogResponse> history = customerLifecycleService.getAuditHistory(id)
                .stream()
                .map(AuditLogResponse::from)
                .toList();
            return ResponseEntity.ok(history);
        } finally {
            MDC.remove("customerId");
        }
    }

    @PostMapping("/{id}/review")
    @Operation(summary = "Manually trigger UNDER_REVIEW for a customer (admin only)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review triggered"),
        @ApiResponse(responseCode = "404", description = "Customer not found"),
        @ApiResponse(responseCode = "422", description = "Invalid state transition")
    })
    public ResponseEntity<CustomerResponse> triggerReview(
        @PathVariable UUID id,
        @Valid @RequestBody TriggerReviewRequest request
    ) {
        MDC.put("customerId", id.toString());
        try {
            Customer customer = customerLifecycleService.triggerManualReview(id, request.adminId());
            return ResponseEntity.ok(CustomerResponse.from(customer));
        } finally {
            MDC.remove("customerId");
        }
    }
}
