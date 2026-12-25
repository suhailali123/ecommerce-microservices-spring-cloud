package org.sla.ecommerce.order;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.compensation.CompensationTaskService;
import org.sla.ecommerce.exception.BusinessException;
import org.sla.ecommerce.kafka.OrderConfirmation;
import org.sla.ecommerce.orderline.OrderLineRequest;
import org.sla.ecommerce.orderline.OrderLineService;
import org.sla.ecommerce.outbox.OutboxEvent;
import org.sla.ecommerce.outbox.OutboxEventRepository;
import org.sla.ecommerce.payment.PaymentRequest;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository repository;
    private final OrderMapper mapper;
    private final DownstreamServices downstream;
    private final OrderLineService orderLineService;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final CompensationTaskService compensationTaskService;

    @Transactional
    public Integer createOrder(OrderRequest request) {
        Optional<Order> existingOrder = repository.findByReference(request.reference());
        if (existingOrder.isPresent()) {
            return existingOrder.get().getId();
        }

        if (request.reference() == null || request.reference().isBlank()) {
            throw new IllegalArgumentException("Order reference is mandatory for stock reservation");
        }

        var customer = downstream.findCustomer(request.customerId())
                .orElseThrow(() -> new BusinessException("Cannot create order:: No customer exists with the provided ID"));
        List<PurchaseRequest> reservedItems = request.products();
        try {
            var purchasedProducts = downstream.purchaseProducts(request.reference(), request.products());
            reservedItems = purchasedProducts.stream()
                    .map(product -> new PurchaseRequest(product.productId(), product.quantity()))
                    .toList();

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
            downstream.requestPayment(paymentRequest, "order-" + order.getReference());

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
        } catch (Throwable failure) {
            try {
                Optional<Order> concurrentlyCreatedOrder = repository.findByReference(request.reference());
                if (concurrentlyCreatedOrder.isPresent()) {
                    return concurrentlyCreatedOrder.get().getId();
                }
            } catch (Throwable lookupFailure) {
                failure.addSuppressed(lookupFailure);
            }

            compensateOrQueue(request.reference(), reservedItems, failure);
            return rethrow(failure);
        }
    }

    public Optional<Integer> findIdByReference(String reference) {
        return repository.findByReference(reference).map(Order::getId);
    }

    public Page<OrderResponse> findAllOrders(String customerId, Pageable pageable) {
        Page<Order> page = (customerId == null || customerId.isBlank())
                ? this.repository.findAll(pageable)
                : this.repository.findByCustomerId(customerId, pageable);
        return page.map(this.mapper::fromOrder);
    }

    public OrderResponse findById(Integer id) {
        return this.repository.findById(id)
                .map(this.mapper::fromOrder)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("No order found with the provided ID: %d", id)
                ));
    }

    private BigDecimal calculateOrderAmount(List<org.sla.ecommerce.product.PurchaseResponse> purchasedProducts,
                                            BigDecimal fallbackAmount) {
        if (purchasedProducts == null || purchasedProducts.isEmpty()) {
            return fallbackAmount;
        }
        return purchasedProducts.stream()
                .map(product -> product.price().multiply(BigDecimal.valueOf(product.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    public Page<OrderResponse> findAllOrders(Pageable pageable) {
        return this.repository.findAll(pageable)
                .map(this.mapper::fromOrder);
    }

    public OrderResponse findByReference(String reference) {
        return this.repository.findByReference(reference)
                .map(this.mapper::fromOrder)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("No order found with reference: %s", reference)
                ));
    }

    private void compensateOrQueue(
            String reference,
            List<PurchaseRequest> reservedItems,
            Throwable originalFailure
    ) {
        try {
            downstream.releaseProducts(reference, reservedItems);
        } catch (Throwable releaseFailure) {
            originalFailure.addSuppressed(releaseFailure);
            log.error("Stock release failed for reference={}", reference);
            try {
                compensationTaskService.enqueue(reference, reservedItems);
            } catch (Throwable taskFailure) {
                originalFailure.addSuppressed(taskFailure);
                log.error("Could not enqueue stock compensation for reference={}", reference);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> Integer rethrow(Throwable failure) throws T {
        throw (T) failure;
    }
}