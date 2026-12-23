package org.sla.ecommerce.product;

import org.sla.ecommerce.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

import static org.springframework.http.HttpHeaders.CONTENT_TYPE;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@Service
public class ProductClient {

    @Value("${application.config.product-url}")
    private String productUrl;
    private final RestTemplate restTemplate;
    private final RestTemplate workerRestTemplate;

    public ProductClient(
            RestTemplate restTemplate,
            @Qualifier("workerRestTemplate") RestTemplate workerRestTemplate
    ) {
        this.restTemplate = restTemplate;
        this.workerRestTemplate = workerRestTemplate;
    }

    public List<PurchaseResponse> purchaseProducts(String reference, List<PurchaseRequest> requestBody) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CONTENT_TYPE, APPLICATION_JSON_VALUE);

        HttpEntity<List<PurchaseRequest>> requestEntity = new HttpEntity<>(requestBody, headers);
        ParameterizedTypeReference<List<PurchaseResponse>> responseType =
                new ParameterizedTypeReference<>() {};

        UriComponentsBuilder purchaseUrl = UriComponentsBuilder.fromUriString(productUrl + "/purchase");
        if (reference != null) {
            purchaseUrl.queryParam("reference", reference);
        }
        URI purchaseUri = purchaseUrl.encode().build().toUri();
        ResponseEntity<List<PurchaseResponse>> responseEntity = restTemplate.exchange(
                purchaseUri,
                POST,
                requestEntity,
                responseType
        );

        if (responseEntity.getStatusCode().isError()) {
            throw new BusinessException("An error occurred while processing the products purchase: " + responseEntity.getStatusCode());
        }
        return responseEntity.getBody();
    }

    public void releaseProducts(String reference, List<PurchaseRequest> items) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CONTENT_TYPE, APPLICATION_JSON_VALUE);
        HttpEntity<ProductReleaseRequest> requestEntity = new HttpEntity<>(
                new ProductReleaseRequest(reference, items),
                headers
        );

        ResponseEntity<Void> responseEntity = workerRestTemplate.exchange(
                productUrl + "/release",
                POST,
                requestEntity,
                Void.class
        );
        if (responseEntity.getStatusCode().isError()) {
            throw new BusinessException(
                    "An error occurred while processing the products release: " + responseEntity.getStatusCode()
            );
        }
    }

}