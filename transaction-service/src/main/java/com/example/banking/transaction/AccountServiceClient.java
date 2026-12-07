package com.example.banking.transaction;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

@Component
public class AccountServiceClient {
    private final RestClient client;

    public AccountServiceClient(RestClient.Builder builder,
                                OAuth2AuthorizedClientManager authorizedClientManager,
                                @Value("${services.account.base-url}") String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.client = builder.baseUrl(baseUrl).requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    var authorizedClient = authorizedClientManager.authorize(OAuth2AuthorizeRequest
                            .withClientRegistrationId("account-service")
                            .principal("banking-transaction-service")
                            .build());
                    if (authorizedClient == null) {
                        throw new IllegalStateException("Could not obtain account-service access token");
                    }
                    request.getHeaders().setBearerAuth(authorizedClient.getAccessToken().getTokenValue());
                    return execution.execute(request, body);
                })
                .build();
    }

    @Retry(name = "account-transfer")
    @CircuitBreaker(name = "account-transfer")
    public void apply(UUID reference, UUID sourceId, UUID destinationId, BigDecimal amount, String currency) {
        try {
            client.post().uri("/api/accounts/internal/transfers")
                    .body(new ApplyTransferRequest(reference, sourceId, destinationId, amount, currency))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            HttpStatusCode status = exception.getStatusCode();
            if (status.is5xxServerError()) {
                throw new AccountServiceUnavailableException("Account service returned a server error", exception);
            }
            throw new AccountServiceRejectedException(status.value(), exception.getResponseBodyAsString());
        }
    }

    public String ownerSubject(UUID accountId) {
        OwnerResponse response = client.get().uri("/api/accounts/internal/{id}/owner", accountId)
                .retrieve().body(OwnerResponse.class);
        if (response == null) throw new IllegalStateException("Account service returned an empty owner response");
        return response.ownerSubject();
    }

    @Retry(name = "account-transfer")
    @CircuitBreaker(name = "account-transfer")
    public void deposit(UUID reference, UUID accountId, BigDecimal amount, String currency) {
        try {
            client.post().uri("/api/accounts/internal/deposits")
                    .body(new DepositRequest(reference, accountId, amount, currency))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().is5xxServerError()) {
                throw new AccountServiceUnavailableException("Account service returned a server error", exception);
            }
            throw new AccountServiceRejectedException(exception.getStatusCode().value(),
                    exception.getResponseBodyAsString());
        }
    }

    public record ApplyTransferRequest(UUID reference, UUID sourceAccountId, UUID destinationAccountId,
                                       BigDecimal amount, String currency) {}
    public record OwnerResponse(String ownerSubject) {}
    public record DepositRequest(UUID reference, UUID accountId, BigDecimal amount, String currency) {}

    public static class AccountServiceRejectedException extends RuntimeException {
        private final int statusCode;

        public AccountServiceRejectedException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int getStatusCode() { return statusCode; }
    }

    public static class AccountServiceUnavailableException extends RuntimeException {
        public AccountServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
