package com.kjh.auth.account.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public record Account(UUID uuid, Email email, String name, String phoneNumber, Gender gender,
                      LocalDate birthDate, String address, String status, boolean termsAgreed, String userType) {
    public static final String ACTIVE_STATUS = "ACTIVE";

    public static Account newCaregiver(Email email, String name, String phoneNumber, Gender gender,
                                       LocalDate birthDate, String address) {
        return new Account(UUID.randomUUID(), email, name, phoneNumber, gender, birthDate, address,
                ACTIVE_STATUS, true, "CAREGIVER");
    }

    public static boolean canLogin(boolean matchesActiveStatus, LocalDateTime deletedAt) {
        return matchesActiveStatus && deletedAt == null;
    }

    @Override
    public String toString() {
        return "Account[redacted]";
    }
}
