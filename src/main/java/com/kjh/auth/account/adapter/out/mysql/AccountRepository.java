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

    @Query("select coalesce(max(account.id), 0) from AccountEntity account "
            + "where account.profileSetupStatus = 'PENDING' and account.status = 'ACTIVE' "
            + "and account.deletedAt is null")
    long findPendingUpperId();

    @Query("select account from AccountEntity account where account.id > :afterId and account.id <= :upperId "
            + "and account.profileSetupStatus = 'PENDING' and account.status = 'ACTIVE' "
            + "and account.deletedAt is null order by account.id")
    List<AccountEntity> findPendingAfter(@Param("afterId") long afterId, @Param("upperId") long upperId,
            Pageable page);

    @Query("select coalesce(max(account.id), 0) from AccountEntity account "
            + "where account.withdrawalCleanupPending = true and account.status = 'WITHDRAWN'")
    long findWithdrawalUpperId();

    @Query("select account from AccountEntity account where account.withdrawalCleanupPending = true "
            + "and account.status = 'WITHDRAWN' and account.id > :afterId and account.id <= :upperId order by account.id")
    List<AccountEntity> findWithdrawalsAfter(@Param("afterId") long afterId, @Param("upperId") long upperId,
            Pageable page);

    boolean existsByEmail(String email);

    // Social-only accounts have no login_credential row, so loginId is null for them.
    @Query("""
            select new com.kjh.auth.account.adapter.out.mysql.MyAccountSnapshot(credential.loginId, account.name,
                account.phoneNumber, account.email, account.address, account.gender, account.birthDate)
            from AccountEntity account left join LoginCredentialEntity credential on credential.account = account
            where account.uuid = :uuid and account.status = 'ACTIVE' and account.deletedAt is null
            """)
    Optional<MyAccountSnapshot> findMyAccount(@Param("uuid") String uuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select account from AccountEntity account
            where account.id = :accountId
            """)
    Optional<AccountEntity> findByIdForUpdate(@Param("accountId") Long accountId);
}
