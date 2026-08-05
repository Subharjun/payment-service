package com.subharjun.paymentservice.repository;

import com.subharjun.paymentservice.domain.Transfer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    List<Transfer> findBySourceAccountIdOrderByCreatedAtDesc(UUID sourceAccountId);
}
