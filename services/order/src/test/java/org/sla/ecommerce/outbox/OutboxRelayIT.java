package org.sla.ecommerce.outbox;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.customer.CustomerResponse;
import org.sla.ecommerce.kafka.OrderConfirmation;
import org.sla.ecommerce.order.PaymentMethod;
import org.sla.ecommerce.product.PurchaseResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.awaitility.Awaitility.await;

@Testcontainers
@Import({org.sla.ecommerce.OrderTestSecurityConfig.class, OutboxRelayIT.KafkaTestConfiguration.class})
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "application.config.customer-url=http://localhost:9001",
        "application.config.product-url=http://localhost:9002/api/v1/products",
        "application.config.payment-url=http://localhost:9003/api/v1/payments",
        "spring.security.oauth2.client.registration.order-service-worker.client-secret=test-secret",
        "outbox.relay.fixed-delay-ms=3600000",
        "outbox.relay.initial-delay-ms=3600000",
        "compensation.retry.fixed-delay-ms=3600000",
        "compensation.retry.initial-delay-ms=3600000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OutboxRelayIT {

    @TestConfiguration
    static class KafkaTestConfiguration {
        @Bean
        @Primary
        DefaultKafkaProducerFactory<String, org.sla.ecommerce.kafka.OrderConfirmation> testKafkaProducerFactory(
                @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers
        ) {
            return new DefaultKafkaProducerFactory<>(
                    java.util.Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers),
                    new StringSerializer(),
                    new JsonSerializer<>()
            );
        }

        @Bean
        KafkaTemplate<String, org.sla.ecommerce.kafka.OrderConfirmation> testKafkaTemplate(
                @Qualifier("testKafkaProducerFactory")
                ProducerFactory<String, org.sla.ecommerce.kafka.OrderConfirmation> producerFactory
        ) {
            return new KafkaTemplate<>(producerFactory);
        }
    }

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer kafka =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.5.0"))
                    .withStartupTimeout(Duration.ofSeconds(120));

    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    private OutboxEventRepository repository;
    @Autowired
    private OutboxRelayScheduler scheduler;
    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    @MockitoSpyBean
    private KafkaTemplate<String, org.sla.ecommerce.kafka.OrderConfirmation> kafkaTemplate;

    @BeforeEach
    void cleanEvents() {
        repository.deleteAll();
        reset(kafkaTemplate);
    }

    @AfterEach
    void resetKafkaSpy() {
        reset(kafkaTemplate);
    }

    @Test
    void publishesPendingEventWithAggregateKeyAndMarksItPublished() throws Exception {
        String topic = topicName();
        OutboxEvent event = saveEvent(topic, "key-published");
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.subscribe(List.of(topic));
            awaitAssignment(consumer);

            scheduler.publishPendingEvents();

            List<ConsumerRecord<String, byte[]>> records =
                    consumeUntil(consumer, topic, List.of("key-published"));
            assertThat(records).hasSize(1);
            assertThat(records.get(0).key()).isEqualTo("key-published");
        }
        OutboxEvent persisted = repository.findById(event.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(persisted.getPublishedAt()).isNotNull();
    }

    @Test
    void failedSendStaysPendingWithBackoffAndPublishesWhenKafkaRecovers() throws Exception {
        String topic = topicName();
        OutboxEvent event = saveEvent(topic, "key-retry");
        doReturn(CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")))
                .when(kafkaTemplate).send(eq(topic), eq("key-retry"), any());

        scheduler.publishPendingEvents();

        OutboxEvent failedAttempt = repository.findById(event.getId()).orElseThrow();
        assertThat(failedAttempt.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(failedAttempt.getRetryCount()).isEqualTo(1);
        assertThat(failedAttempt.getNextAttemptAt()).isAfter(LocalDateTime.now());

        failedAttempt.setNextAttemptAt(LocalDateTime.now().minusSeconds(1));
        repository.saveAndFlush(failedAttempt);
        reset(kafkaTemplate);
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.subscribe(List.of(topic));
            awaitAssignment(consumer);
            scheduler.publishPendingEvents();
            assertThat(consumeUntil(consumer, topic, List.of("key-retry"))).hasSize(1);
        }
        assertThat(repository.findById(event.getId()).orElseThrow().getStatus())
                .isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void unreadablePayloadIsFailedImmediately() {
        String topic = topicName();
        OutboxEvent event = OutboxEvent.pending(
                "Order", "bad-payload", "OrderConfirmation", topic, "{"
        );
        event = repository.saveAndFlush(event);

        scheduler.publishPendingEvents();

        OutboxEvent persisted = repository.findById(event.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(persisted.getRetryCount()).isZero();
    }

    @Test
    void concurrentRelaysPublishEachLockedEventOnce() throws Exception {
        String topic = topicName();
        List<String> expectedKeys = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String key = "concurrent-" + i;
            expectedKeys.add(key);
            saveEvent(topic, key);
        }

        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.subscribe(List.of(topic));
            awaitAssignment(consumer);
            CompletableFuture<Void> first = CompletableFuture.runAsync(scheduler::publishPendingEvents);
            CompletableFuture<Void> second = CompletableFuture.runAsync(scheduler::publishPendingEvents);
            CompletableFuture.allOf(first, second).join();

            List<ConsumerRecord<String, byte[]>> records = consumeUntil(consumer, topic, expectedKeys);
            assertThat(records).hasSize(50);
            assertThat(records).extracting(ConsumerRecord::key)
                    .containsExactlyInAnyOrderElementsOf(expectedKeys);
        }
    }

    @Test
    void purgeRemovesOnlyPublishedEventsOlderThanSevenDays() {
        String topic = topicName();
        OutboxEvent old = saveEvent(topic, "old");
        old.setStatus(OutboxStatus.PUBLISHED);
        old.setPublishedAt(LocalDateTime.now().minusDays(8));
        repository.saveAndFlush(old);

        OutboxEvent recent = saveEvent(topic, "recent");
        recent.setStatus(OutboxStatus.PUBLISHED);
        recent.setPublishedAt(LocalDateTime.now().minusDays(6));
        repository.saveAndFlush(recent);

        scheduler.purgePublishedEvents();

        assertThat(repository.findById(old.getId())).isEmpty();
        assertThat(repository.findById(recent.getId())).isPresent();
    }

    private OutboxEvent saveEvent(String topic, String key) {
        try {
            return repository.saveAndFlush(OutboxEvent.pending(
                    "Order",
                    key,
                    "OrderConfirmation",
                    topic,
                    objectMapper.writeValueAsString(new OrderConfirmation(
                            key,
                            BigDecimal.TEN,
                            PaymentMethod.CREDIT_CARD,
                            new CustomerResponse("customer", "Test", "User", "test@example.com"),
                            List.of(new PurchaseResponse(1, "item", "test", BigDecimal.TEN, 1))
                    ))
            ));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private KafkaConsumer<String, byte[]> consumer() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        return new KafkaConsumer<>(properties);
    }

    private static List<ConsumerRecord<String, byte[]>> consumeUntil(
            KafkaConsumer<String, byte[]> consumer,
            String topic,
            List<String> expectedKeys
    ) {
        List<ConsumerRecord<String, byte[]>> records = new ArrayList<>();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            for (ConsumerRecord<String, byte[]> record :
                    consumer.poll(Duration.ofMillis(250)).records(topic)) {
                if (expectedKeys.contains(record.key())) {
                    records.add(record);
                }
            }
            assertThat(records).hasSize(expectedKeys.size());
        });
        return records;
    }

    private static void awaitAssignment(KafkaConsumer<String, byte[]> consumer) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            consumer.poll(Duration.ofMillis(250));
            assertThat(consumer.assignment()).isNotEmpty();
        });
    }

    private static String topicName() {
        return "order-outbox-it-" + UUID.randomUUID().toString().replace("-", "");
    }
}
