package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;
import java.util.UUID;

public final class LoginFinalization {
    private final LoginCredentialCommit credentials;
    private final SessionStorePort sessions;

    public LoginFinalization(LoginCredentialCommit credentials, SessionStorePort sessions) {
        this.credentials = credentials;
        this.sessions = sessions;
    }

    public boolean complete(VerifiedCredentials verified, UUID sessionId, IssuedToken token) {
        try {
            if (!credentials.commit(new CommitRequest(verified.accountId(), verified.accountUuid(),
                    verified.verifiedPasswordHash(), verified.replacementPasswordHash()))) {
                throw new RejectedException();
            }
            return sessions.create(verified.accountUuid(), sessionId, token.hash(), token.expiresAt());
        } catch (LoginCredentialCommit.UnavailableException | SessionStorePort.UnavailableException exception) {
            throw new UnavailableException(exception);
        }
    }

    public static final class RejectedException extends RuntimeException {
    }

    public static final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
