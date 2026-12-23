package org.sla.ecommerce.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Integer> {

    List<Product> findAllByIdInOrderById(List<Integer> productIds);

    @Modifying(clearAutomatically = true)
    @Query("""
            update Product p
            set p.availableQuantity = p.availableQuantity - :qty
            where p.id = :id and p.availableQuantity >= :qty
            """)
    int decrementStock(@Param("id") Integer id, @Param("qty") double qty);

    @Modifying(clearAutomatically = true)
    @Query("""
            update Product p
            set p.availableQuantity = p.availableQuantity + :qty
            where p.id = :id
            """)
    int incrementStock(@Param("id") Integer id, @Param("qty") double qty);
}