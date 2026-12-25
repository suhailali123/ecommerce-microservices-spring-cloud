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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
            List<ProductPurchaseRequest> request,
            String requestedReference
    ) {
        String reference = requestedReference == null || requestedReference.isBlank()
                ? UUID.randomUUID().toString()
                : requestedReference;
        boolean created = reservationRepository.insertPendingIfAbsent(reference) == 1;
        StockReservation reservation = reservationRepository.findById(reference)
                .orElseThrow(() -> new IllegalStateException("Stock reservation was not persisted"));
        if (!created) {
            return readReservationResult(reservation.getResultPayload());
        }

        var productIds = request
                .stream()
                .map(ProductPurchaseRequest::productId)
                .toList();
        if (productIds.stream().distinct().count() != productIds.size()) {
            throw new ProductPurchaseException("A product may only appear once in a purchase request");
        }

        var storedProducts = repository.findAllByIdInOrderById(productIds);
        if (productIds.size() != storedProducts.size()) {
            throw new ProductPurchaseException("One or more products does not exist");
        }

        var sortedRequest = request.stream()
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

        try {
            int updated = reservationRepository.storeResult(
                    reference,
                    objectMapper.writeValueAsString(sortedRequest),
                    objectMapper.writeValueAsString(purchasedProducts)
            );
            if (updated != 1) {
                throw new IllegalStateException("Stock reservation result was not stored");
            }
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize stock reservation result", ex);
        }
        return purchasedProducts;
    }

    @Transactional
    public void releaseProducts(ProductReleaseRequest request) {
        StockReservation reservation = reservationRepository.findById(request.reference()).orElse(null);
        if (reservation == null) {
            return;
        }
        List<ProductPurchaseRequest> reservedItems;
        try {
            reservedItems = objectMapper.readValue(
                    reservation.getItemsPayload(),
                    new TypeReference<>() {}
            );
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read stock reservation request", ex);
        }
        Map<Integer, Double> expected = new HashMap<>();
        reservedItems.forEach(item -> expected.put(item.productId(), item.quantity()));
        Map<Integer, Double> supplied = new HashMap<>();
        request.items().forEach(item -> supplied.put(item.productId(), item.quantity()));
        if (!expected.equals(supplied)) {
            throw new ProductPurchaseException("Release items do not match the stock reservation");
        }

        if (releaseRepository.insertIfAbsent(request.reference()) == 0) {
            return;
        }
        for (ProductPurchaseRequest item : request.items()) {
            if (repository.incrementStock(item.productId(), item.quantity()) == 0) {
                throw new EntityNotFoundException("Product not found with ID:: " + item.productId());
            }
        }
    }

    private List<ProductPurchaseResponse> readReservationResult(String payload) {
        try {
            return objectMapper.readValue(payload, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read stock reservation result", ex);
        }
    }
}