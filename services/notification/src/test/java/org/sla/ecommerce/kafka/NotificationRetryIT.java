package org.sla.ecommerce.kafka;

import jakarta.mail.MessagingException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.email.EmailService;
import org.sla.ecommerce.kafka.order.Customer;
import org.sla.ecommerce.kafka.order.OrderConfirmation;
import org.sla.ecommerce.kafka.payment.PaymentMethod;
import org.sla.ecommerce.notification.NotificationRepository;
import org.sla.ecommerce.notification.NotificationStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Testcontainers
@Import(NotificationRetryIT.KafkaTestConfiguration.class)
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.data.mongodb.auto-index-creation=true",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.kafka.consumer.properties.metadata.max.age.ms=1000",
        "notification.kafka.order-topic-pattern=^order-topic-it-[a-f0-9]{32}$"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationRetryIT {

    @TestConfiguration
    static class KafkaTestConfiguration {
        @Bean
        @Primary
        DefaultKafkaProducerFactory<Object, Object> testKafkaProducerFactory(
                @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers
        ) {
            return new DefaultKafkaProducerFactory<>(
                    Map.of(
                            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class
                    )
            );
        }

        @Bean
        KafkaTemplate<Object, Object> testKafkaTemplate(
                @Qualifier("testKafkaProducerFactory")
                ProducerFactory<Object, Object> producerFactory
        ) {
            return new KafkaTemplate<>(producerFactory);
        }
    }

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo =
            new MongoDBContainer(DockerImageName.parse("mongo:7.0"));

    @Container
    static final KafkaContainer kafka =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.5.0"))
                    .withStartupTimeout(Duration.ofSeconds(120));

    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    private KafkaTemplate<Object, Object> kafkaTemplate;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private MongoTemplate mongoTemplate;
    @MockitoBean
    private EmailService emailService;
    private String sourceTopic;
    private String dltTopic;

    @BeforeEach
    void clearNotificationsAndEnsureTopics() throws Exception {
        notificationRepository.deleteAll();
        mongoTemplate.dropCollection("processed_events");
        sourceTopic = "order-topic-it-" + UUID.randomUUID().toString().replace("-", "");
        dltTopic = sourceTopic + ".DLT";
        try (AdminClient admin = admin()) {
            admin.createTopics(List.of(
                    new NewTopic(sourceTopic, 1, (short) 1),
                    new NewTopic(dltTopic, 1, (short) 1)
            )).all().get();
        }
    }

    @Test
    void malformedOrderJsonIsDeadLetteredAndConsumerGroupCatchesUp() throws Exception {
        try (KafkaConsumer<String, byte[]> dltConsumer = dltConsumer()) {
            dltConsumer.subscribe(List.of(dltTopic));
            awaitAssignment(dltConsumer);
            awaitConsumerReady("orderGroup", sourceTopic);

            String key = "malformed-" + UUID.randomUUID();
            sendMalformedOrder(sourceTopic, key);

            assertThat(consumeUntil(dltConsumer, dltTopic, key)).hasSize(1);
            awaitConsumerGroupCaughtUp("orderGroup", sourceTopic);
        }
    }

    @Test
    void emailFailuresRetryThreeTimesThenDeadLetterTheMessage() throws Exception {
        String reference = "ORD-EMAIL-FAIL-" + UUID.randomUUID();
        doThrow(new MessagingException("mail service unavailable"))
                .when(emailService).sendOrderConfirmationEmail(
                        anyString(), anyString(), any(), anyString(), anyList()
                );

        try (KafkaConsumer<String, byte[]> dltConsumer = dltConsumer()) {
            dltConsumer.subscribe(List.of(dltTopic));
            awaitAssignment(dltConsumer);
            awaitConsumerReady("orderGroup", sourceTopic);

            kafkaTemplate.send(sourceTopic, reference, order(reference, false)).get();

            assertThat(consumeUntil(dltConsumer, dltTopic, reference)).hasSize(1);
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                    verify(emailService, times(4)).sendOrderConfirmationEmail(
                            anyString(), anyString(), any(), eq(reference), anyList()
                    )
            );
        }
        assertThat(notificationRepository.findByDedupKey("ORDER_CONFIRMATION:" + reference))
                .get()
                .extracting(notification -> notification.getStatus())
                .isEqualTo(NotificationStatus.RECEIVED);
    }

    @Test
    void nullPointerExceptionIsDeadLetteredWithoutEmailRetry() throws Exception {
        String reference = "ORD-NPE-" + UUID.randomUUID();
        try (KafkaConsumer<String, byte[]> dltConsumer = dltConsumer()) {
            dltConsumer.subscribe(List.of(dltTopic));
            awaitAssignment(dltConsumer);
            awaitConsumerReady("orderGroup", sourceTopic);

            kafkaTemplate.send(sourceTopic, reference, order(reference, true)).get();

            assertThat(consumeUntil(dltConsumer, dltTopic, reference)).hasSize(1);
        }
        verifyNoInteractions(emailService);
    }

    @Test
    void illegalArgumentExceptionIsDeadLetteredWithoutRetry() throws Exception {
        String reference = "ORD-IAE-" + UUID.randomUUID();
        doThrow(new IllegalArgumentException("invalid mail input"))
                .when(emailService).sendOrderConfirmationEmail(
                        anyString(), anyString(), any(), eq(reference), anyList()
                );

        try (KafkaConsumer<String, byte[]> dltConsumer = dltConsumer()) {
            dltConsumer.subscribe(List.of(dltTopic));
            awaitAssignment(dltConsumer);
            awaitConsumerReady("orderGroup", sourceTopic);

            kafkaTemplate.send(sourceTopic, reference, order(reference, false)).get();

            assertThat(consumeUntil(dltConsumer, dltTopic, reference)).hasSize(1);
        }
        verify(emailService, times(1)).sendOrderConfirmationEmail(
                anyString(), anyString(), any(), eq(reference), anyList()
        );
    }

    @Test
    void dedupKeyHasSparseUniqueMongoIndex() {
        var index = mongoTemplate.indexOps("notification").getIndexInfo().stream()
                .filter(info -> info.getIndexFields().stream()
                        .anyMatch(field -> field.getKey().equals("dedupKey")))
                .findFirst()
                .orElseThrow();

        assertThat(index.isUnique()).isTrue();
        assertThat(index.isSparse()).isTrue();
    }

    private void sendMalformedOrder(String topic, String key) throws Exception {
        Properties properties = new Properties();
        properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
                org.apache.kafka.common.serialization.ByteArraySerializer.class.getName());
        try (var producer = new org.apache.kafka.clients.producer.KafkaProducer<String, byte[]>(properties)) {
            producer.send(new org.apache.kafka.clients.producer.ProducerRecord<>(
                    topic, key, "{not-json".getBytes(java.nio.charset.StandardCharsets.UTF_8)
            )).get();
        }
    }

    private static OrderConfirmation order(String reference, boolean missingCustomer) {
        return new OrderConfirmation(
                reference,
                BigDecimal.TEN,
                PaymentMethod.CREDIT_CARD,
                missingCustomer ? null : new Customer("customer-1", "Test", "User", "test@example.com"),
                List.of()
        );
    }

    private KafkaConsumer<String, byte[]> dltConsumer() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "notification-dlt-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        return new KafkaConsumer<>(properties);
    }

    private static void awaitAssignment(KafkaConsumer<String, byte[]> consumer) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            consumer.poll(Duration.ofMillis(200));
            assertThat(consumer.assignment()).isNotEmpty();
        });
    }

    private static List<ConsumerRecord<String, byte[]>> consumeUntil(
            KafkaConsumer<String, byte[]> consumer,
            String topic,
            String expectedKey
    ) {
        List<ConsumerRecord<String, byte[]>> records = new ArrayList<>();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            for (ConsumerRecord<String, byte[]> record :
                    consumer.poll(Duration.ofMillis(250)).records(topic)) {
                if (expectedKey.equals(record.key())) {
                    records.add(record);
                }
            }
            assertThat(records).hasSize(1);
        });
        return records;
    }

    private void awaitConsumerReady(String groupId, String topic) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            try (AdminClient admin = admin()) {
                var group = admin.describeConsumerGroups(List.of(groupId))
                        .describedGroups().get(groupId).get();
                assertThat(group.members().stream()
                        .flatMap(member -> member.assignment().topicPartitions().stream())
                        .anyMatch(partition -> partition.topic().equals(topic)))
                        .isTrue();
            }
        });
    }

    private void awaitConsumerGroupCaughtUp(String groupId, String topic) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            try (AdminClient admin = admin()) {
                TopicPartition partition = new TopicPartition(topic, 0);
                var committed = admin.listConsumerGroupOffsets(groupId)
                        .partitionsToOffsetAndMetadata().get().get(partition);
                long endOffset = admin.listOffsets(Map.of(partition, OffsetSpec.latest()))
                        .all().get().get(partition).offset();
                assertThat(committed).isNotNull();
                assertThat(committed.offset()).isEqualTo(endOffset);
            }
        });
    }

    private AdminClient admin() {
        return AdminClient.create(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafka.getBootstrapServers()
        ));
    }
}
