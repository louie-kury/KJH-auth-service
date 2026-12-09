package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.out.RecoveryAccountLookup;
import java.util.Optional;
import org.springframework.dao.DataAccessException;

public final class MysqlRecoveryAccountLookup implements RecoveryAccountLookup {
    private final LoginCredentialRepository credentials;

    public MysqlRecoveryAccountLookup(LoginCredentialRepository credentials) {
        this.credentials = credentials;
    }

    @Override
    public Optional<String> findLoginId(Email email) {
        try {
            return credentials.findRecoverableLoginId(email.value());
        } catch (DataAccessException exception) {
            throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0, exception);
        }
    }
}
