package org.sla.ecommerce.order;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.compensation.CompensationTaskService;
import org.sla.ecommerce.exception.BusinessException;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.product.PurchaseResponse;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository repository;
    private final OrderMapper mapper;
    private final DownstreamServices downstream;
    private final OrderCreationTransactionService orderCreationTransactionService;
    private final CompensationTaskService compensationTaskService;

    public Integer createOrder(OrderRequest request) {
        if (request.reference() == null || request.reference().isBlank()) {
            throw new IllegalArgumentException("Order reference is mandatory for stock reservation");
        }

        Optional<Order> existingOrder = repository.findByReference(request.reference());
        if (existingOrder.isPresent()) {
            return existingOrder.get().getId();
        }

        var customer = downstream.findCustomer(request.customerId())
                .orElseThrow(() -> new BusinessException(
                        "Cannot create order:: No customer exists with the provided ID"
                ));
        List<PurchaseRequest> reservedItems = request.products();
        try {
            List<PurchaseResponse> purchasedProducts =
                    downstream.purchaseProducts(request.reference(), request.products());
            reservedItems = purchasedProducts.stream()
                    .map(product -> new PurchaseRequest(product.productId(), product.quantity()))
                    .toList();
            return orderCreationTransactionService.createOrder(request, customer, purchasedProducts);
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

    public Page<OrderResponse> findAllOrders(String customerId, Pageable pageable) {
        Page<Order> page = (customerId == null || customerId.isBlank())
                ? repository.findAll(pageable)
                : repository.findByCustomerId(customerId, pageable);
        return page.map(mapper::fromOrder);
    }

    public OrderResponse findById(Integer id) {
        return repository.findById(id)
                .map(mapper::fromOrder)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("No order found with the provided ID: %d", id)
                ));
    }

    public Page<OrderResponse> findAllOrders(Pageable pageable) {
        return repository.findAll(pageable)
                .map(mapper::fromOrder);
    }

    public OrderResponse findByReference(String reference) {
        return repository.findByReference(reference)
                .map(mapper::fromOrder)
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
            log.error(
                    "Stock release failed for reference={} due to {}",
                    reference,
                    releaseFailure.getClass().getSimpleName()
            );
            try {
                compensationTaskService.enqueue(reference, reservedItems);
            } catch (Throwable taskFailure) {
                originalFailure.addSuppressed(taskFailure);
                log.error(
                        "Could not enqueue stock compensation for reference={} due to {}",
                        reference,
                        taskFailure.getClass().getSimpleName()
                );
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> Integer rethrow(Throwable failure) throws T {
        throw (T) failure;
    }
}
