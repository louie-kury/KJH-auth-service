package com.kjh.auth.withdrawal.application.service;

import com.kjh.auth.account.domain.PasswordNormalization;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.in.WithdrawAccountUseCase;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;

import java.time.Clock;
import java.time.Duration;

public final class WithdrawalService implements WithdrawAccountUseCase {
    /** Social accounts have no password; a recent login proves the user is present. */
    static final Duration SOCIAL_REAUTHENTICATION_WINDOW = Duration.ofMinutes(10);

    private final AccessTokenVerifier identities;
    private final WithdrawalStorePort accounts;
    private final SessionStorePort sessions;
    private final LoginPasswordVerifier passwords;
    private final Clock clock;

    public WithdrawalService(AccessTokenVerifier identities, WithdrawalStorePort accounts,
            SessionStorePort sessions, LoginPasswordVerifier passwords, Clock clock) {
        this.identities = identities;
        this.accounts = accounts;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
    }

    /** {@code password} is null for social accounts. */
    @Override
    public void withdraw(String accessToken, String password) {
        AccessTokenVerifier.Identity identity;
        try {
            identity = identities.verify(accessToken);
        } catch (AccessTokenVerifier.InvalidAccessTokenException exception) {
            throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED, exception);
        }
        if (password != null && password.length() > 512) {
            throw new WithdrawalException(Error.INVALID_PASSWORD);
        }
        try {
            accounts.withdraw(identity.accountId(), stored -> {
                if (sessions.check(identity.accountId(), identity.sessionId()) != SessionStatus.ACTIVE) {
                    throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
                }
                String storedHash = stored.passwordHash();
                if (stored.socialOnly()) {
                    if (identity.issuedAt().plus(SOCIAL_REAUTHENTICATION_WINDOW).isBefore(clock.instant())) {
                        throw new WithdrawalException(Error.REAUTHENTICATION_REQUIRED);
                    }
                } else if (storedHash == null || storedHash.isEmpty() || password == null || password.isEmpty()
                        || !passwords.matches(PasswordNormalization.normalize(password), storedHash)) {
                    // A NULL or empty hash is never treated as passwordless unless the account is social-only.
                    throw new WithdrawalException(Error.INVALID_PASSWORD);
                }
                sessions.revokeAll(identity.accountId());
            });
        } catch (SessionStorePort.UnavailableException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
