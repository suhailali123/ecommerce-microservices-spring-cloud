package org.sla.ecommerce.compensation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.order.OrderRepository;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class CompensationRetryScheduler {

    private final CompensationTaskRepository repository;
    private final OrderRepository orderRepository;
    private final DownstreamServices downstream;
    private final ObjectMapper objectMapper;

    @Value("${compensation.max-attempts:20}")
    private int maxAttempts;

    @Scheduled(
            fixedDelayString = "${compensation.retry.fixed-delay-ms:60000}",
            initialDelayString = "${compensation.retry.initial-delay-ms:60000}"
    )
    @Transactional
    public void retryPendingCompensations() {
        for (CompensationTask task : repository.lockPendingBatch()) {
            try {
                if (orderRepository.findByReference(task.getReference()).isPresent()) {
                    task.setStatus(CompensationTaskStatus.COMPLETED);
                    task.setNextAttemptAt(null);
                    log.info("Skipping stock compensation because order exists for reference={}",
                            task.getReference());
                    continue;
                }

                List<PurchaseRequest> items = objectMapper.readValue(
                        task.getItemsPayload(),
                        new TypeReference<>() {}
                );
                downstream.releaseProducts(task.getReference(), items);
                task.setStatus(CompensationTaskStatus.COMPLETED);
                task.setNextAttemptAt(null);
            } catch (Exception ex) {
                int attempts = task.getRetryCount() + 1;
                task.setRetryCount(attempts);
                if (attempts >= maxAttempts) {
                    task.setStatus(CompensationTaskStatus.FAILED);
                    task.setNextAttemptAt(null);
                    log.error("Stock compensation exhausted {} attempts for reference={}",
                            attempts, task.getReference());
                } else {
                    long delayMinutes = Math.min(1L << Math.min(attempts - 1, 5), 30);
                    task.setNextAttemptAt(LocalDateTime.now().plusMinutes(delayMinutes));
                    log.warn("Stock compensation attempt failed for reference={} retryCount={}",
                            task.getReference(), attempts);
                }
            }
        }
    }
}
