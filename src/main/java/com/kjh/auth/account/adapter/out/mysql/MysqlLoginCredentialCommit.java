package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.account.domain.Account;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class MysqlLoginCredentialCommit implements LoginCredentialCommit {
    private static final Logger LOGGER = LoggerFactory.getLogger(MysqlLoginCredentialCommit.class);
    private final AccountRepository accounts;
    private final LoginCredentialRepository credentials;
    private final TransactionTemplate transaction;

    public MysqlLoginCredentialCommit(AccountRepository accounts, LoginCredentialRepository credentials,
            PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.credentials = credentials;
        transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean commit(CommitRequest verified) {
        try {
            Boolean committed = transaction.execute(status -> {
                LoginCredentialEntity credential = lockCurrentCredentials(verified);
                if (credential == null) {
                    return false;
                }
                if (verified.replacementPasswordHash() != null) {
                    credential.updatePasswordHash(verified.replacementPasswordHash());
                }
                return true;
            });
            return Boolean.TRUE.equals(committed);
        } catch (DataAccessException | TransactionException exception) {
            LOGGER.warn("Login credential commit failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }

    @Override
    public Optional<Boolean> createSessionIfCurrent(CommitRequest verified, BooleanSupplier createSession) {
        try {
            return transaction.execute(status -> {
                if (lockCurrentCredentials(verified) == null) {
                    return Optional.empty();
                }
                return Optional.of(createSession.getAsBoolean());
            });
        } catch (DataAccessException | TransactionException exception) {
            LOGGER.warn("Login session finalization failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }

    private LoginCredentialEntity lockCurrentCredentials(CommitRequest verified) {
        AccountEntity account = accounts.findByIdForUpdate(verified.accountId()).orElse(null);
        if (account == null || !Account.canLogin(account.matchesActiveStatus(), account.deletedAt())
                || !verified.accountUuid().toString().equalsIgnoreCase(account.uuid())) {
            return null;
        }
        LoginCredentialEntity credential = credentials.findByAccountIdForUpdate(verified.accountId()).orElse(null);
        if (credential == null || !verified.verifiedPasswordHash().equals(credential.passwordHash())) {
            return null;
        }
        return credential;
    }
}
