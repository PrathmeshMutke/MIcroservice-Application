package com.example.banking.transaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/funding")
@PreAuthorize("hasRole('BANKING_ADMIN')")
public class FundingController {
    private final AccountServiceClient accounts;

    public FundingController(AccountServiceClient accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public FundingReceipt fund(@Valid @RequestBody FundingRequest request) {
        accounts.deposit(request.reference(), request.accountId(), request.amount(), request.currency());
        return new FundingReceipt(request.reference(), request.accountId(), request.amount(),
                request.currency().toUpperCase(), "APPLIED");
    }

    public record FundingRequest(
            @NotNull UUID reference,
            @NotNull UUID accountId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency) {}

    public record FundingReceipt(UUID reference, UUID accountId, BigDecimal amount, String currency, String status) {}
}
