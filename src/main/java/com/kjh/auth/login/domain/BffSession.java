package com.kjh.auth.login.domain;

import java.util.Objects;
import java.util.UUID;

public record BffSession(String accessToken, String refreshToken, long expiresAt, User user) {
    public BffSession {
        Objects.requireNonNull(accessToken);
        Objects.requireNonNull(refreshToken);
        Objects.requireNonNull(user);
        if (accessToken.isEmpty() || refreshToken.isEmpty() || expiresAt <= 0) {
            throw new IllegalArgumentException("Invalid BFF session");
        }
    }

    @Override
    public String toString() {
        return "BffSession[redacted]";
    }

    public record User(UUID id, String email, String name, String profileImageUrl) {
        public User {
            Objects.requireNonNull(id);
            Objects.requireNonNull(email);
            Objects.requireNonNull(name);
            Objects.requireNonNull(profileImageUrl);
        }

        @Override
        public String toString() {
            return "User[redacted]";
        }
    }
}
