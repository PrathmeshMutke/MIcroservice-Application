package com.example.banking.transaction;

import java.util.UUID;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<BankTransfer, UUID> {
	Optional<BankTransfer> findByIdempotencyKey(UUID idempotencyKey);
}
