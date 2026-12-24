package org.sla.ecommerce.compensation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.product.PurchaseRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CompensationTaskService {

    private final CompensationTaskRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueue(String reference, List<PurchaseRequest> items) {
        try {
            repository.insertPendingIfAbsent(reference, objectMapper.writeValueAsString(items));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize stock compensation items", ex);
        }
    }
}
