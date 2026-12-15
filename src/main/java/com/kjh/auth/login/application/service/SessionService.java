package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.SessionInactiveException;
import com.kjh.auth.login.application.port.in.LogoutUseCase;
import com.kjh.auth.login.application.port.in.RefreshUseCase;
import com.kjh.auth.login.application.port.in.SessionCheckUseCase;
import com.kjh.auth.login.application.port.in.dto.RefreshResult;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import java.util.UUID;

public final class SessionService implements SessionCheckUseCase, LogoutUseCase, RefreshUseCase {
    private final SessionStorePort sessions;
    private final AccessTokenIssuer accessTokens;
    private final RefreshTokenGenerator refreshTokens;

    public SessionService(SessionStorePort sessions, AccessTokenIssuer accessTokens,
            RefreshTokenGenerator refreshTokens) {
        this.sessions = sessions;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
    }

    @Override
    public SessionStatus check(UUID accountId, UUID sessionId) {
        return sessions.check(accountId, sessionId);
    }

    @Override
    public void logout(String refreshToken) {
        sessions.logout(RefreshTokenGenerator.hash(refreshToken));
    }

    @Override
    public RefreshResult refresh(String refreshToken, UUID idempotencyKey) {
        String hash = RefreshTokenGenerator.hash(refreshToken);
        var session = sessions.find(hash)
                .orElseThrow(() -> new SessionInactiveException(SessionStatus.SESSION_INVALID));
        // Sign before rotating so a signing failure leaves the submitted token current.
        AccessTokenIssuer.IssuedAccessToken accessToken;
        try {
            accessToken = accessTokens.issue(session.accountId(), session.sessionId());
        } catch (AccessTokenIssuer.UnavailableException exception) {
            throw new LoginException(LoginException.Error.SERVICE_UNAVAILABLE, exception);
        }
        var next = refreshTokens.generate();
        String sealed;
        try {
            sealed = RefreshReplayCipher.seal(refreshToken,
                    new RefreshReplayCipher.Replay(accessToken.value(), next.value(), accessToken.expiresAt()));
        } catch (IllegalStateException exception) {
            throw new LoginException(LoginException.Error.SERVICE_UNAVAILABLE, exception);
        }
        var rotated = sessions.rotate(hash, next.hash(), RefreshTokenGenerator.hash(idempotencyKey.toString()),
                sealed);
        if (rotated.status() != SessionStatus.ACTIVE) {
            throw new SessionInactiveException(rotated.status());
        }
        if (rotated.replay() == null) {
            return new RefreshResult(accessToken.value(), next.value(), session.sessionId(),
                    accessToken.expiresAt(), session.expiresAt());
        }
        RefreshReplayCipher.Replay replay;
        try {
            replay = RefreshReplayCipher.open(refreshToken, rotated.replay());
        } catch (IllegalStateException exception) {
            throw new LoginException(LoginException.Error.SERVICE_UNAVAILABLE, exception);
        }
        return new RefreshResult(replay.accessToken(), replay.refreshToken(), session.sessionId(),
                replay.accessTokenExpiresAt(), session.expiresAt());
    }
}
