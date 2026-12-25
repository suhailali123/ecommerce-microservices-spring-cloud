package org.sla.ecommerce.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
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
    private final KafkaTemplate<String, OrderConfirmation> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Scheduled(
            fixedDelayString = "${outbox.relay.fixed-delay-ms:2000}",
            initialDelayString = "${outbox.relay.initial-delay-ms:0}"
    )
    @Transactional
    public void publishPendingEvents() {
        for (OutboxEvent event : repository.lockPendingBatch()) {
            OrderConfirmation confirmation;
            try {
                confirmation = objectMapper.readValue(event.getPayload(), OrderConfirmation.class);
            } catch (JsonProcessingException ex) {
                event.setStatus(OutboxStatus.FAILED);
                event.setNextAttemptAt(null);
                log.error("Outbox event {} has an unreadable payload", event.getId(), ex);
                continue;
            }

            try {
                kafkaTemplate.send(event.getTopic(), event.getAggregateId(), confirmation)
                        .get(10, TimeUnit.SECONDS);
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(LocalDateTime.now());
                event.setNextAttemptAt(null);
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
        event.setNextAttemptAt(LocalDateTime.now().plusSeconds(
                Math.min(1L << Math.min(attempts - 1, 8), 300)
        ));
        if (attempts >= MAX_ATTEMPTS) {
            event.setStatus(OutboxStatus.FAILED);
            event.setNextAttemptAt(null);
            log.error("Outbox event {} failed after {} attempts", event.getId(), attempts, ex);
        } else {
            log.warn("Outbox event {} publish attempt {} failed", event.getId(), attempts, ex);
        }
    }

    @Scheduled(cron = "${outbox.purge.cron:0 0 3 * * *}")
    @Transactional
    public void purgePublishedEvents() {
        repository.deletePublishedBefore(LocalDateTime.now().minusDays(7));
    }
}
