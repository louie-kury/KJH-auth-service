package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.in.LogoutUseCase;
import com.kjh.auth.login.application.port.in.SessionCheckUseCase;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import java.util.UUID;

public final class SessionService implements SessionCheckUseCase, LogoutUseCase {
    private final SessionStorePort sessions;

    public SessionService(SessionStorePort sessions) {
        this.sessions = sessions;
    }

    @Override
    public SessionStatus check(UUID accountId, UUID sessionId) {
        return sessions.check(accountId, sessionId);
    }

    @Override
    public void logout(String refreshToken) {
        sessions.logout(RefreshTokenGenerator.hash(refreshToken));
    }
}
