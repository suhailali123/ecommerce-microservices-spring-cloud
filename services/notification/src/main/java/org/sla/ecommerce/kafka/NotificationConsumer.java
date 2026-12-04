package org.sla.ecommerce.kafka;

import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.email.EmailService;
import org.sla.ecommerce.kafka.order.OrderConfirmation;
import org.sla.ecommerce.kafka.payment.PaymentConfirmation;
import org.sla.ecommerce.notification.Notification;
import org.sla.ecommerce.notification.NotificationRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

import static java.lang.String.format;
import static org.sla.ecommerce.notification.NotificationType.ORDER_CONFIRMATION;
import static org.sla.ecommerce.notification.NotificationType.PAYMENT_CONFIRMATION;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationConsumer {

    private final NotificationRepository repository;
    private final EmailService emailService;

    @KafkaListener(topics = "payment-topic", groupId = "paymentGroup")
    public void consumePaymentSuccessNotifications(PaymentConfirmation paymentConfirmation) throws MessagingException {
        String orderRef = paymentConfirmation.orderReference();
        String dedupKey = PAYMENT_CONFIRMATION.name() + ":" + orderRef;
        log.info(format("Consuming the message from payment-topic Topic:: %s", paymentConfirmation));

        if (orderRef != null && repository.existsByDedupKey(dedupKey)) {
            log.warn("Duplicate payment-topic message skipped for orderReference={}", orderRef);
            return;
        }

        try {
            repository.save(
                    Notification.builder()
                            .dedupKey(orderRef != null ? dedupKey : null)
                            .type(PAYMENT_CONFIRMATION)
                            .notificationDate(LocalDateTime.now())
                            .paymentConfirmation(paymentConfirmation)
                            .build()
            );
        } catch (DuplicateKeyException ex) {
            log.warn("Concurrent duplicate payment-topic message caught for orderReference={}", orderRef);
            return;
        }

        var customerName = paymentConfirmation.customerFirstname() + " " + paymentConfirmation.customerLastname();
        emailService.sendPaymentSuccessEmail(
                paymentConfirmation.customerEmail(),
                customerName,
                paymentConfirmation.amount(),
                orderRef
        );
    }

    @KafkaListener(topics = "order-topic", groupId = "orderGroup")
    public void consumeOrderConfirmationNotifications(OrderConfirmation orderConfirmation) throws MessagingException {
        String orderRef = orderConfirmation.orderReference();
        String dedupKey = ORDER_CONFIRMATION.name() + ":" + orderRef;
        log.info(format("Consuming the message from order-topic Topic:: %s", orderConfirmation));

        if (orderRef != null && repository.existsByDedupKey(dedupKey)) {
            log.warn("Duplicate order-topic message skipped for orderReference={}", orderRef);
            return;
        }

        try {
            var saved = repository.save(
                    Notification.builder()
                            .dedupKey(orderRef != null ? dedupKey : null)
                            .type(ORDER_CONFIRMATION)
                            .notificationDate(LocalDateTime.now())
                            .orderConfirmation(orderConfirmation)
                            .build()
            );
            log.info("Saved notification in MongoDB with id={}", saved.getId());
        } catch (DuplicateKeyException ex) {
            log.warn("Concurrent duplicate order-topic message caught for orderReference={}", orderRef);
            return;
        }

        var customerName = orderConfirmation.customer().firstname() + " " + orderConfirmation.customer().lastname();
        emailService.sendOrderConfirmationEmail(
                orderConfirmation.customer().email(),
                customerName,
                orderConfirmation.totalAmount(),
                orderRef,
                orderConfirmation.products()
        );
    }
}