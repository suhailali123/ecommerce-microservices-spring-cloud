package org.sla.ecommerce.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.sla.ecommerce.compensation.CompensationTaskService;
import org.sla.ecommerce.customer.CustomerResponse;
import org.sla.ecommerce.exception.WorkerTokenAcquisitionException;
import org.sla.ecommerce.outbox.OutboxEvent;
import org.sla.ecommerce.outbox.OutboxEventRepository;
import org.sla.ecommerce.orderline.OrderLineService;
import org.sla.ecommerce.payment.PaymentRequest;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.product.PurchaseResponse;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private DownstreamServices downstream;
    @Mock
    private OrderLineService orderLineService;
    @Mock
    private OutboxEventRepository outboxRepository;
    @Mock
    private CompensationTaskService compensationTaskService;

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(
                orderRepository,
                orderMapper,
                downstream,
                orderLineService,
                outboxRepository,
                new ObjectMapper(),
                compensationTaskService
        );
    }

    @Test
    void existingReferenceReturnsOrderIdWithoutCallingDownstream() {
        Order existing = Order.builder().id(17).reference("ORD-17").build();
        when(orderRepository.findByReference("ORD-17")).thenReturn(Optional.of(existing));

        assertThat(service.createOrder(request("ORD-17"))).isEqualTo(17);

        verifyNoInteractions(downstream);
        verify(orderRepository).findByReference("ORD-17");
    }

    @Test
    void happyPathUsesReferenceForPurchaseAndPaymentAndPersistsOutbox() {
        stubSuccessfulReservation();

        assertThat(service.createOrder(request("ORD-HAPPY"))).isEqualTo(42);

        verify(downstream).purchaseProducts(eq("ORD-HAPPY"), anyList());
        ArgumentCaptor<PaymentRequest> paymentCaptor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(downstream).requestPayment(paymentCaptor.capture(), eq("order-ORD-HAPPY"));
        assertThat(paymentCaptor.getValue().orderReference()).isEqualTo("ORD-HAPPY");
        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().getTopic()).isEqualTo("order-topic");
        assertThat(outboxCaptor.getValue().getAggregateId()).isEqualTo("42");
    }

    @Test
    void paymentFailureReleasesStockAndRethrowsOriginalFailure() {
        stubSuccessfulReservation();
        IllegalStateException paymentFailure = new IllegalStateException("payment unavailable");
        doThrow(paymentFailure).when(downstream).requestPayment(any(), anyString());

        assertThatThrownBy(() -> service.createOrder(request("ORD-PAY-FAIL")))
                .isSameAs(paymentFailure);

        verify(downstream).releaseProducts(eq("ORD-PAY-FAIL"), eq(List.of(new PurchaseRequest(9, 2))));
        verifyNoInteractions(compensationTaskService);
    }

    @Test
    void releaseFailurePersistsCompensationAndRethrowsPaymentFailure() {
        stubSuccessfulReservation();
        IllegalStateException paymentFailure = new IllegalStateException("payment unavailable");
        doThrow(paymentFailure).when(downstream).requestPayment(any(), anyString());
        doThrow(new WorkerTokenAcquisitionException()).when(downstream)
                .releaseProducts(anyString(), anyList());

        assertThatThrownBy(() -> service.createOrder(request("ORD-RETRY")))
                .isSameAs(paymentFailure);

        verify(compensationTaskService).enqueue("ORD-RETRY", List.of(new PurchaseRequest(9, 2)));
    }

    private void stubSuccessfulReservation() {
        when(orderRepository.findByReference(anyString())).thenReturn(Optional.empty());
        when(downstream.findCustomer("customer-1"))
                .thenReturn(Optional.of(new CustomerResponse("customer-1", "Test", "User", "test@example.com")));
        when(downstream.purchaseProducts(anyString(), anyList()))
                .thenReturn(List.of(new PurchaseResponse(9, "widget", "sample", BigDecimal.TEN, 2)));
        when(orderMapper.toOrder(any(), any())).thenAnswer(invocation ->
                Order.builder()
                        .reference(((OrderRequest) invocation.getArgument(0)).reference())
                        .build()
        );
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(42);
            return order;
        });
    }

    private static OrderRequest request(String reference) {
        return new OrderRequest(
                null,
                reference,
                BigDecimal.valueOf(20),
                PaymentMethod.CREDIT_CARD,
                "customer-1",
                List.of(new PurchaseRequest(9, 2))
        );
    }
}
