package com.kjh.auth.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface LoginCredentialRepository extends JpaRepository<LoginCredentialEntity, Long> {
    boolean existsByLoginId(String loginId);

    @Query("select credential from LoginCredentialEntity credential join fetch credential.account where credential.loginId = :loginId")
    Optional<LoginCredentialEntity> findForLogin(@Param("loginId") String loginId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select credential from LoginCredentialEntity credential where credential.account.id = :accountId")
    Optional<LoginCredentialEntity> findByAccountIdForUpdate(@Param("accountId") Long accountId);
}
