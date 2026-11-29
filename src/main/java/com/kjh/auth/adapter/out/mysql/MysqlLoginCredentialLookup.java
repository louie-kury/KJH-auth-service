package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.domain.model.LoginId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;
import java.util.UUID;

public final class MysqlLoginCredentialLookup implements LoginCredentialLookup {
    private static final Logger LOGGER = LoggerFactory.getLogger(MysqlLoginCredentialLookup.class);

    private final JdbcClient jdbc;

    public MysqlLoginCredentialLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Credential> findByLoginId(LoginId loginId) {
        try {
            return jdbc.sql("""
                    SELECT a.id, a.uuid, c.password_hash, a.status = 'ACTIVE' AND a.deleted_at IS NULL AS eligible
                    FROM login_credential c
                    JOIN account a ON a.id = c.account_id
                    WHERE c.login_id = :loginId
                    """)
                    .param("loginId", loginId.value())
                    .query((row, rowNumber) -> new Credential(row.getLong("id"), UUID.fromString(row.getString("uuid")),
                            row.getString("password_hash"), row.getBoolean("eligible")))
                    .optional();
        } catch (DataAccessException exception) {
            LOGGER.warn("Login credential lookup failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }
}
