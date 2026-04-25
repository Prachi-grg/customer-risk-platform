package com.riskengine.kafka.consumer;

import com.riskengine.kafka.model.TransactionEvent;
import com.riskengine.service.CustomerLifecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class TransactionEventConsumer {

    private final CustomerLifecycleService customerLifecycleService;

    @KafkaListener(
        topics = "${kafka.topics.transaction-events}",
        groupId = "${spring.kafka.consumer.group-id}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void consume(@Payload TransactionEvent event, Acknowledgment ack) {
        MDC.put("eventId", event.getEventId());
        MDC.put("customerId", event.getCustomerId());

        try {
            log.info("Processing transaction event eventId={} customerId={} eventType={}",
                event.getEventId(), event.getCustomerId(), event.getEventType());

            UUID customerId = UUID.fromString(event.getCustomerId());
            Map<String, Object> payload = buildPayload(event);

            customerLifecycleService.submitEvent(
                customerId,
                event.getEventId(),
                event.getEventType(),
                payload
            );

            ack.acknowledge();
            log.info("Transaction event acknowledged eventId={}", event.getEventId());

        } catch (com.riskengine.api.exception.DuplicateEventException e) {
            log.info("Duplicate event skipped eventId={}", event.getEventId());
            ack.acknowledge();
        } catch (com.riskengine.api.exception.CustomerNotFoundException e) {
            log.warn("Customer not found for transaction event eventId={} customerId={}",
                event.getEventId(), event.getCustomerId());
            ack.acknowledge();
        } catch (Exception e) {
            log.error("Failed to process transaction event eventId={}", event.getEventId(), e);
            // Do NOT acknowledge — allow retry via error handler
        } finally {
            MDC.remove("eventId");
            MDC.remove("customerId");
        }
    }

    private Map<String, Object> buildPayload(TransactionEvent event) {
        Map<String, Object> payload = new HashMap<>();
        if (event.getAmount() != null) payload.put("amount", event.getAmount());
        if (event.getCountryCode() != null) payload.put("countryCode", event.getCountryCode());
        if (event.getCurrency() != null) payload.put("currency", event.getCurrency());
        if (event.getTimestamp() != null) payload.put("timestamp", event.getTimestamp().toString());
        return payload;
    }
}
