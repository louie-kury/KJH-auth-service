package com.kjh.auth.adapter.out.mysql.repository;

import com.kjh.auth.adapter.out.mysql.entity.AccountEntity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {
    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select account from AccountEntity account
            where account.id = :accountId and account.status = 'ACTIVE' and account.deletedAt is null
            """)
    Optional<AccountEntity> findByIdForUpdate(@Param("accountId") Long accountId);
}
