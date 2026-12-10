package com.kjh.auth.withdrawal.application.service;

import com.kjh.auth.account.domain.PasswordNormalization;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.in.WithdrawAccountUseCase;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalIdentityPort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;

public final class WithdrawalService implements WithdrawAccountUseCase {
    private final WithdrawalIdentityPort identities;
    private final WithdrawalStorePort accounts;
    private final SessionStorePort sessions;
    private final LoginPasswordVerifier passwords;

    public WithdrawalService(WithdrawalIdentityPort identities, WithdrawalStorePort accounts,
            SessionStorePort sessions, LoginPasswordVerifier passwords) {
        this.identities = identities;
        this.accounts = accounts;
        this.sessions = sessions;
        this.passwords = passwords;
    }

    @Override
    public void withdraw(String accessToken, String password) {
        var identity = identities.authenticate(accessToken);
        if (password == null || password.isEmpty() || password.length() > 512) {
            throw new WithdrawalException(Error.INVALID_PASSWORD);
        }
        try {
            accounts.withdraw(identity.accountId(), storedHash -> {
                if (sessions.check(identity.accountId(), identity.sessionId()) != SessionStatus.ACTIVE) {
                    throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
                }
                if (storedHash == null || storedHash.isEmpty()) {
                    throw new WithdrawalException(Error.WITHDRAWAL_NOT_ALLOWED);
                }
                if (!passwords.matches(PasswordNormalization.normalize(password), storedHash)) {
                    throw new WithdrawalException(Error.INVALID_PASSWORD);
                }
                sessions.revokeAll(identity.accountId());
            });
        } catch (SessionStorePort.UnavailableException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
