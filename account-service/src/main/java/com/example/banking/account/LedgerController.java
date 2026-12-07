package com.example.banking.account;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts/{accountId}/ledger")
public class LedgerController {
    private final AccountService accounts;
    private final LedgerEntryRepository entries;
    private final AccountOwnershipService ownership;

    public LedgerController(AccountService accounts, LedgerEntryRepository entries, AccountOwnershipService ownership) {
        this.accounts = accounts;
        this.entries = entries;
        this.ownership = ownership;
    }

    @GetMapping
    public List<LedgerEntry> getLedger(@PathVariable UUID accountId, @AuthenticationPrincipal Jwt jwt) {
        ownership.requireAccountOwner(accounts.get(accountId), jwt);
        return entries.findByAccountIdOrderByCreatedAtDesc(accountId);
    }
}
