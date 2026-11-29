package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.port.out.LoginCredentialCommit;
import com.kjh.auth.application.service.LoginCredentialVerifier.VerifiedCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

public final class MysqlLoginCredentialCommit implements LoginCredentialCommit {
    private static final Logger LOGGER = LoggerFactory.getLogger(MysqlLoginCredentialCommit.class);
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public MysqlLoginCredentialCommit(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean commit(VerifiedCredentials credentials) {
        try {
            Boolean committed = transaction.execute(status -> {
                if (!lockAndMatch(credentials)) {
                    return false;
                }
                if (credentials.replacementPasswordHash() != null) {
                    updateHash(credentials);
                }
                return true;
            });
            return Boolean.TRUE.equals(committed);
        } catch (DataAccessException | TransactionException exception) {
            LOGGER.warn("Login credential commit failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }

    private boolean lockAndMatch(VerifiedCredentials credentials) {
        return jdbc.sql("""
                SELECT a.uuid, c.password_hash
                FROM account a
                JOIN login_credential c ON c.account_id = a.id
                WHERE a.id = :accountId AND a.status = 'ACTIVE' AND a.deleted_at IS NULL
                FOR UPDATE
                """)
                .param("accountId", credentials.accountId())
                .query((row, rowNumber) -> credentials.accountUuid().toString().equalsIgnoreCase(row.getString("uuid"))
                        && credentials.verifiedPasswordHash().equals(row.getString("password_hash")))
                .optional()
                .orElse(false);
    }

    private void updateHash(VerifiedCredentials credentials) {
        int updated = jdbc.sql("""
                UPDATE login_credential
                SET password_hash = :replacementHash, updated_at = CURRENT_TIMESTAMP
                WHERE account_id = :accountId
                """)
                .param("accountId", credentials.accountId())
                .param("replacementHash", credentials.replacementPasswordHash())
                .update();
        if (updated != 1) {
            throw new UnavailableException(new IllegalStateException("Login rehash did not update exactly one row"));
        }
    }
}
