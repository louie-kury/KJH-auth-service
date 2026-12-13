package com.kjh.auth.account.application.service;

import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.exception.MyAccountException.Error;
import com.kjh.auth.account.application.port.in.MyAccountUseCase;
import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.out.MyAccountStorePort;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;

public final class MyAccountService implements MyAccountUseCase {
    private final AccessTokenVerifier tokens;
    private final SessionStorePort sessions;
    private final MyAccountStorePort accounts;

    public MyAccountService(AccessTokenVerifier tokens, SessionStorePort sessions, MyAccountStorePort accounts) {
        this.tokens = tokens;
        this.sessions = sessions;
        this.accounts = accounts;
    }

    @Override
    public MyAccountResult find(String accessToken) {
        var identity = authenticate(accessToken);
        return accounts.findActive(identity.accountId())
                .orElseThrow(() -> new MyAccountException(Error.AUTHENTICATION_REQUIRED));
    }

    @Override
    public MyAccountResult update(String accessToken, UpdateMyAccountCommand command) {
        var identity = authenticate(accessToken);
        return accounts.updateActive(identity.accountId(), command);
    }

    private AccessTokenVerifier.Identity authenticate(String accessToken) {
        AccessTokenVerifier.Identity identity;
        try {
            identity = tokens.verify(accessToken);
        } catch (AccessTokenVerifier.InvalidAccessTokenException exception) {
            throw new MyAccountException(Error.AUTHENTICATION_REQUIRED, exception);
        }
        try {
            // A logged-out or replaced session must not read account data with a still-unexpired JWT.
            if (sessions.check(identity.accountId(), identity.sessionId()) != SessionStatus.ACTIVE) {
                throw new MyAccountException(Error.AUTHENTICATION_REQUIRED);
            }
        } catch (SessionStorePort.UnavailableException exception) {
            throw new MyAccountException(Error.SERVICE_UNAVAILABLE, exception);
        }
        return identity;
    }
}
