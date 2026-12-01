package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.entity.AccountEntity;
import com.kjh.auth.adapter.out.mysql.entity.LoginCredentialEntity;
import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;

import com.kjh.auth.application.port.out.LoginCredentialCommit;
import com.kjh.auth.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.domain.model.Account;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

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
                AccountEntity account = accounts.findByIdForUpdate(verified.accountId()).orElse(null);
                if (account == null || !Account.canLogin(account.matchesActiveStatus(), account.deletedAt())
                        || !verified.accountUuid().toString().equalsIgnoreCase(account.uuid())) {
                    return false;
                }
                LoginCredentialEntity credential = credentials.findByAccountIdForUpdate(verified.accountId())
                        .orElse(null);
                if (credential == null || !verified.verifiedPasswordHash().equals(credential.passwordHash())) {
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
}
