package org.sla.ecommerce.compensation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.resilience.DownstreamServices;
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
    private final DownstreamServices downstream;
    private final ObjectMapper objectMapper;

    @Scheduled(cron = "0 * * * * *")
    @Transactional
    public void retryPendingCompensations() {
        for (CompensationTask task : repository.lockPendingBatch()) {
            try {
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
                long delayMinutes = Math.min(1L << Math.min(attempts - 1, 5), 30);
                task.setNextAttemptAt(LocalDateTime.now().plusMinutes(delayMinutes));
                log.error(
                        "Stock compensation retry failed for reference={} due to {}",
                        task.getReference(),
                        ex.getClass().getSimpleName()
                );
            }
        }
    }
}
