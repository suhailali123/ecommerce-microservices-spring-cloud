package org.sla.ecommerce.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReservationRepository extends JpaRepository<StockReservation, String> {

    @Modifying
    @Query(value = """
            INSERT INTO stock_reservation (reference, items_payload, result_payload)
            VALUES (:reference, :itemsPayload, '[]')
            ON CONFLICT (reference) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("reference") String reference,
            @Param("itemsPayload") String itemsPayload
    );

    @Modifying(clearAutomatically = true)
    @Query("""
            update StockReservation reservation
            set reservation.resultPayload = :resultPayload
            where reservation.reference = :reference
            """)
    int updateResult(
            @Param("reference") String reference,
            @Param("resultPayload") String resultPayload
    );
}
