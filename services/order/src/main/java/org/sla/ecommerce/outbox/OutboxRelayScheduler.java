package org.sla.ecommerce.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.kafka.OrderConfirmation;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxRelayScheduler {

    private static final int MAX_ATTEMPTS = 10;

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    @PostConstruct
    void registerGauges() {
        meterRegistry.gauge("outbox.pending", repository,
                events -> events.countByStatus(OutboxStatus.PENDING));
        meterRegistry.gauge("outbox.failed", repository,
                events -> events.countByStatus(OutboxStatus.FAILED));
    }

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPendingEvents() {
        List<PendingPublish> pendingPublishes = new ArrayList<>();
        for (OutboxEvent event : repository.lockPendingBatch()) {
            try {
                OrderConfirmation confirmation = objectMapper.readValue(event.getPayload(), OrderConfirmation.class);
                CompletableFuture<SendResult<String, Object>> future =
                        kafkaTemplate.send(event.getTopic(), event.getAggregateId(), confirmation);
                pendingPublishes.add(new PendingPublish(event, future));
            } catch (JsonProcessingException ex) {
                event.setStatus(OutboxStatus.FAILED);
                log.error("Outbox event {} has an unreadable payload and was marked FAILED", event.getId(), ex);
            } catch (Exception ex) {
                recordFailure(event, ex);
            }
        }

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (PendingPublish pendingPublish : pendingPublishes) {
            long remainingNanos = deadline - System.nanoTime();
            if (remainingNanos <= 0) {
                recordFailure(pendingPublish.event(), new TimeoutException("Shared Kafka publish deadline exceeded"));
                continue;
            }

            try {
                pendingPublish.future().get(remainingNanos, TimeUnit.NANOSECONDS);
                pendingPublish.event().setStatus(OutboxStatus.PUBLISHED);
                pendingPublish.event().setPublishedAt(LocalDateTime.now());
                pendingPublish.event().setNextAttemptAt(null);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException ex) {
                recordFailure(pendingPublish.event(), ex);
            } catch (Exception ex) {
                recordFailure(pendingPublish.event(), ex);
            }
        }
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void purgePublishedEvents() {
        repository.deletePublishedBefore(LocalDateTime.now().minusDays(7));
    }

    private void recordFailure(OutboxEvent event, Exception ex) {
        int attempts = event.getRetryCount() + 1;
        event.setRetryCount(attempts);
        if (attempts >= MAX_ATTEMPTS) {
            event.setStatus(OutboxStatus.FAILED);
            log.error("Outbox event {} failed after {} attempts", event.getId(), attempts, ex);
        } else {
            event.setStatus(OutboxStatus.PENDING);
            event.setNextAttemptAt(LocalDateTime.now().plusSeconds(Math.min(2L << attempts, 300)));
            log.warn("Outbox event {} publish attempt {} failed", event.getId(), attempts, ex);
        }
    }

    private record PendingPublish(
            OutboxEvent event,
            CompletableFuture<SendResult<String, Object>> future
    ) {
    }
}
