package com.riskengine.kafka.producer;

import com.riskengine.kafka.model.CustomerRiskEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
@RequiredArgsConstructor
@Slf4j
public class RiskEventProducer {

    private final KafkaTemplate<String, CustomerRiskEvent> kafkaTemplate;

    @Value("${kafka.topics.customer-risk-events}")
    private String topic;

    public void publishRiskEvent(String key, CustomerRiskEvent event) {
        CompletableFuture<SendResult<String, CustomerRiskEvent>> future =
            kafkaTemplate.send(topic, key, event);

        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Failed to publish risk event customerId={} topic={}", key, topic, ex);
            } else {
                log.debug("Risk event published customerId={} offset={}",
                    key, result.getRecordMetadata().offset());
            }
        });
    }
}
