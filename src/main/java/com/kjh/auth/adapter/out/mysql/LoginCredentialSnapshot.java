package com.kjh.auth.adapter.out.mysql;

import java.time.LocalDateTime;

public record LoginCredentialSnapshot(long accountId, String accountUuid, String passwordHash,
                                      boolean matchesActiveStatus, LocalDateTime deletedAt) {
    @Override
    public String toString() {
        return "LoginCredentialSnapshot[redacted]";
    }
}
