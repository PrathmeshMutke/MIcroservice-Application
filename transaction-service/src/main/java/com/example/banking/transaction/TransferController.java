package com.example.banking.transaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {
    private final TransferRecordService records;
    private final AccountServiceClient accountClient;
    private final TransferRepository transfers;

    public TransferController(TransferRecordService records, AccountServiceClient accountClient,
                              TransferRepository transfers) {
        this.records = records;
        this.accountClient = accountClient;
        this.transfers = transfers;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TransferResponse create(@Valid @RequestBody CreateTransferRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        if (!isAdmin(jwt) && !accountClient.ownerSubject(request.sourceAccountId()).equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Source account not found");
        }
        BankTransfer transfer;
        try {
            transfer = transfers.findByIdempotencyKey(request.idempotencyKey())
                .orElseGet(() -> records.createPending(new BankTransfer(request.idempotencyKey(),
                    request.sourceAccountId(), request.destinationAccountId(), request.amount(),
                    request.currency(), jwt.getSubject())));
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            transfer = transfers.findByIdempotencyKey(request.idempotencyKey()).orElseThrow(() -> concurrentDuplicate);
        }

        if (!transfer.getSourceAccountId().equals(request.sourceAccountId())
                || !transfer.getDestinationAccountId().equals(request.destinationAccountId())
                || transfer.getAmount().compareTo(request.amount()) != 0
                || !transfer.getCurrency().equalsIgnoreCase(request.currency())
                || !transfer.getCreatedBySubject().equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency key was already used for a different request");
        }

        if (transfer.getStatus() == TransferStatus.COMPLETED || transfer.getStatus() == TransferStatus.FAILED) {
            return TransferResponse.from(transfer);
        }

        try {
            accountClient.apply(transfer.getId(), transfer.getSourceAccountId(),
                    transfer.getDestinationAccountId(), transfer.getAmount(), transfer.getCurrency());
            return TransferResponse.from(records.complete(transfer.getId()));
        } catch (AccountServiceClient.AccountServiceRejectedException exception) {
            if (exception.getStatusCode() < 500) {
                return TransferResponse.from(records.fail(transfer.getId(), "Account service rejected the transfer"));
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Transfer remains pending; retry with the same idempotencyKey");
        } catch (ResourceAccessException | CallNotPermittedException
             | AccountServiceClient.AccountServiceUnavailableException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Transfer outcome is uncertain; retry with the same idempotencyKey");
        }
    }

    @GetMapping("/{id}")
    public TransferResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        BankTransfer transfer = records.get(id);
        if (!isAdmin(jwt) && !transfer.getCreatedBySubject().equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Transfer not found");
        }
        return TransferResponse.from(transfer);
    }

    private boolean isAdmin(Jwt jwt) {
        Object realmAccess = jwt.getClaims().get("realm_access");
        return realmAccess instanceof java.util.Map<?, ?> claims
                && claims.get("roles") instanceof java.util.Collection<?> roles
                && roles.contains("BANKING_ADMIN");
    }

    public record CreateTransferRequest(
            @NotNull UUID idempotencyKey,
            @NotNull UUID sourceAccountId,
            @NotNull UUID destinationAccountId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency) {}

    public record TransferResponse(UUID id, UUID sourceAccountId, UUID destinationAccountId,
                                   BigDecimal amount, String currency, TransferStatus status,
                                   String failureReason, Instant createdAt, Instant updatedAt) {
        static TransferResponse from(BankTransfer transfer) {
            return new TransferResponse(transfer.getId(), transfer.getSourceAccountId(),
                    transfer.getDestinationAccountId(), transfer.getAmount(), transfer.getCurrency(),
                    transfer.getStatus(), transfer.getFailureReason(), transfer.getCreatedAt(), transfer.getUpdatedAt());
        }
    }
}
