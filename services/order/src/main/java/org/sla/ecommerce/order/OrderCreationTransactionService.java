package org.sla.ecommerce.order;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.customer.CustomerResponse;
import org.sla.ecommerce.kafka.OrderConfirmation;
import org.sla.ecommerce.orderline.OrderLineRequest;
import org.sla.ecommerce.orderline.OrderLineService;
import org.sla.ecommerce.outbox.OutboxEvent;
import org.sla.ecommerce.outbox.OutboxEventRepository;
import org.sla.ecommerce.payment.PaymentRequest;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.product.PurchaseResponse;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderCreationTransactionService {

    private final OrderRepository repository;
    private final OrderMapper mapper;
    private final DownstreamServices downstream;
    private final OrderLineService orderLineService;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public Integer createOrder(
            OrderRequest request,
            CustomerResponse customer,
            List<PurchaseResponse> purchasedProducts
    ) {
        BigDecimal totalAmount = calculateOrderAmount(purchasedProducts, request.amount());
        var order = repository.save(mapper.toOrder(request, totalAmount));

        for (PurchaseRequest purchaseRequest : request.products()) {
            orderLineService.saveOrderLine(
                    new OrderLineRequest(
                            null,
                            order.getId(),
                            purchaseRequest.productId(),
                            purchaseRequest.quantity()
                    )
            );
        }

        var paymentRequest = new PaymentRequest(
                totalAmount,
                request.paymentMethod(),
                order.getId(),
                order.getReference(),
                customer
        );
        downstream.requestPayment(paymentRequest, "order-" + order.getId());

        var confirmation = new OrderConfirmation(
                request.reference(),
                totalAmount,
                request.paymentMethod(),
                customer,
                purchasedProducts
        );
        try {
            outboxRepository.save(OutboxEvent.pending(
                    "Order",
                    order.getId().toString(),
                    "OrderConfirmation",
                    "order-topic",
                    objectMapper.writeValueAsString(confirmation)
            ));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize order confirmation for the outbox", ex);
        }

        return order.getId();
    }

    private BigDecimal calculateOrderAmount(
            List<PurchaseResponse> purchasedProducts,
            BigDecimal fallbackAmount
    ) {
        if (purchasedProducts == null || purchasedProducts.isEmpty()) {
            return fallbackAmount;
        }
        return purchasedProducts.stream()
                .map(product -> product.price().multiply(BigDecimal.valueOf(product.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
