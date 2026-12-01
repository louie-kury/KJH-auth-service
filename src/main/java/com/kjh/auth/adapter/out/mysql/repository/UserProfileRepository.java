package com.kjh.auth.adapter.out.mysql.repository;

import com.kjh.auth.adapter.out.mysql.entity.UserProfileEntity;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfileEntity, Long> {
    boolean existsByNickname(String nickname);
}
