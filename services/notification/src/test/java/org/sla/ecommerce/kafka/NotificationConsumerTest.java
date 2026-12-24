package org.sla.ecommerce.kafka;

import jakarta.mail.MessagingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.email.EmailService;
import org.sla.ecommerce.kafka.order.Customer;
import org.sla.ecommerce.kafka.order.OrderConfirmation;
import org.sla.ecommerce.notification.Notification;
import org.sla.ecommerce.notification.NotificationRepository;
import org.sla.ecommerce.notification.NotificationStatus;
import org.sla.ecommerce.notification.NotificationType;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationConsumerTest {

    private NotificationRepository repository;
    private MongoTemplate mongoTemplate;
    private EmailService emailService;
    private NotificationConsumer consumer;

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        emailService = mock(EmailService.class);
        consumer = new NotificationConsumer(repository, mongoTemplate, emailService);
        when(repository.save(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void emailFailureLeavesNotificationReceivedAndPropagatesForKafkaRetry() throws Exception {
        String key = "ORDER_CONFIRMATION:ORD-FAIL";
        when(repository.findByDedupKey(key)).thenReturn(Optional.empty());
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Notification.class)
        )).thenReturn(notification("ORD-FAIL", NotificationStatus.PROCESSING));
        MessagingException failure = new MessagingException("mail server unavailable");
        doThrow(failure).when(emailService).sendOrderConfirmationEmail(
                anyString(), anyString(), any(), anyString(), anyList()
        );

        assertThatThrownBy(() -> consumer.consumeOrderConfirmationNotifications(order("ORD-FAIL")))
                .isSameAs(failure);

        var saved = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(repository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(1).getStatus()).isEqualTo(NotificationStatus.RECEIVED);
    }

    @Test
    void retrySendsEmailAndMarksReceivedNotificationSent() throws Exception {
        String key = "ORDER_CONFIRMATION:ORD-RETRY";
        when(repository.findByDedupKey(key))
                .thenReturn(Optional.of(notification("ORD-RETRY", NotificationStatus.RECEIVED)));
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Notification.class)
        )).thenReturn(notification("ORD-RETRY", NotificationStatus.PROCESSING));

        consumer.consumeOrderConfirmationNotifications(order("ORD-RETRY"));

        verify(emailService).sendOrderConfirmationEmail(
                eq("test@example.com"),
                eq("Test User"),
                eq(BigDecimal.TEN),
                eq("ORD-RETRY"),
                anyList()
        );
        var saved = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void alreadySentDedupKeySkipsEmail() throws Exception {
        when(repository.findByDedupKey("ORDER_CONFIRMATION:ORD-SENT"))
                .thenReturn(Optional.of(notification("ORD-SENT", NotificationStatus.SENT)));

        consumer.consumeOrderConfirmationNotifications(order("ORD-SENT"));

        verifyNoInteractions(emailService, mongoTemplate);
    }

    @Test
    void concurrentIdenticalMessagesClaimOnceAndSendOneEmail() throws Exception {
        String key = "ORDER_CONFIRMATION:ORD-CONCURRENT";
        when(repository.findByDedupKey(key))
                .thenReturn(Optional.of(notification("ORD-CONCURRENT", NotificationStatus.RECEIVED)));
        AtomicBoolean claimed = new AtomicBoolean();
        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(Notification.class)
        )).thenAnswer(invocation -> claimed.compareAndSet(false, true)
                ? notification("ORD-CONCURRENT", NotificationStatus.PROCESSING)
                : null);

        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> consume("ORD-CONCURRENT"));
        CompletableFuture<Void> second = CompletableFuture.runAsync(() -> consume("ORD-CONCURRENT"));
        CompletableFuture.allOf(first, second).join();

        verify(emailService, times(1)).sendOrderConfirmationEmail(
                anyString(), anyString(), any(), anyString(), anyList()
        );
    }

    private void consume(String reference) {
        try {
            consumer.consumeOrderConfirmationNotifications(order(reference));
        } catch (MessagingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static OrderConfirmation order(String reference) {
        return new OrderConfirmation(
                reference,
                BigDecimal.TEN,
                org.sla.ecommerce.kafka.payment.PaymentMethod.CREDIT_CARD,
                new Customer("customer-1", "Test", "User", "test@example.com"),
                java.util.List.of()
        );
    }

    private static Notification notification(String reference, NotificationStatus status) {
        return Notification.builder()
                .id(reference)
                .dedupKey(NotificationType.ORDER_CONFIRMATION.name() + ":" + reference)
                .type(NotificationType.ORDER_CONFIRMATION)
                .status(status)
                .build();
    }
}
