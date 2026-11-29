package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.application.port.out.CaregiverAccountStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public final class CaregiverAccountStoreAdapter implements CaregiverAccountStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(CaregiverAccountStoreAdapter.class);
    private static final int MYSQL_DUPLICATE_ENTRY = 1062;
    private static final Pattern DUPLICATE_KEY = Pattern.compile(" for key '(?:[^'.]+\\.)?([^'.]+)'$");
    private static final Map<String, Error> DUPLICATE_ERRORS = Map.of(
            "uk_account_email", Error.EMAIL_ALREADY_EXISTS,
            "uk_login_id", Error.LOGIN_ID_ALREADY_EXISTS,
            "uk_profile_nickname", Error.NICKNAME_ALREADY_EXISTS);

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public CaregiverAccountStoreAdapter(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public CaregiverSignupResult save(CaregiverSignupCommand command, String passwordHash) {
        try {
            return transaction.execute(status -> {
                String uuid = UUID.randomUUID().toString();
                Number accountId = insertAccount(command, uuid);
                jdbc.sql("""
                        INSERT INTO login_credential (account_id, login_id, password_hash, created_at, updated_at)
                        VALUES (:accountId, :loginId, :passwordHash, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """)
                        .param("accountId", accountId)
                        .param("loginId", command.loginId().value())
                        .param("passwordHash", passwordHash)
                        .update();
                jdbc.sql("""
                        INSERT INTO user_profile (account_id, nickname, user_type, created_at, updated_at)
                        VALUES (:accountId, :nickname, 'CAREGIVER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """)
                        .param("accountId", accountId)
                        .param("nickname", command.nickname().value())
                        .update();
                return new CaregiverSignupResult(uuid, command.loginId().value(), command.nickname().value());
            });
        } catch (DataAccessException | TransactionException exception) {
            Error duplicate = duplicateError(exception);
            if (duplicate != null) {
                throw new CaregiverSignupException(duplicate);
            }
            LOGGER.warn("Caregiver account storage failed ({})", exception.getClass().getSimpleName());
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
    }

    private Number insertAccount(CaregiverSignupCommand command, String uuid) {
        var keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO account (uuid, status, name, phone_number, gender, birth_date,
                    address, email, terms_agreed, created_at, updated_at)
                VALUES (:uuid, 'ACTIVE', :name, :phoneNumber, :gender, :birthDate,
                    :address, :email, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """)
                .param("uuid", uuid)
                .param("name", command.name())
                .param("phoneNumber", command.phoneNumber())
                .param("gender", command.gender().name())
                .param("birthDate", command.birthDate())
                .param("address", command.address())
                .param("email", command.email().value())
                .update(keys, "id");
        Number accountId = keys.getKey();
        if (accountId == null) {
            LOGGER.warn("Caregiver account insert returned no generated ID");
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
        return accountId.longValue();
    }

    private static Error duplicateError(RuntimeException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getErrorCode() == MYSQL_DUPLICATE_ENTRY
                    && sql.getMessage() != null) {
                var key = DUPLICATE_KEY.matcher(sql.getMessage());
                if (key.find()) {
                    return DUPLICATE_ERRORS.get(key.group(1));
                }
            }
        }
        return null;
    }
}
