package org.sla.ecommerce.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ProductReleaseRequest(
        @NotBlank String reference,
        @NotEmpty List<@Valid ProductPurchaseRequest> items
) {
}
