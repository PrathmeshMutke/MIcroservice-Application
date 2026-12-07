package com.example.banking.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/accounts")
public class AccountController {
    private final AccountService service;
    private final AccountRepository accounts;
    private final AccountOwnershipService ownership;

    public AccountController(AccountService service, AccountRepository accounts, AccountOwnershipService ownership) {
        this.service = service;
        this.accounts = accounts;
        this.ownership = ownership;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest request,
                                  @AuthenticationPrincipal Jwt jwt) {
        String ownerSubject = ownership.resolveCustomerOwner(request.customerId(), jwt);
        return AccountResponse.from(service.create(request.customerId(), request.currency(), ownerSubject));
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        Account account = service.get(id);
        ownership.requireAccountOwner(account, jwt);
        return AccountResponse.from(account);
    }

    @GetMapping
    public List<AccountResponse> byCustomer(@RequestParam UUID customerId, @AuthenticationPrincipal Jwt jwt) {
        ownership.requireCustomerOwner(customerId, jwt);
        return accounts.findByCustomerIdOrderByCreatedAtDesc(customerId).stream()
                .map(AccountResponse::from).toList();
    }

    @PostMapping("/internal/transfers")
    @PreAuthorize("hasRole('BANKING_SERVICE')")
    public AccountService.TransferResult applyTransfer(@Valid @RequestBody ApplyTransferRequest request) {
        return service.applyTransfer(request.reference(), request.sourceAccountId(),
                request.destinationAccountId(), request.amount(), request.currency());
    }

    @PostMapping("/internal/deposits")
    @PreAuthorize("hasRole('BANKING_SERVICE')")
    public AccountResponse deposit(@Valid @RequestBody DepositRequest request) {
        return AccountResponse.from(service.deposit(request.reference(), request.accountId(),
                request.amount(), request.currency()));
    }

    @GetMapping("/internal/{id}/owner")
    @PreAuthorize("hasRole('BANKING_SERVICE')")
    public OwnerResponse owner(@PathVariable UUID id) {
        return new OwnerResponse(service.get(id).getOwnerSubject());
    }

    public record CreateAccountRequest(
            @NotNull UUID customerId,
            @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency) {}

    public record OwnerResponse(String ownerSubject) {}

    public record ApplyTransferRequest(
            @NotNull UUID reference,
            @NotNull UUID sourceAccountId,
            @NotNull UUID destinationAccountId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency) {}

    public record DepositRequest(
            @NotNull UUID reference,
            @NotNull UUID accountId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency) {}

    public record AccountResponse(UUID id, UUID customerId, BigDecimal balance, String currency,
                                  AccountStatus status, Instant createdAt) {
        static AccountResponse from(Account account) {
            return new AccountResponse(account.getId(), account.getCustomerId(), account.getBalance(),
                    account.getCurrency(), account.getStatus(), account.getCreatedAt());
        }
    }

}
