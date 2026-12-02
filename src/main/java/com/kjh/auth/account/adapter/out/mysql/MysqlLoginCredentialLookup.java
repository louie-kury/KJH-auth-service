package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.login.application.port.out.LoginCredentialLookup;
import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.LoginId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

import java.util.Optional;
import java.util.UUID;

public final class MysqlLoginCredentialLookup implements LoginCredentialLookup {
    private static final Logger LOGGER = LoggerFactory.getLogger(MysqlLoginCredentialLookup.class);

    private final LoginCredentialRepository credentials;

    public MysqlLoginCredentialLookup(LoginCredentialRepository credentials) {
        this.credentials = credentials;
    }

    @Override
    public Optional<Credential> findByLoginId(LoginId loginId) {
        try {
            return credentials.findForLogin(loginId.value())
                    .map(credential -> new Credential(credential.accountId(), UUID.fromString(credential.accountUuid()),
                            credential.passwordHash(),
                            Account.canLogin(credential.matchesActiveStatus(), credential.deletedAt())));
        } catch (DataAccessException exception) {
            LOGGER.warn("Login credential lookup failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }
}
