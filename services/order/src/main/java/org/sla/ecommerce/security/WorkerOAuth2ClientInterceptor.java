package org.sla.ecommerce.security;

import lombok.RequiredArgsConstructor;
import org.sla.ecommerce.exception.WorkerTokenAcquisitionException;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

import java.io.IOException;

@RequiredArgsConstructor
public class WorkerOAuth2ClientInterceptor implements ClientHttpRequestInterceptor {

    private final OAuth2AuthorizedClientManager authorizedClientManager;

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        var authorizeRequest = OAuth2AuthorizeRequest
                .withClientRegistrationId("order-service-worker")
                .principal("order-service-worker")
                .build();
        OAuth2AuthorizedClient authorizedClient;
        try {
            authorizedClient = authorizedClientManager.authorize(authorizeRequest);
        } catch (RuntimeException ex) {
            throw new WorkerTokenAcquisitionException(ex);
        }
        if (authorizedClient == null) {
            throw new WorkerTokenAcquisitionException();
        }

        request.getHeaders().setBearerAuth(authorizedClient.getAccessToken().getTokenValue());
        return execution.execute(request, body);
    }
}
