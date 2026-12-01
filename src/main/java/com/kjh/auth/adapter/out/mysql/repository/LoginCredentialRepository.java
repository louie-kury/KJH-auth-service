package com.kjh.auth.adapter.out.mysql.repository;

import com.kjh.auth.adapter.out.mysql.entity.LoginCredentialEntity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface LoginCredentialRepository extends JpaRepository<LoginCredentialEntity, Long> {
    boolean existsByLoginId(String loginId);

    @Query("""
            select new com.kjh.auth.adapter.out.mysql.repository.LoginCredentialSnapshot(
                account.id, account.uuid, credential.passwordHash,
                case when account.status = 'ACTIVE' and account.deletedAt is null then true else false end)
            from LoginCredentialEntity credential join credential.account account
            where credential.loginId = :loginId
            """)
    Optional<LoginCredentialSnapshot> findForLogin(@Param("loginId") String loginId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select credential from LoginCredentialEntity credential where credential.account.id = :accountId")
    Optional<LoginCredentialEntity> findByAccountIdForUpdate(@Param("accountId") Long accountId);
}
