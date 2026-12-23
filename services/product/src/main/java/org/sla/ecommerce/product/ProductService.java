package org.sla.ecommerce.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.exception.ProductPurchaseException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository repository;
    private final ProductMapper mapper;
    private final StockReservationRepository reservationRepository;
    private final StockReleaseRepository releaseRepository;
    private final ObjectMapper objectMapper;

    public Integer createProduct(ProductRequest request) {
        var product = mapper.toProduct(request);
        return repository.save(product).getId();
    }

    public ProductResponse findById(Integer id) {
        return repository.findById(id)
                .map(mapper::toProductResponse)
                .orElseThrow(() -> new EntityNotFoundException("Product not found with ID:: " + id));
    }

    public List<ProductResponse> findAll() {
        return repository.findAll()
                .stream()
                .map(mapper::toProductResponse)
                .collect(Collectors.toList());
    }

    @Transactional(rollbackFor = ProductPurchaseException.class)
    public List<ProductPurchaseResponse> purchaseProducts(
            String reference,
            List<ProductPurchaseRequest> request
    ) {
        if (reference != null && reference.isBlank()) {
            throw new IllegalArgumentException("Reservation reference must not be blank");
        }

        if (reference == null) {
            return decrementStock(request);
        }

        Optional<StockReservation> existing = reservationRepository.findById(reference);
        if (existing.isPresent()) {
            return deserializePurchaseResult(existing.get().getResultPayload());
        }

        List<ProductPurchaseRequest> reservationItems = request.stream()
                .sorted(Comparator.comparing(ProductPurchaseRequest::productId))
                .toList();
        int inserted = reservationRepository.insertIfAbsent(reference, serialize(reservationItems));
        if (inserted == 0) {
            StockReservation concurrentReservation = reservationRepository.findById(reference)
                    .orElseThrow(() -> new IllegalStateException(
                            "Stock reservation was not found after a duplicate reference"
                    ));
            return deserializePurchaseResult(concurrentReservation.getResultPayload());
        }

        List<ProductPurchaseResponse> purchasedProducts = decrementStock(request);
        int updated = reservationRepository.updateResult(reference, serialize(purchasedProducts));
        if (updated != 1) {
            throw new IllegalStateException("Could not save the stock reservation result");
        }
        return purchasedProducts;
    }

    @Transactional
    public void releaseProducts(ProductReleaseRequest request) {
        Optional<StockReservation> reservation = reservationRepository.findById(request.reference());
        if (reservation.isEmpty()) {
            return;
        }
        if (releaseRepository.existsById(request.reference())) {
            return;
        }

        List<ProductPurchaseRequest> reservedItems = deserializeItems(reservation.get().getItemsPayload());
        List<ProductPurchaseRequest> requestedItems = request.items().stream()
                .sorted(Comparator.comparing(ProductPurchaseRequest::productId))
                .toList();
        if (!reservedItems.equals(requestedItems)) {
            throw new IllegalArgumentException("Release items do not match the stock reservation");
        }

        if (releaseRepository.insertIfAbsent(request.reference()) == 0) {
            return;
        }
        for (ProductPurchaseRequest item : reservedItems) {
            if (repository.incrementStock(item.productId(), item.quantity()) == 0) {
                throw new EntityNotFoundException(
                        "Product not found with ID:: " + item.productId()
                );
            }
        }
    }

    private List<ProductPurchaseResponse> decrementStock(List<ProductPurchaseRequest> request) {
        var productIds = request
                .stream()
                .map(ProductPurchaseRequest::productId)
                .toList();

        var storedProducts = repository.findAllByIdInOrderById(productIds);
        if (productIds.size() != storedProducts.size()) {
            throw new ProductPurchaseException("One or more products does not exist");
        }

        var sortedRequest = request
                .stream()
                .sorted(Comparator.comparing(ProductPurchaseRequest::productId))
                .toList();

        var purchasedProducts = new ArrayList<ProductPurchaseResponse>();
        for (int i = 0; i < storedProducts.size(); i++) {
            var product = storedProducts.get(i);
            var productRequest = sortedRequest.get(i);

            if (repository.decrementStock(product.getId(), productRequest.quantity()) == 0) {
                throw new ProductPurchaseException(
                        "Insufficient stock quantity for product with ID:: " + productRequest.productId()
                );
            }

            purchasedProducts.add(mapper.toProductPurchaseResponse(product, productRequest.quantity()));
        }

        return purchasedProducts;
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize stock reservation data", ex);
        }
    }

    private List<ProductPurchaseResponse> deserializePurchaseResult(String resultPayload) {
        try {
            return objectMapper.readValue(resultPayload, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read the stored stock reservation result", ex);
        }
    }

    private List<ProductPurchaseRequest> deserializeItems(String itemsPayload) {
        try {
            return objectMapper.readValue(itemsPayload, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read the stored stock reservation items", ex);
        }
    }
}