package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.out.PasswordResetAccountLookup;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;

public final class MysqlPasswordResetAccountLookup implements PasswordResetAccountLookup {
    private final LoginCredentialRepository credentials;

    public MysqlPasswordResetAccountLookup(LoginCredentialRepository credentials) {
        this.credentials = credentials;
    }

    @Override
    public Optional<UUID> find(LoginId loginId, Email email) {
        try {
            return credentials.findPasswordResetAccount(loginId.value(), email.value()).map(UUID::fromString);
        } catch (DataAccessException exception) {
            throw new PasswordResetException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
