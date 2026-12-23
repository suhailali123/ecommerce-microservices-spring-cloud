package org.sla.ecommerce.payment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService service;

    @PostMapping
    public ResponseEntity<Integer> createPayment(
            @RequestBody @Valid PaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        String key = idempotencyKey == null || idempotencyKey.isBlank()
                ? "order-" + request.orderId()
                : idempotencyKey;
        try {
            return ResponseEntity.ok(service.createPayment(request, key));
        } catch (DataIntegrityViolationException ex) {
            Integer existingPaymentId = service.findPaymentIdByIdempotencyKey(key, request.amount())
                    .orElseThrow(() -> ex);
            return ResponseEntity.ok(existingPaymentId);
        }
    }
}