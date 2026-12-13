package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.withdrawal.domain.WithdrawalRegion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "account")
public class AccountEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 36, columnDefinition = "char(36)")
    private String uuid;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "profile_setup_status", nullable = false, length = 20)
    private String profileSetupStatus = "PENDING";

    // Let MySQL apply the status column's collation in both login queries.
    @Formula("case when status = '" + Account.ACTIVE_STATUS
            + "' and profile_setup_status in ('COMPLETED', 'PENDING') then true else false end")
    private boolean matchesActiveStatus;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "phone_number", length = 30)
    private String phoneNumber;

    @Column(length = 20)
    private String gender;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(length = 255)
    private String address;

    @Column(name = "terms_agreed", nullable = false, columnDefinition = "tinyint(1)")
    private boolean termsAgreed;

    @Generated(event = EventType.INSERT, sql = "CURRENT_TIMESTAMP")
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE}, sql = "CURRENT_TIMESTAMP")
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "withdrawal_cleanup_pending", nullable = false)
    private boolean withdrawalCleanupPending;

    boolean withdrawn() {
        return "WITHDRAWN".equals(status) && deletedAt != null;
    }

    void withdraw(LocalDateTime now) {
        status = "WITHDRAWN";
        deletedAt = now;
        email = "deleted_" + uuid + "@deleted.invalid";
        name = "탈퇴한 회원";
        phoneNumber = "";
        address = WithdrawalRegion.retain(address);
        withdrawalCleanupPending = true;
    }

    void completeWithdrawalCleanup() {
        withdrawalCleanupPending = false;
    }

    void updatePersonalInfo(String name, String phoneNumber, String address) {
        if (name != null) {
            this.name = name;
        }
        if (phoneNumber != null) {
            this.phoneNumber = phoneNumber;
        }
        if (address != null) {
            this.address = address;
        }
    }

    protected AccountEntity() {
    }

    AccountEntity(String uuid, String email, String status, String name, String phoneNumber, String gender,
            LocalDate birthDate, String address, boolean termsAgreed) {
        this.uuid = uuid;
        this.email = email;
        this.status = status;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.gender = gender;
        this.birthDate = birthDate;
        this.address = address;
        this.termsAgreed = termsAgreed;
    }

    long id() {
        return id;
    }

    String email() {
        return email;
    }

    boolean activeForProfileSetup() {
        return Account.ACTIVE_STATUS.equals(status) && deletedAt == null;
    }

    ProfileSetupStatus profileSetupStatus() {
        return ProfileSetupStatus.valueOf(profileSetupStatus);
    }

    void updateProfileSetupStatus(ProfileSetupStatus status) {
        profileSetupStatus = status.name();
    }

    String uuid() {
        return uuid;
    }

    boolean matchesActiveStatus() {
        return matchesActiveStatus;
    }

    LocalDateTime deletedAt() {
        return deletedAt;
    }
}
