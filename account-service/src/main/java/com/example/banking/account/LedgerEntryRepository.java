package com.example.banking.account;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    boolean existsByTransferReference(UUID transferReference);
    List<LedgerEntry> findByTransferReference(UUID transferReference);
    List<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId);
}
