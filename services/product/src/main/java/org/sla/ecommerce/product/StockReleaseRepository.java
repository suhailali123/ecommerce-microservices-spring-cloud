package org.sla.ecommerce.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReleaseRepository extends JpaRepository<StockRelease, String> {

    @Modifying
    @Query(value = """
            INSERT INTO stock_release (reference)
            VALUES (:reference)
            ON CONFLICT (reference) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("reference") String reference);
}
