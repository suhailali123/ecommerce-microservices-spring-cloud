package org.sla.ecommerce.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.support.SendResult;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderProducer {

    private static final String TOPIC_NAME = "order-topic";

    private final KafkaTemplate<String, OrderConfirmation> kafkaTemplate;

    public void sendOrderConfirmation(OrderConfirmation orderConfirmation) {
        String key = orderConfirmation.orderReference();
        log.info("Sending order confirmation to topic={} with key={}", TOPIC_NAME, key);

        Message<OrderConfirmation> message = MessageBuilder
                .withPayload(orderConfirmation)
                .setHeader(KafkaHeaders.TOPIC, TOPIC_NAME)
                .setHeader(KafkaHeaders.KEY, key)
                .build();

        CompletableFuture<SendResult<String, OrderConfirmation>> future = kafkaTemplate.send(message);
        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error(
                        "Failed to publish order confirmation to topic={} for orderReference={}",
                        TOPIC_NAME,
                        key,
                        ex
                );
                return;
            }
            var metadata = result.getRecordMetadata();
            log.info(
                    "Order confirmation delivered to topic={} partition={} offset={} for orderReference={}",
                    metadata.topic(),
                    metadata.partition(),
                    metadata.offset(),
                    key
            );
        });
    }
}