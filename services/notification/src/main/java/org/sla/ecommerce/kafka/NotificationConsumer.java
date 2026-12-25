package org.sla.ecommerce.kafka;

import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sla.ecommerce.email.EmailService;
import org.sla.ecommerce.kafka.order.OrderConfirmation;
import org.sla.ecommerce.kafka.payment.PaymentConfirmation;
import org.sla.ecommerce.notification.Notification;
import org.sla.ecommerce.notification.NotificationRepository;
import org.sla.ecommerce.notification.NotificationStatus;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

import static org.sla.ecommerce.notification.NotificationType.ORDER_CONFIRMATION;
import static org.sla.ecommerce.notification.NotificationType.PAYMENT_CONFIRMATION;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationConsumer {

    private final NotificationRepository repository;
    private final MongoTemplate mongoTemplate;
    private final EmailService emailService;

    @KafkaListener(
            topicPattern = "${notification.kafka.payment-topic-pattern:payment-topic}",
            groupId = "paymentGroup"
    )
    public void consumePaymentSuccessNotifications(PaymentConfirmation paymentConfirmation)
            throws MessagingException {
        String orderReference = paymentConfirmation.orderReference();
        String dedupKey = PAYMENT_CONFIRMATION.name() + ":" + orderReference;
        processNotification(
                orderReference,
                dedupKey,
                Notification.builder()
                        .dedupKey(orderReference != null ? dedupKey : null)
                        .type(PAYMENT_CONFIRMATION)
                        .status(NotificationStatus.RECEIVED)
                        .notificationDate(LocalDateTime.now())
                        .paymentConfirmation(paymentConfirmation)
                        .build(),
                () -> {
                    String customerName = paymentConfirmation.customerFirstname() + " "
                            + paymentConfirmation.customerLastname();
                    emailService.sendPaymentSuccessEmail(
                            paymentConfirmation.customerEmail(),
                            customerName,
                            paymentConfirmation.amount(),
                            orderReference
                    );
                }
        );
    }

    @KafkaListener(
            topicPattern = "${notification.kafka.order-topic-pattern:order-topic}",
            groupId = "orderGroup"
    )
    public void consumeOrderConfirmationNotifications(OrderConfirmation orderConfirmation)
            throws MessagingException {
        String orderReference = orderConfirmation.orderReference();
        String dedupKey = ORDER_CONFIRMATION.name() + ":" + orderReference;
        processNotification(
                orderReference,
                dedupKey,
                Notification.builder()
                        .dedupKey(orderReference != null ? dedupKey : null)
                        .type(ORDER_CONFIRMATION)
                        .status(NotificationStatus.RECEIVED)
                        .notificationDate(LocalDateTime.now())
                        .orderConfirmation(orderConfirmation)
                        .build(),
                () -> {
                    String customerName = orderConfirmation.customer().firstname() + " "
                            + orderConfirmation.customer().lastname();
                    emailService.sendOrderConfirmationEmail(
                            orderConfirmation.customer().email(),
                            customerName,
                            orderConfirmation.totalAmount(),
                            orderReference,
                            orderConfirmation.products()
                    );
                }
        );
    }

    private void processNotification(
            String orderReference,
            String dedupKey,
            Notification candidate,
            EmailAction emailAction
    ) throws MessagingException {
        if (dedupKey != null) {
            var existing = repository.findByDedupKey(dedupKey);
            if (existing.isPresent()) {
                NotificationStatus status = existing.get().getStatus();
                if (status == NotificationStatus.SENT || status == NotificationStatus.PROCESSING) {
                    log.info("Notification already handled for orderReference={}", orderReference);
                    return;
                }
            } else {
                try {
                    repository.save(candidate);
                } catch (org.springframework.dao.DuplicateKeyException ex) {
                    log.debug("Concurrent notification insert for orderReference={}", orderReference);
                }
            }
        } else {
            candidate = repository.save(candidate);
        }

        Query claimQuery = dedupKey == null
                ? Query.query(Criteria.where("_id").is(candidate.getId())
                        .and("status").is(NotificationStatus.RECEIVED))
                : Query.query(Criteria.where("dedupKey").is(dedupKey)
                        .and("status").is(NotificationStatus.RECEIVED));
        Notification claimed = mongoTemplate.findAndModify(
                claimQuery,
                Update.update("status", NotificationStatus.PROCESSING),
                FindAndModifyOptions.options().returnNew(true),
                Notification.class
        );
        if (claimed == null) {
            log.info("Notification claim already held for orderReference={}", orderReference);
            return;
        }

        try {
            emailAction.send();
            claimed.setStatus(NotificationStatus.SENT);
            repository.save(claimed);
        } catch (MessagingException | RuntimeException failure) {
            claimed.setStatus(NotificationStatus.RECEIVED);
            try {
                repository.save(claimed);
            } catch (RuntimeException persistenceFailure) {
                failure.addSuppressed(persistenceFailure);
            }
            throw failure;
        }
    }

    @FunctionalInterface
    private interface EmailAction {
        void send() throws MessagingException;
    }
}
