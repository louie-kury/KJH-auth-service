package com.kjh.auth.account.application.port.in.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Social accounts have no loginId, gender or birthDate; phoneNumber and address may be unregistered. */
public record MyAccountResult(UUID accountId, String loginId, String name, String phoneNumber, String email,
        String address, String gender, LocalDate birthDate) {
    @Override
    public String toString() {
        return "MyAccountResult[redacted]";
    }
}
