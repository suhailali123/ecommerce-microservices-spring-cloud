package org.sla.ecommerce.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.notification.PaymentNotificationRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Testcontainers
@AutoConfigureMockMvc
@Import({org.sla.ecommerce.PaymentTestSecurityConfig.class, PaymentIdempotencyIT.KafkaTestConfiguration.class})
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "payment.notification.topic-template=payment-topic-{orderReference}"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PaymentIdempotencyIT {

    @TestConfiguration
    static class KafkaTestConfiguration {
        @Bean
        @Primary
        DefaultKafkaProducerFactory<String, PaymentNotificationRequest> testKafkaProducerFactory(
                @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers
        ) {
            return new DefaultKafkaProducerFactory<>(
                    Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers),
                    new StringSerializer(),
                    new JsonSerializer<>()
            );
        }

        @Bean
        KafkaTemplate<String, PaymentNotificationRequest> testKafkaTemplate(
                @Qualifier("testKafkaProducerFactory")
                ProducerFactory<String, PaymentNotificationRequest> producerFactory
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
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private PaymentService paymentService;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;
    private String topic;
    private String orderReference;

    @BeforeEach
    void cleanPayments() throws Exception {
        paymentRepository.deleteAll();
        orderReference = "ORD-" + UUID.randomUUID().toString().replace("-", "");
        topic = "payment-topic-" + orderReference;
        try (AdminClient admin = AdminClient.create(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers()
        ))) {
            try {
                admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1)))
                        .all().get();
            } catch (java.util.concurrent.ExecutionException ex) {
                if (!(ex.getCause() instanceof org.apache.kafka.common.errors.TopicExistsException)) {
                    throw ex;
                }
            }
        }
    }

    @Test
    void sameIdempotencyKeyReturnsSamePaymentAndEmitsOneNotification() throws Exception {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.subscribe(List.of(topic));
            awaitAssignment(consumer);

            int firstId = sendPayment(request(100, 1), "payment-key-1", 200);
            int secondId = sendPayment(request(100, 1), "payment-key-1", 200);

            assertThat(secondId).isEqualTo(firstId);
            assertThat(paymentRepository.count()).isEqualTo(1);
            assertThat(consumeUntil(consumer, topic, orderReference, 1)).hasSize(1);
        }
    }

    @Test
    void concurrentRequestsWithSameKeyCreateOnePaymentAndAllReturnItsId() {
        String body = request(55, 22);
        List<CompletableFuture<Integer>> calls = IntStream.range(0, 10)
                .mapToObj(index -> CompletableFuture.supplyAsync(() -> sendPayment(body, "concurrent-key", 200)))
                .toList();

        List<Integer> ids = calls.stream().map(CompletableFuture::join).toList();

        assertThat(ids).hasSize(10).doesNotContainNull();
        assertThat(ids).containsOnly(ids.get(0));
        assertThat(paymentRepository.count()).isEqualTo(1);
    }

    @Test
    void reusingKeyWithDifferentAmountReturnsConflictButSameAmountAndDifferentOrderReturnsOriginal() {
        int originalId = sendPayment(request(75, 12), "amount-bound-key", 200);

        sendPayment(request(76, 12), "amount-bound-key", 409);
        int sameAmountDifferentOrderId = sendPayment(request(75, 99), "amount-bound-key", 200);

        assertThat(sameAmountDifferentOrderId).isEqualTo(originalId);
        assertThat(paymentRepository.count()).isEqualTo(1);
    }

    @Test
    void notificationIsNotPublishedWhenPaymentTransactionRollsBack() throws Exception {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.subscribe(List.of(topic));
            awaitAssignment(consumer);

            new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> {
                        paymentService.createPayment(paymentRequest(30, 7), "rollback-key");
                        status.setRollbackOnly();
                    });

            assertThat(paymentRepository.findByIdempotencyKey("rollback-key")).isEmpty();
            await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                    assertThat(recordsForKey(consumer, topic, orderReference)).isEmpty()
            );
        }
    }

    private int sendPayment(String body, String key, int expectedStatus) {
        try {
            var response = mockMvc.perform(post("/api/v1/payments")
                            .with(jwt())
                            .header("Idempotency-Key", key)
                            .contentType("application/json")
                            .content(body))
                    .andReturn()
                    .getResponse();
            assertThat(response.getStatus()).isEqualTo(expectedStatus);
            return expectedStatus == 200 ? Integer.parseInt(response.getContentAsString()) : -1;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String request(int amount, int orderId) {
        try {
            return objectMapper.writeValueAsString(paymentRequest(amount, orderId));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private PaymentRequest paymentRequest(int amount, int orderId) {
        return new PaymentRequest(
                null,
                java.math.BigDecimal.valueOf(amount),
                PaymentMethod.CREDIT_CARD,
                orderId,
                orderReference,
                new Customer("customer-1", "Test", "User", "test@example.com")
        );
    }

    private KafkaConsumer<String, byte[]> consumer() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "payment-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        return new KafkaConsumer<>(properties);
    }

    private static void awaitAssignment(KafkaConsumer<String, byte[]> consumer) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            consumer.poll(Duration.ofMillis(250));
            assertThat(consumer.assignment()).isNotEmpty();
        });
    }

    private static List<ConsumerRecord<String, byte[]>> consumeUntil(
            KafkaConsumer<String, byte[]> consumer,
            String topic,
            String expectedKey,
            int expectedCount
    ) {
        List<ConsumerRecord<String, byte[]>> records = new ArrayList<>();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            for (ConsumerRecord<String, byte[]> record :
                    consumer.poll(Duration.ofMillis(250)).records(topic)) {
                if (expectedKey.equals(record.key())) {
                    records.add(record);
                }
            }
            assertThat(records).hasSize(expectedCount);
        });
        return records;
    }

    private static List<ConsumerRecord<String, byte[]>> recordsForKey(
            KafkaConsumer<String, byte[]> consumer,
            String topic,
            String expectedKey
    ) {
        List<ConsumerRecord<String, byte[]>> records = new ArrayList<>();
        for (ConsumerRecord<String, byte[]> record :
                consumer.poll(Duration.ofMillis(200)).records(topic)) {
            if (expectedKey.equals(record.key())) {
                records.add(record);
            }
        }
        return records;
    }
}
