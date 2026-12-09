package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.LoginException.Error;
import com.kjh.auth.login.application.port.in.LoginUseCase;
import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.in.dto.LoginResult;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;
import java.util.UUID;

public final class LoginService implements LoginUseCase {
    private final LoginCredentialVerifier credentials;
    private final AccessTokenIssuer accessTokens;
    private final LoginFinalization finalization;
    private final RefreshTokenGenerator refreshTokens;

    public LoginService(LoginCredentialVerifier credentials,
            AccessTokenIssuer accessTokens, LoginFinalization finalization, RefreshTokenGenerator refreshTokens) {
        this.credentials = credentials;
        this.accessTokens = accessTokens;
        this.finalization = finalization;
        this.refreshTokens = refreshTokens;
    }

    @Override
    public LoginResult authenticate(LoginCommand command) {
        try {
            VerifiedCredentials verified = credentials.verify(command.loginId(), command.password())
                    .orElseThrow(() -> new LoginException(Error.INVALID_CREDENTIALS));
            UUID sessionId = UUID.randomUUID();
            var accessToken = accessTokens.issue(verified.accountUuid(), sessionId);
            IssuedToken refreshToken = refreshTokens.generate();
            boolean replaced = finalization.complete(verified, sessionId, refreshToken);
            return new LoginResult(accessToken.value(), refreshToken.value(), sessionId, accessToken.expiresAt(),
                    refreshToken.expiresAt(), replaced);
        } catch (LoginFinalization.RejectedException exception) {
            throw new LoginException(Error.INVALID_CREDENTIALS, exception);
        } catch (LoginCredentialLookup.UnavailableException | AccessTokenIssuer.UnavailableException
                | LoginFinalization.UnavailableException exception) {
            throw new LoginException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
