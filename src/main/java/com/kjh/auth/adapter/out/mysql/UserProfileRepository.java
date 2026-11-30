package com.kjh.auth.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfileEntity, Long> {
    boolean existsByNickname(String nickname);
}
