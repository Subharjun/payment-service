package com.subharjun.paymentservice.repository;

import com.subharjun.paymentservice.domain.Account;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    boolean existsByAccountNumber(String accountNumber);

    /**
     * Reads an account under a row-level write lock (issues {@code SELECT ... FOR UPDATE}).
     *
     * <p>Required for transfers. Without it two concurrent transfers out of the same account can
     * both read a balance of 100, both decide 80 is affordable, and both commit — leaving the
     * account at -60. The lock serialises them so the second one sees the first one's result.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);
}
