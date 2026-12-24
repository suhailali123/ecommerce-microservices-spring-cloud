package org.sla.ecommerce.product;

import java.util.List;

public record ProductReleaseRequest(String reference, List<PurchaseRequest> items) {
}
