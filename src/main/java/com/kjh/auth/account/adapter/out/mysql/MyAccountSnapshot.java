package com.kjh.auth.account.adapter.out.mysql;

import java.time.LocalDate;

public record MyAccountSnapshot(String loginId, String name, String phoneNumber, String email, String address,
        String gender, LocalDate birthDate) {
    @Override
    public String toString() {
        return "MyAccountSnapshot[redacted]";
    }
}
