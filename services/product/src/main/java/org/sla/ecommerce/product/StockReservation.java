package org.sla.ecommerce.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "stock_reservation")
@Getter
@Setter
@NoArgsConstructor
public class StockReservation {

    @Id
    private String reference;

    @Column(name = "items_payload", nullable = false, columnDefinition = "text")
    private String itemsPayload;

    @Column(name = "result_payload", nullable = false, columnDefinition = "text")
    private String resultPayload;
}
