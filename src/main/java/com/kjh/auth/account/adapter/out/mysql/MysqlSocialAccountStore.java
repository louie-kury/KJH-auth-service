package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.login.application.port.out.SocialAccountStore;
import com.kjh.auth.login.application.port.out.SocialIdentityPort.SocialIdentity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import jakarta.persistence.PersistenceException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

public final class MysqlSocialAccountStore implements SocialAccountStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(MysqlSocialAccountStore.class);
    private static final String USER_TYPE = "CAREGIVER";
    private static final int MYSQL_DUPLICATE_ENTRY = 1062;

    private final AccountRepository accounts;
    private final SocialAuthRepository socialAuths;
    private final UserProfileRepository profiles;
    private final TransactionTemplate transaction;

    public MysqlSocialAccountStore(AccountRepository accounts, SocialAuthRepository socialAuths,
            UserProfileRepository profiles, PlatformTransactionManager transactions) {
        this.accounts = accounts;
        this.socialAuths = socialAuths;
        this.profiles = profiles;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public LinkedAccount resolve(SocialIdentity identity, Email email, String name, Nickname nickname) {
        try {
            try {
                return resolveOnce(identity, email, name, nickname);
            } catch (DataAccessException | TransactionException | PersistenceException exception) {
                if (!isDuplicateEntry(exception)) {
                    throw exception;
                }
                // A concurrent request stored the same link or email first; its commit decides the result.
                return resolveOnce(identity, email, name, nickname);
            }
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            throw unavailable("Social account resolution", exception);
        }
    }

    private static boolean isDuplicateEntry(RuntimeException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getErrorCode() == MYSQL_DUPLICATE_ENTRY) {
                return true;
            }
        }
        return false;
    }

    private LinkedAccount resolveOnce(SocialIdentity identity, Email email, String name, Nickname nickname) {
        return transaction.execute(status -> {
            var link = socialAuths.findLink(identity.provider().id(), identity.providerId());
            if (link.isPresent()) {
                AccountEntity account = link.get().account();
                return new LinkedAccount(account.id(), UUID.fromString(account.uuid()), false);
            }
            if (email == null) {
                throw new EmailRequiredException();
            }
            if (accounts.existsByEmail(email.value())) {
                throw new EmailAlreadyRegisteredException();
            }
            String uuid = UUID.randomUUID().toString();
            // Social signup has no terms step or caregiver contact details.
            AccountEntity account = accounts.save(new AccountEntity(uuid, email.value(), Account.ACTIVE_STATUS, name,
                    null, null, null, null, false));
            socialAuths.save(new SocialAuthEntity(account, identity.provider().id(), identity.providerId()));
            profiles.save(new UserProfileEntity(account, nickname.value(), USER_TYPE));
            return new LinkedAccount(account.id(), UUID.fromString(uuid), true);
        });
    }

    @Override
    public Optional<Boolean> createSessionIfLinked(LinkedAccount linked, SocialIdentity identity,
            BooleanSupplier createSession) {
        try {
            return transaction.execute(status -> {
                // The account lock orders this check against withdrawal, which removes the link.
                AccountEntity account = accounts.findByIdForUpdate(linked.id()).orElse(null);
                if (account == null || !Account.canLogin(account.matchesActiveStatus(), account.deletedAt())
                        || !linked.uuid().toString().equalsIgnoreCase(account.uuid())
                        || !socialAuths.linked(linked.id(), identity.provider().id(), identity.providerId())) {
                    return Optional.empty();
                }
                return Optional.of(createSession.getAsBoolean());
            });
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            throw unavailable("Social login session finalization", exception);
        }
    }

    private static UnavailableException unavailable(String operation, RuntimeException exception) {
        LOGGER.warn("{} failed ({})", operation, exception.getClass().getSimpleName());
        return new UnavailableException(exception);
    }
}
