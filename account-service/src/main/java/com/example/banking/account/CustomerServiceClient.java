package com.example.banking.account;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Component
public class CustomerServiceClient {
    private final RestClient client;

    public CustomerServiceClient(RestClient.Builder builder, OAuth2AuthorizedClientManager authorizedClients,
                                 @Value("${services.customer.base-url}") String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        client = builder.baseUrl(baseUrl).requestFactory(requestFactory).requestInterceptor((request, body, execution) -> {
            var authorized = authorizedClients.authorize(OAuth2AuthorizeRequest
                    .withClientRegistrationId("customer-service")
                    .principal("banking-account-service")
                    .build());
            if (authorized == null) throw new IllegalStateException("Could not obtain customer-service token");
            request.getHeaders().setBearerAuth(authorized.getAccessToken().getTokenValue());
            return execution.execute(request, body);
        }).build();
    }

    public String ownerSubject(java.util.UUID customerId) {
        OwnerResponse response = client.get().uri("/api/customers/internal/{id}/owner", customerId)
                .retrieve().body(OwnerResponse.class);
        if (response == null) throw new IllegalStateException("Customer service returned an empty owner response");
        return response.ownerSubject();
    }

    public record OwnerResponse(String ownerSubject) {}
}
