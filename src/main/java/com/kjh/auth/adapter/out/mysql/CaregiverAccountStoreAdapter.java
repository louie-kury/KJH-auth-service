package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.entity.AccountEntity;
import com.kjh.auth.adapter.out.mysql.entity.LoginCredentialEntity;
import com.kjh.auth.adapter.out.mysql.entity.UserProfileEntity;
import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.application.port.out.CaregiverAccountStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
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

    private final AccountRepository accounts;
    private final LoginCredentialRepository credentials;
    private final UserProfileRepository profiles;
    private final TransactionTemplate transaction;

    public CaregiverAccountStoreAdapter(AccountRepository accounts, LoginCredentialRepository credentials,
            UserProfileRepository profiles, PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.credentials = credentials;
        this.profiles = profiles;
        transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public CaregiverSignupResult save(CaregiverSignupCommand command, String passwordHash) {
        try {
            return transaction.execute(status -> {
                String uuid = UUID.randomUUID().toString();
                AccountEntity account = accounts.save(new AccountEntity(command, uuid));
                credentials.save(new LoginCredentialEntity(account, command.loginId().value(), passwordHash));
                profiles.save(new UserProfileEntity(account, command.nickname().value()));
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
