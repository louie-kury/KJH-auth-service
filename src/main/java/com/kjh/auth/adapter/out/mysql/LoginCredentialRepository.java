package com.kjh.auth.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LoginCredentialRepository extends JpaRepository<LoginCredentialEntity, Long> {
    boolean existsByLoginId(String loginId);

    @Query("select credential from LoginCredentialEntity credential join fetch credential.account where credential.loginId = :loginId")
    Optional<LoginCredentialEntity> findForLogin(@Param("loginId") String loginId);
}
