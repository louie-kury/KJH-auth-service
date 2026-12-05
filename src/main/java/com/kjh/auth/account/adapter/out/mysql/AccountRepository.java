package com.kjh.auth.account.adapter.out.mysql;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from AccountEntity account where account.uuid = :uuid")
    Optional<AccountEntity> findByUuidForUpdate(@Param("uuid") String uuid);

    @Query("select account from AccountEntity account where account.id > :afterId "
            + "and account.profileSetupStatus = 'PENDING' and account.status = 'ACTIVE' "
            + "and account.deletedAt is null order by account.id")
    List<AccountEntity> findPendingAfter(@Param("afterId") long afterId,
            Pageable page);

    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select account from AccountEntity account
            where account.id = :accountId
            """)
    Optional<AccountEntity> findByIdForUpdate(@Param("accountId") Long accountId);
}
