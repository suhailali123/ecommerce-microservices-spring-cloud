package org.sla.ecommerce.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Integer> {

    List<Product> findAllByIdInOrderById(List<Integer> productIds);

    @Modifying
    @Transactional
    @Query("""
            update Product p
            set p.availableQuantity = p.availableQuantity - :quantity
            where p.id = :productId and p.availableQuantity >= :quantity
            """)
    int decrementStock(
            @Param("productId") Integer productId,
            @Param("quantity") double quantity
    );

    @Modifying
    @Transactional
    @Query("""
            update Product p
            set p.availableQuantity = p.availableQuantity + :quantity
            where p.id = :productId
            """)
    int incrementStock(
            @Param("productId") Integer productId,
            @Param("quantity") double quantity
    );
}