package com.kjh.auth.login.application.port.in.dto;

import java.time.Instant;
import java.util.UUID;

public record LoginResult(String accessToken, String refreshToken, UUID sessionId, Instant accessTokenExpiresAt,
        Instant sessionExpiresAt, boolean replacedPreviousSession) {
    @Override
    public String toString() {
        return "LoginResult[]";
    }
}
