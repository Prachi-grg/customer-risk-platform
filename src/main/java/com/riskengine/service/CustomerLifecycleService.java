package com.riskengine.service;

import com.riskengine.api.exception.CustomerNotFoundException;
import com.riskengine.api.exception.DuplicateEventException;
import com.riskengine.domain.*;
import com.riskengine.kafka.model.CustomerRiskEvent;
import com.riskengine.kafka.producer.RiskEventProducer;
import com.riskengine.repository.AuditLogRepository;
import com.riskengine.repository.CustomerRepository;
import com.riskengine.repository.RiskEventRepository;
import com.riskengine.rules.RiskEventContext;
import com.riskengine.rules.ScoreResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class CustomerLifecycleService {

    private static final String PROCESSED_EVENT_PREFIX = "processed:event:";

    private final CustomerRepository customerRepository;
    private final RiskEventRepository riskEventRepository;
    private final AuditLogRepository auditLogRepository;
    private final RiskScoringService riskScoringService;
    private final RiskEventProducer riskEventProducer;
    private final RedisTemplate<String, Object> redisTemplate;
    private final MeterRegistry meterRegistry;

    @Value("${risk.scoring.review-threshold:70}")
    private int reviewThreshold;

    @Value("${risk.scoring.suspend-threshold:90}")
    private int suspendThreshold;

    @Value("${risk.cache.processed-event-ttl-seconds:86400}")
    private long processedEventTtlSeconds;

    public CustomerLifecycleService(
        CustomerRepository customerRepository,
        RiskEventRepository riskEventRepository,
        AuditLogRepository auditLogRepository,
        RiskScoringService riskScoringService,
        RiskEventProducer riskEventProducer,
        RedisTemplate<String, Object> redisTemplate,
        MeterRegistry meterRegistry
    ) {
        this.customerRepository = customerRepository;
        this.riskEventRepository = riskEventRepository;
        this.auditLogRepository = auditLogRepository;
        this.riskScoringService = riskScoringService;
        this.riskEventProducer = riskEventProducer;
        this.redisTemplate = redisTemplate;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public Customer createCustomer(String email) {
        Customer customer = Customer.builder()
            .email(email)
            .status(CustomerStatus.ONBOARDING)
            .riskScore(0)
            .build();
        customer = customerRepository.save(customer);

        recordAuditLog(customer.getId(), null, CustomerStatus.ONBOARDING, "SYSTEM", 0);
        log.info("Customer created customerId={} email={}", customer.getId(), email);
        return customer;
    }

    public Customer getCustomer(UUID customerId) {
        return customerRepository.findById(customerId)
            .orElseThrow(() -> new CustomerNotFoundException(customerId));
    }

    @Transactional
    public Customer transitionStatus(UUID customerId, CustomerStatus targetStatus, String triggeredBy) {
        Customer customer = customerRepository.findById(customerId)
            .orElseThrow(() -> new CustomerNotFoundException(customerId));

        CustomerStatus previousStatus = customer.getStatus();
        CustomerStateMachine.validateTransition(previousStatus, targetStatus);

        customer.setStatus(targetStatus);
        customer = customerRepository.save(customer);

        recordAuditLog(customerId, previousStatus, targetStatus, triggeredBy, customer.getRiskScore());
        publishStateTransitionEvent(customer, previousStatus, triggeredBy);

        Counter.builder("state_transitions_total")
            .tag("from", previousStatus.name())
            .tag("to", targetStatus.name())
            .register(meterRegistry)
            .increment();

        log.info("Customer status transition customerId={} from={} to={} triggeredBy={}",
            customerId, previousStatus, targetStatus, triggeredBy);

        return customer;
    }

    @Transactional
    public RiskEvent submitEvent(UUID customerId, String eventId, String eventType,
                                  Map<String, Object> payload) {
        if (!customerRepository.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }

        if (isEventAlreadyProcessed(eventId)) {
            throw new DuplicateEventException(eventId);
        }

        RiskEvent event = RiskEvent.builder()
            .eventId(eventId)
            .customerId(customerId)
            .eventType(eventType)
            .payload(payload)
            .processed(false)
            .build();
        event = riskEventRepository.save(event);

        processRiskEvent(customerId, event, payload);

        markEventProcessed(eventId);
        return event;
    }

    @Transactional
    public void processRiskEvent(UUID customerId, RiskEvent event, Map<String, Object> payload) {
        try {
            MDC.put("customerId", customerId.toString());
            MDC.put("eventId", event.getEventId());

            BigDecimal amount = extractAmount(payload);
            String countryCode = extractString(payload, "countryCode");

            RiskEventContext context = riskScoringService.buildContext(
                customerId, event.getEventType(), amount, countryCode
            );
            ScoreResult scoreResult = riskScoringService.calculateScore(customerId, context);

            Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(customerId));

            customer.setRiskScore(scoreResult.getScore());
            customerRepository.save(customer);

            triggerAutomaticTransitionIfNeeded(customer, scoreResult.getScore());

            event.setProcessed(true);
            riskEventRepository.save(event);

            log.info("Risk event processed customerId={} eventId={} score={}",
                customerId, event.getEventId(), scoreResult.getScore());
        } finally {
            MDC.remove("customerId");
            MDC.remove("eventId");
        }
    }

    public List<AuditLog> getAuditHistory(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }
        return auditLogRepository.findByCustomerIdOrderByTimestampDesc(customerId);
    }

    @Transactional
    public Customer triggerManualReview(UUID customerId, String adminId) {
        Customer customer = customerRepository.findById(customerId)
            .orElseThrow(() -> new CustomerNotFoundException(customerId));

        CustomerStateMachine.validateTransition(customer.getStatus(), CustomerStatus.UNDER_REVIEW);
        return transitionStatus(customerId, CustomerStatus.UNDER_REVIEW, "ADMIN:" + adminId);
    }

    private void triggerAutomaticTransitionIfNeeded(Customer customer, int newScore) {
        CustomerStatus current = customer.getStatus();

        if (newScore >= suspendThreshold && CustomerStateMachine.canTransition(current, CustomerStatus.SUSPENDED)) {
            transitionStatus(customer.getId(), CustomerStatus.SUSPENDED, "AUTO_RISK_ENGINE");
        } else if (newScore >= reviewThreshold && CustomerStateMachine.canTransition(current, CustomerStatus.UNDER_REVIEW)) {
            transitionStatus(customer.getId(), CustomerStatus.UNDER_REVIEW, "AUTO_RISK_ENGINE");
        }
    }

    private boolean isEventAlreadyProcessed(String eventId) {
        String cacheKey = PROCESSED_EVENT_PREFIX + eventId;
        Boolean exists = redisTemplate.hasKey(cacheKey);
        if (Boolean.TRUE.equals(exists)) return true;
        return riskEventRepository.existsByEventId(eventId);
    }

    private void markEventProcessed(String eventId) {
        String cacheKey = PROCESSED_EVENT_PREFIX + eventId;
        redisTemplate.opsForValue().set(cacheKey, "1", Duration.ofSeconds(processedEventTtlSeconds));
    }

    private void recordAuditLog(UUID customerId, CustomerStatus from, CustomerStatus to,
                                  String triggeredBy, int riskScore) {
        AuditLog entry = AuditLog.builder()
            .customerId(customerId)
            .fromStatus(from)
            .toStatus(to)
            .triggeredBy(triggeredBy)
            .riskScoreAtTransition(riskScore)
            .build();
        auditLogRepository.save(entry);
    }

    private void publishStateTransitionEvent(Customer customer, CustomerStatus previousStatus, String triggeredBy) {
        CustomerRiskEvent event = CustomerRiskEvent.builder()
            .customerId(customer.getId().toString())
            .fromStatus(previousStatus)
            .toStatus(customer.getStatus())
            .riskScore(customer.getRiskScore())
            .triggeredBy(triggeredBy)
            .timestamp(Instant.now())
            .build();
        riskEventProducer.publishRiskEvent(customer.getId().toString(), event);
    }

    @SuppressWarnings("unchecked")
    private BigDecimal extractAmount(Map<String, Object> payload) {
        if (payload == null) return null;
        Object amountObj = payload.get("amount");
        if (amountObj instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return null;
    }

    private String extractString(Map<String, Object> payload, String key) {
        if (payload == null) return null;
        Object val = payload.get(key);
        return val instanceof String s ? s : null;
    }
}
