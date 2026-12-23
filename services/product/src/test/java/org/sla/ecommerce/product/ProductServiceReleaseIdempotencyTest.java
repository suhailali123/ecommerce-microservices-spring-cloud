package org.sla.ecommerce.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceReleaseIdempotencyTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductMapper productMapper;

    @Mock
    private StockReservationRepository reservationRepository;

    @Mock
    private StockReleaseRepository releaseRepository;

    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(
                productRepository,
                productMapper,
                reservationRepository,
                releaseRepository,
                new ObjectMapper()
        );
    }

    @Test
    void repeatedReleaseForReferenceRestoresStockOnlyOnce() {
        String reference = "order-release-idempotency-test";
        ProductReleaseRequest request = new ProductReleaseRequest(
                reference,
                java.util.List.of(new ProductPurchaseRequest(27, 2.0))
        );
        StockReservation reservation = new StockReservation();
        reservation.setReference(reference);
        reservation.setItemsPayload("[{\"productId\":27,\"quantity\":2.0}]");

        when(reservationRepository.findById(reference)).thenReturn(Optional.of(reservation));
        when(releaseRepository.existsById(reference)).thenReturn(false, true);
        when(releaseRepository.insertIfAbsent(reference)).thenReturn(1);
        when(productRepository.incrementStock(27, 2.0)).thenReturn(1);

        productService.releaseProducts(request);
        productService.releaseProducts(request);

        verify(releaseRepository, times(1)).insertIfAbsent(reference);
        verify(productRepository, times(1)).incrementStock(27, 2.0);
    }
}
