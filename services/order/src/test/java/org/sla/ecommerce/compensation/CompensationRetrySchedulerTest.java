package org.sla.ecommerce.compensation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.order.Order;
import org.sla.ecommerce.order.OrderRepository;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CompensationRetrySchedulerTest {

    private CompensationTaskRepository repository;
    private OrderRepository orderRepository;
    private DownstreamServices downstream;
    private CompensationRetryScheduler scheduler;

    @BeforeEach
    void setUp() {
        repository = mock(CompensationTaskRepository.class);
        orderRepository = mock(OrderRepository.class);
        downstream = mock(DownstreamServices.class);
        scheduler = new CompensationRetryScheduler(
                repository,
                orderRepository,
                downstream,
                new ObjectMapper()
        );
        ReflectionTestUtils.setField(scheduler, "maxAttempts", 20);
    }

    @Test
    void existingOrderCompletesTaskWithoutReleasingStock() {
        CompensationTask task = task("ORD-PAID", 0);
        when(repository.lockPendingBatch()).thenReturn(List.of(task));
        when(orderRepository.findByReference("ORD-PAID"))
                .thenReturn(Optional.of(Order.builder().id(5).reference("ORD-PAID").build()));

        scheduler.retryPendingCompensations();

        assertThat(task.getStatus()).isEqualTo(CompensationTaskStatus.COMPLETED);
        verifyNoInteractions(downstream);
    }

    @Test
    void maximumAttemptMarksTaskFailedAndTokenFailureBeforeLimitRemainsPending() {
        CompensationTask exhausted = task("ORD-EXHAUSTED", 19);
        CompensationTask retryable = task("ORD-TOKEN", 0);
        when(repository.lockPendingBatch()).thenReturn(List.of(exhausted, retryable));
        when(orderRepository.findByReference(anyString())).thenReturn(Optional.empty());
        doThrow(new RuntimeException("token request failed"))
                .when(downstream).releaseProducts(anyString(), anyList());

        scheduler.retryPendingCompensations();

        assertThat(exhausted.getStatus()).isEqualTo(CompensationTaskStatus.FAILED);
        assertThat(retryable.getStatus()).isEqualTo(CompensationTaskStatus.PENDING);
        assertThat(retryable.getRetryCount()).isEqualTo(1);
        assertThat(retryable.getNextAttemptAt()).isNotNull();
    }

    private static CompensationTask task(String reference, int retryCount) {
        CompensationTask task = CompensationTask.pending(
                reference,
                "[{\"productId\":9,\"quantity\":1.0}]"
        );
        task.setRetryCount(retryCount);
        return task;
    }
}
