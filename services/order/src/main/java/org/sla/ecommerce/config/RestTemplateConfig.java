package org.sla.ecommerce.config;

import java.time.Duration;

import org.sla.ecommerce.security.WorkerOAuth2ClientInterceptor;
import org.springframework.context.annotation.Primary;
import org.sla.ecommerce.security.TokenRelay;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

@Configuration
public class RestTemplateConfig {

    @Bean
    @Primary
    public RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.getInterceptors().add((request, body, execution) -> {
            TokenRelay.currentToken()
                    .ifPresent(token -> request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + token));
            return execution.execute(request, body);
        });
        return restTemplate;
    }

    @Bean("workerRestTemplate")
    public RestTemplate workerRestTemplate(OAuth2AuthorizedClientManager authorizedClientManager) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.getInterceptors().add(new WorkerOAuth2ClientInterceptor(authorizedClientManager));
        return restTemplate;
    }
}