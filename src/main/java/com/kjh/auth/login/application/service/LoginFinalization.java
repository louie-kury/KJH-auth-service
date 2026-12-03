package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.login.application.port.out.RefreshTokenStore;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;

public final class LoginFinalization {
    private final LoginCredentialCommit credentials;
    private final RefreshTokenGenerator tokens;
    private final RefreshTokenStore tokenStore;

    public LoginFinalization(LoginCredentialCommit credentials, RefreshTokenGenerator tokens, RefreshTokenStore tokenStore) {
        this.credentials = credentials;
        this.tokens = tokens;
        this.tokenStore = tokenStore;
    }

    public IssuedToken complete(VerifiedCredentials verified) {
        try {
            if (!credentials.commit(new CommitRequest(verified.accountId(), verified.accountUuid(),
                    verified.verifiedPasswordHash(), verified.replacementPasswordHash()))) {
                throw new RejectedException();
            }
            IssuedToken token = tokens.generate();
            tokenStore.save(verified.accountUuid(), token.hash(), token.expiresAt());
            return token;
        } catch (LoginCredentialCommit.UnavailableException | RefreshTokenStore.UnavailableException exception) {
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
