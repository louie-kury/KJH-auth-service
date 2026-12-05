package com.kjh.auth.account.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserProfileRepository extends JpaRepository<UserProfileEntity, Long> {
    Optional<UserProfileEntity> findByAccountUuid(String uuid);

    boolean existsByNickname(String nickname);
}
