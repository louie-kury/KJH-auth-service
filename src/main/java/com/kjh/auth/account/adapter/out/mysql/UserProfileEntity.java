package com.kjh.auth.account.adapter.out.mysql;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.FetchType;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_profile")
public class UserProfileEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String nickname;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private AccountEntity account;

    @Column(name = "user_type", nullable = false, length = 20)
    private String userType;

    @Generated(event = EventType.INSERT, sql = "CURRENT_TIMESTAMP")
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE}, sql = "CURRENT_TIMESTAMP")
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    String nickname() {
        return nickname;
    }

    void updateNickname(String nickname) {
        this.nickname = nickname;
    }

    void withdraw() {
        nickname = "탈퇴한 회원";
    }

    protected UserProfileEntity() {
    }

    UserProfileEntity(AccountEntity account, String nickname, String userType) {
        this.account = account;
        this.nickname = nickname;
        this.userType = userType;
    }
}
