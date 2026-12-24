package org.sla.ecommerce.compensation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "compensation_task",
        indexes = @Index(
                name = "idx_compensation_task_status_attempt",
                columnList = "status, next_attempt_at, created_at"
        )
)
@Getter
@Setter
@NoArgsConstructor
public class CompensationTask {

    @Id
    private String reference;

    @Column(name = "items_payload", nullable = false, columnDefinition = "text")
    private String itemsPayload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CompensationTaskStatus status;

    @Column(nullable = false)
    private int retryCount;

    private LocalDateTime nextAttemptAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static CompensationTask pending(String reference, String itemsPayload) {
        CompensationTask task = new CompensationTask();
        task.reference = reference;
        task.itemsPayload = itemsPayload;
        task.status = CompensationTaskStatus.PENDING;
        task.retryCount = 0;
        return task;
    }

    @PrePersist
    void setCreatedAt() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
