package org.sla.ecommerce.payment;

import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.notification.NotificationProducer;
import org.sla.ecommerce.notification.PaymentNotificationRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
            return existingPayment.get().getId();
        }

        var payment = this.mapper.toPayment(request);
        payment.setIdempotencyKey(idempotencyKey);
        payment = this.repository.saveAndFlush(payment);

        this.notificationProducer.sendNotification(
                new PaymentNotificationRequest(
                        request.orderReference(),
                        request.amount(),
                        request.paymentMethod(),
                        request.customer().firstname(),
                        request.customer().lastname(),
                        request.customer().email()
                )
        );
        return payment.getId();
    }

    public Optional<Integer> findPaymentIdByIdempotencyKey(String idempotencyKey) {
        return repository.findByIdempotencyKey(idempotencyKey).map(Payment::getId);
    }
}