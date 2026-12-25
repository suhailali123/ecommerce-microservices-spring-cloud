package org.sla.ecommerce.compensation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CompensationTaskRepository extends JpaRepository<CompensationTask, String> {

    List<CompensationTask> findByStatus(CompensationTaskStatus status);

    @Query(value = """
            SELECT * FROM compensation_task
            WHERE status = 'PENDING'
              AND (next_attempt_at IS NULL OR next_attempt_at <= now())
            ORDER BY created_at
            LIMIT 50
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<CompensationTask> lockPendingBatch();

    @Modifying
    @Query(value = """
            INSERT INTO compensation_task
                (reference, items_payload, status, retry_count, created_at)
            VALUES
                (:reference, :itemsPayload, 'PENDING', 0, now())
            ON CONFLICT (reference) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(
            @Param("reference") String reference,
            @Param("itemsPayload") String itemsPayload
    );
}
