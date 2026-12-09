package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore.Grant;
import com.kjh.auth.recovery.application.port.out.PasswordResetCommitPort;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

public final class MysqlPasswordResetCommitAdapter implements PasswordResetCommitPort {
    private final AccountRepository accounts;
    private final LoginCredentialRepository credentials;
    private final SessionStorePort sessions;
    private final TransactionTemplate transaction;

    public MysqlPasswordResetCommitAdapter(AccountRepository accounts, LoginCredentialRepository credentials,
            SessionStorePort sessions, PlatformTransactionManager transactions) {
        this.accounts = accounts;
        this.credentials = credentials;
        this.sessions = sessions;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void reset(Grant grant, String passwordHash) {
        try {
            Boolean reset = transaction.execute(status -> {
                AccountEntity account = accounts.findByUuidForUpdate(grant.accountId().toString()).orElse(null);
                if (account == null || !account.activeForProfileSetup()
                        || !grant.email().value().equalsIgnoreCase(account.email())) {
                    return false;
                }
                LoginCredentialEntity credential = credentials.findByAccountIdForUpdate(account.id()).orElse(null);
                if (credential == null || credential.passwordHash() == null || credential.passwordHash().isEmpty()
                        || !grant.loginId().value().equalsIgnoreCase(credential.loginId())) {
                    return false;
                }
                sessions.revokeAll(grant.accountId());
                credential.updatePasswordHash(passwordHash);
                return true;
            });
            if (!Boolean.TRUE.equals(reset)) {
                throw new PasswordResetException(Error.INVALID_RESET_TOKEN);
            }
        } catch (DataAccessException | TransactionException | SessionStorePort.UnavailableException exception) {
            throw new PasswordResetException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
