package org.sla.ecommerce.notification;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface NotificationRepository extends MongoRepository<Notification, String> {

    boolean existsByDedupKey(String dedupKey);

    Optional<Notification> findByDedupKey(String dedupKey);
}