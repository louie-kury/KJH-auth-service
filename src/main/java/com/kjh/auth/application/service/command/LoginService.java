package com.kjh.auth.application.service.command;

import com.kjh.auth.application.exception.LoginException;
import com.kjh.auth.application.exception.LoginException.Error;
import com.kjh.auth.application.port.in.command.LoginUseCase;
import com.kjh.auth.application.port.in.dto.LoginCommand;
import com.kjh.auth.application.port.in.dto.LoginResult;
import com.kjh.auth.application.port.out.AccessTokenIssuer;
import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.application.port.out.LoginRateLimiter;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.application.service.command.RefreshTokenGenerator.IssuedToken;

public final class LoginService implements LoginUseCase {
    private final LoginRateLimiter rateLimiter;
    private final LoginCredentialVerifier credentials;
    private final AccessTokenIssuer accessTokens;
    private final LoginFinalization finalization;

    public LoginService(LoginRateLimiter rateLimiter, LoginCredentialVerifier credentials,
            AccessTokenIssuer accessTokens, LoginFinalization finalization) {
        this.rateLimiter = rateLimiter;
        this.credentials = credentials;
        this.accessTokens = accessTokens;
        this.finalization = finalization;
    }

    @Override
    public void countRequest(String clientIp) {
        try {
            long retryAfter = rateLimiter.retryAfterSeconds(clientIp);
            if (retryAfter > 0) {
                throw new LoginException(retryAfter);
            }
        } catch (LoginRateLimiter.UnavailableException exception) {
            throw new LoginException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public LoginResult authenticate(LoginCommand command) {
        try {
            VerifiedCredentials verified = credentials.verify(command.loginId(), command.password())
                    .orElseThrow(() -> new LoginException(Error.INVALID_CREDENTIALS));
            String accessToken = accessTokens.issue(verified.accountUuid());
            IssuedToken refreshToken = finalization.complete(verified);
            return new LoginResult(accessToken, refreshToken.value());
        } catch (LoginFinalization.RejectedException exception) {
            throw new LoginException(Error.INVALID_CREDENTIALS, exception);
        } catch (LoginCredentialLookup.UnavailableException | AccessTokenIssuer.UnavailableException
                | LoginFinalization.UnavailableException exception) {
            throw new LoginException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
