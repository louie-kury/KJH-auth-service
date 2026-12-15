package com.kjh.auth.login.application.port.in.dto;

import java.time.Instant;
import java.util.UUID;

public record RefreshResult(String accessToken, String refreshToken, UUID sessionId, Instant accessTokenExpiresAt,
        Instant sessionExpiresAt) {
    @Override
    public String toString() {
        return "RefreshResult[]";
    }
}
