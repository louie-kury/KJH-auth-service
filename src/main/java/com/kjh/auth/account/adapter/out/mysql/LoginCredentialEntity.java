package com.kjh.auth.account.adapter.out.mysql;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.LocalDateTime;

@Entity
@Table(name = "login_credential")
public class LoginCredentialEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private AccountEntity account;

    @Column(name = "login_id", nullable = false, length = 100)
    private String loginId;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Generated(event = EventType.INSERT, sql = "CURRENT_TIMESTAMP")
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE}, sql = "CURRENT_TIMESTAMP")
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected LoginCredentialEntity() {
    }

    LoginCredentialEntity(AccountEntity account, String loginId, String passwordHash) {
        this.account = account;
        this.loginId = loginId;
        this.passwordHash = passwordHash;
    }

    String loginId() {
        return loginId;
    }

    String passwordHash() {
        return passwordHash;
    }

    void withdraw(String uuid) {
        loginId = "deleted_" + uuid;
        passwordHash = null;
    }

    void updatePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }
}
