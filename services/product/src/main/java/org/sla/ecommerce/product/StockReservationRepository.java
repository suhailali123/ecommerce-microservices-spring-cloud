package org.sla.ecommerce.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReservationRepository extends JpaRepository<StockReservation, String> {

    @Modifying
    @Query(value = """
            INSERT INTO stock_reservation (reference, items_payload, result_payload)
            VALUES (:reference, '[]', '[]')
            ON CONFLICT (reference) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(@Param("reference") String reference);

    @Modifying
    @Query(value = """
            UPDATE stock_reservation
            SET items_payload = :itemsPayload, result_payload = :resultPayload
            WHERE reference = :reference
            """, nativeQuery = true)
    int storeResult(
            @Param("reference") String reference,
            @Param("itemsPayload") String itemsPayload,
            @Param("resultPayload") String resultPayload
    );
}
