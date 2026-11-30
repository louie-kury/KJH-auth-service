package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "phone_number", nullable = false, length = 30)
    private String phoneNumber;

    @Column(nullable = false, length = 20)
    private String gender;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Column(nullable = false, length = 255)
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

    protected AccountEntity() {
    }

    AccountEntity(CaregiverSignupCommand command, String uuid) {
        this.uuid = uuid;
        email = command.email().value();
        status = "ACTIVE";
        name = command.name();
        phoneNumber = command.phoneNumber();
        gender = command.gender().name();
        birthDate = command.birthDate();
        address = command.address();
        termsAgreed = true;
    }

    Long id() {
        return id;
    }

    String uuid() {
        return uuid;
    }

    boolean isEligible() {
        return "ACTIVE".equals(status) && deletedAt == null;
    }
}
