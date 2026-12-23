package org.sla.ecommerce.payment;

import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.notification.NotificationProducer;
import org.sla.ecommerce.notification.PaymentNotificationRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository repository;
    private final PaymentMapper mapper;
    private final NotificationProducer notificationProducer;

    @Transactional
    public Integer createPayment(PaymentRequest request, String idempotencyKey) {
        var existingPayment = repository.findByIdempotencyKey(idempotencyKey);
        if (existingPayment.isPresent()) {
            validateAmount(existingPayment.get(), request.amount());
            return existingPayment.get().getId();
        }

        var payment = this.mapper.toPayment(request);
        payment.setIdempotencyKey(idempotencyKey);
        payment = this.repository.saveAndFlush(payment);

        var notification = new PaymentNotificationRequest(
                request.orderReference(),
                request.amount(),
                request.paymentMethod(),
                request.customer().firstname(),
                request.customer().lastname(),
                request.customer().email()
        );
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                notificationProducer.sendNotification(notification);
            }
        });
        return payment.getId();
    }

    public Optional<Integer> findPaymentIdByIdempotencyKey(String idempotencyKey, BigDecimal amount) {
        return repository.findByIdempotencyKey(idempotencyKey)
                .map(payment -> {
                    validateAmount(payment, amount);
                    return payment.getId();
                });
    }

    private void validateAmount(Payment payment, BigDecimal requestedAmount) {
        if (payment.getAmount().compareTo(requestedAmount) != 0) {
            throw new IdempotencyKeyReusedException();
        }
    }
}