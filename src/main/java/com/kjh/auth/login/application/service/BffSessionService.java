package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.in.BffSessionUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier.InvalidAccessTokenException;
import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.BffSession;
import com.kjh.auth.login.domain.SessionStatus;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;

public final class BffSessionService implements BffSessionUseCase {
    private final AccessTokenVerifier tokens;
    private final SessionStorePort authSessions;
    private final BffSessionStorePort bffSessions;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public BffSessionService(AccessTokenVerifier tokens, SessionStorePort authSessions,
            BffSessionStorePort bffSessions, Clock clock) {
        this.tokens = tokens;
        this.authSessions = authSessions;
        this.bffSessions = bffSessions;
        this.clock = clock;
    }

    @Override
    public CreatedSession create(String accessToken, String refreshToken, BffSession.User user) {
        var identity = tokens.verify(accessToken);
        requireActive(identity, user);
        long expiresAt = identity.expiresAt().getEpochSecond();
        if (expiresAt <= clock.instant().getEpochSecond()) {
            throw new InvalidAccessTokenException();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var session = new BffSession(accessToken, refreshToken, expiresAt, user);
        if (!bffSessions.create(RefreshTokenGenerator.hash(id), session)) {
            throw new BffSessionStorePort.UnavailableException();
        }
        return new CreatedSession(id, expiresAt);
    }

    @Override
    public Optional<BffSession> read(String sessionId) {
        var stored = bffSessions.read(RefreshTokenGenerator.hash(sessionId));
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        var session = stored.get();
        try {
            var identity = tokens.verify(session.accessToken());
            requireActive(identity, session.user());
            if (session.expiresAt() <= clock.instant().getEpochSecond()
                    || session.expiresAt() != identity.expiresAt().getEpochSecond()) {
                return Optional.empty();
            }
            return stored;
        } catch (InvalidAccessTokenException exception) {
            return Optional.empty();
        }
    }

    @Override
    public void delete(String sessionId) {
        bffSessions.delete(RefreshTokenGenerator.hash(sessionId));
    }

    private void requireActive(AccessTokenVerifier.Identity identity, BffSession.User user) {
        if (!identity.accountId().equals(user.id())
                || authSessions.check(identity.accountId(), identity.sessionId()) != SessionStatus.ACTIVE) {
            throw new InvalidAccessTokenException();
        }
    }
}
