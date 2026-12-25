package org.sla.ecommerce.resilience;

import java.util.List;
import java.util.Optional;

import org.sla.ecommerce.customer.CustomerClient;
import org.sla.ecommerce.customer.CustomerResponse;
import org.sla.ecommerce.exception.DownstreamUnavailableException;
import org.sla.ecommerce.payment.PaymentClient;
import org.sla.ecommerce.payment.PaymentRequest;
import org.sla.ecommerce.product.ProductClient;
import org.sla.ecommerce.product.PurchaseRequest;
import org.sla.ecommerce.product.PurchaseResponse;
import org.springframework.stereotype.Component;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class DownstreamServices {

    private static final TransientFailurePredicate TRANSIENT = new TransientFailurePredicate();

    private final CustomerClient customerClient;
    private final ProductClient productClient;
    private final PaymentClient paymentClient;

    // Read-only call: safe to retry.
    @Retry(name = "customer")
    @CircuitBreaker(name = "customer", fallbackMethod = "customerFallback")
    public Optional<CustomerResponse> findCustomer(String customerId) {
        return customerClient.findCustomerById(customerId);
    }

    // Changes stock: breaker only, never retried.
    @CircuitBreaker(name = "product", fallbackMethod = "productFallback")
    public List<PurchaseResponse> purchaseProducts(String reference, List<PurchaseRequest> requests) {
        return productClient.purchaseProducts(reference, requests);
    }

    @Retry(name = "productRelease")
    @CircuitBreaker(name = "productRelease", fallbackMethod = "productReleaseFallback")
    public void releaseProducts(String reference, List<PurchaseRequest> requests) {
        productClient.releaseProducts(reference, requests);
    }

    // Moves money: breaker only, never retried.
    @CircuitBreaker(name = "payment", fallbackMethod = "paymentFallback")
    public Integer requestPayment(PaymentRequest request, String idempotencyKey) {
        return paymentClient.requestOrderPayment(idempotencyKey, request);
    }

    public Optional<CustomerResponse> customerFallback(String customerId, Throwable t) {
        throw translate("customer-service", t);
    }

    public List<PurchaseResponse> productFallback(String reference, List<PurchaseRequest> requests, Throwable t) {
        throw translate("product-service", t);
    }

    public void productReleaseFallback(String reference, List<PurchaseRequest> requests, Throwable t) {
        throw translate("product-service stock release", t);
    }

    public Integer paymentFallback(PaymentRequest request, String idempotencyKey, Throwable t) {
        throw translate("payment-service", t);
    }

    // 4xx answers pass through unchanged; infrastructure failures become a 503.
    private RuntimeException translate(String service, Throwable t) {
        boolean breakerOpen = t instanceof CallNotPermittedException;
        if (!breakerOpen && !TRANSIENT.test(t) && t instanceof RuntimeException runtime) {
            return runtime;
        }
        log.warn("{} call failed: {}", service, t.toString());
        return new DownstreamUnavailableException(service, t);
    }
}