package com.kjh.auth.account.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface LoginCredentialRepository extends JpaRepository<LoginCredentialEntity, Long> {
    boolean existsByLoginId(String loginId);

    @Query("""
            select credential.loginId from LoginCredentialEntity credential join credential.account account
            where account.email = :email and account.status = 'ACTIVE' and account.deletedAt is null
                and credential.passwordHash is not null and credential.passwordHash <> ''
                and credential.loginId <> ''
            """)
    Optional<String> findRecoverableLoginId(@Param("email") String email);

    @Query("""
            select account.uuid from LoginCredentialEntity credential join credential.account account
            where credential.loginId = :loginId and account.email = :email
                and account.status = 'ACTIVE' and account.deletedAt is null
                and credential.passwordHash is not null and credential.passwordHash <> ''
                and credential.loginId <> ''
            """)
    Optional<String> findPasswordResetAccount(@Param("loginId") String loginId, @Param("email") String email);

    @Query("""
            select new com.kjh.auth.account.adapter.out.mysql.LoginCredentialSnapshot(
                account.id, account.uuid, credential.passwordHash,
                account.matchesActiveStatus, account.deletedAt)
            from LoginCredentialEntity credential join credential.account account
            where credential.loginId = :loginId
            """)
    Optional<LoginCredentialSnapshot> findForLogin(@Param("loginId") String loginId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select credential from LoginCredentialEntity credential where credential.account.id = :accountId")
    Optional<LoginCredentialEntity> findByAccountIdForUpdate(@Param("accountId") Long accountId);
}
