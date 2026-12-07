package com.example.banking.account;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final LedgerEntryRepository ledger;

    public AccountService(AccountRepository accounts, LedgerEntryRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    @Transactional
    public Account create(UUID customerId, String currency, String ownerSubject) {
        return accounts.save(new Account(customerId, currency.toUpperCase(Locale.ROOT), ownerSubject));
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        return accounts.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    @Transactional
    public TransferResult applyTransfer(UUID reference, UUID sourceId, UUID destinationId,
                                        BigDecimal amount, String currency) {
        validateAmount(amount);
        if (sourceId.equals(destinationId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination must differ");
        }

        UUID firstId = sourceId.compareTo(destinationId) < 0 ? sourceId : destinationId;
        UUID secondId = sourceId.compareTo(destinationId) < 0 ? destinationId : sourceId;
        Account first = lock(firstId);
        Account second = lock(secondId);

        Account source = sourceId.equals(firstId) ? first : second;
        Account destination = destinationId.equals(firstId) ? first : second;
        if (!source.getCurrency().equalsIgnoreCase(currency)
            || !destination.getCurrency().equalsIgnoreCase(currency)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Transfer currency must match both account currencies");
        }

        var existingEntries = ledger.findByTransferReference(reference);
        if (!existingEntries.isEmpty()) {
            boolean matchingTransfer = existingEntries.size() == 2
                    && existingEntries.stream().anyMatch(entry -> entry.getAccountId().equals(sourceId)
                        && entry.getType() == LedgerEntryType.DEBIT && entry.getAmount().compareTo(amount) == 0)
                    && existingEntries.stream().anyMatch(entry -> entry.getAccountId().equals(destinationId)
                        && entry.getType() == LedgerEntryType.CREDIT && entry.getAmount().compareTo(amount) == 0);
            if (!matchingTransfer) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Transfer reference was used for another operation");
            }
            return result(sourceId.equals(firstId) ? first : second,
                    destinationId.equals(firstId) ? first : second, true);
        }

        try {
            source.debit(amount);
            destination.credit(amount);
        } catch (InsufficientFundsException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage());
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage());
        }

        accounts.save(source);
        accounts.save(destination);
        ledger.save(new LedgerEntry(reference, sourceId, LedgerEntryType.DEBIT, amount, source.getBalance()));
        ledger.save(new LedgerEntry(reference, destinationId, LedgerEntryType.CREDIT, amount, destination.getBalance()));
        return result(source, destination, false);
    }

    @Transactional
    public Account deposit(UUID reference, UUID accountId, BigDecimal amount, String currency) {
        validateAmount(amount);
        Account account = lock(accountId);
        if (!account.getCurrency().equalsIgnoreCase(currency)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Deposit currency must match account currency");
        }
        var existingEntries = ledger.findByTransferReference(reference);
        if (!existingEntries.isEmpty()) {
            boolean matchingDeposit = existingEntries.size() == 1
                    && existingEntries.getFirst().getAccountId().equals(accountId)
                    && existingEntries.getFirst().getType() == LedgerEntryType.CREDIT
                    && existingEntries.getFirst().getAmount().compareTo(amount) == 0;
            if (!matchingDeposit) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Deposit reference was used for another operation");
            }
            return account;
        }
        try {
            account.credit(amount);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage());
        }
        accounts.save(account);
        ledger.save(new LedgerEntry(reference, accountId, LedgerEntryType.CREDIT, amount, account.getBalance()));
        return account;
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be positive with at most two decimal places");
        }
    }

    private Account lock(UUID id) {
        return accounts.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found: " + id));
    }

    private TransferResult result(Account source, Account destination, boolean replayed) {
        return new TransferResult(source.getId(), source.getBalance(), destination.getId(),
                destination.getBalance(), replayed);
    }

    public record TransferResult(UUID sourceAccountId, BigDecimal sourceBalance,
                                 UUID destinationAccountId, BigDecimal destinationBalance, boolean replayed) {}
}
