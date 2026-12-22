package org.sla.ecommerce.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.kafka.OrderConfirmation;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxRelayScheduler {

    private static final int MAX_ATTEMPTS = 5;

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPendingEvents() {
        for (OutboxEvent event : repository.lockPendingBatch()) {
            try {
                OrderConfirmation confirmation = objectMapper.readValue(event.getPayload(), OrderConfirmation.class);
                kafkaTemplate.send(event.getTopic(), event.getAggregateId(), confirmation)
                        .get(10, TimeUnit.SECONDS);
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(LocalDateTime.now());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                recordFailure(event, ex);
                return;
            } catch (Exception ex) {
                recordFailure(event, ex);
            }
        }
    }

    private void recordFailure(OutboxEvent event, Exception ex) {
        int attempts = event.getRetryCount() + 1;
        event.setRetryCount(attempts);
        if (attempts >= MAX_ATTEMPTS) {
            event.setStatus(OutboxStatus.FAILED);
            log.error("Outbox event {} failed after {} attempts", event.getId(), attempts, ex);
        } else {
            log.warn("Outbox event {} publish attempt {} failed", event.getId(), attempts, ex);
        }
    }
}
