package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.domain.BffSession;
import java.util.Optional;

public interface BffSessionUseCase {
    CreatedSession create(String accessToken, String refreshToken, BffSession.User user);

    Optional<BffSession> read(String sessionId);

    void delete(String sessionId);

    record CreatedSession(String sessionId, long expiresAt) {
        @Override
        public String toString() {
            return "CreatedSession[redacted]";
        }
    }
}
