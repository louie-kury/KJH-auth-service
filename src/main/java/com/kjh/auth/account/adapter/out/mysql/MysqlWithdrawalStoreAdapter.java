package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort.StoredCredentials;
import jakarta.persistence.PersistenceException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

public final class MysqlWithdrawalStoreAdapter implements WithdrawalStorePort {
    private final AccountRepository accounts;
    private final LoginCredentialRepository credentials;
    private final UserProfileRepository profiles;
    private final SocialAuthRepository socialAuths;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public MysqlWithdrawalStoreAdapter(AccountRepository accounts, LoginCredentialRepository credentials,
            UserProfileRepository profiles, SocialAuthRepository socialAuths, PlatformTransactionManager transactions,
            Clock clock) {
        this.accounts = accounts;
        this.credentials = credentials;
        this.profiles = profiles;
        this.socialAuths = socialAuths;
        this.clock = clock;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void withdraw(UUID accountId, Consumer<StoredCredentials> authorize) {
        try {
            transaction.executeWithoutResult(status -> {
                var account = accounts.findByUuidForUpdate(accountId.toString())
                        .orElseThrow(() -> new WithdrawalException(Error.AUTHENTICATION_REQUIRED));
                if (!account.activeForProfileSetup()) {
                    throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
                }
                var credential = credentials.findByAccountIdForUpdate(account.id()).orElse(null);
                var profile = profiles.findByAccountUuid(accountId.toString());
                authorize.accept(credential != null
                        ? new StoredCredentials(credential.passwordHash(), false)
                        : new StoredCredentials(null, socialAuths.existsForAccount(account.id())));
                var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
                account.withdraw(now);
                if (credential != null) {
                    credential.withdraw(accountId.toString());
                }
                profile.ifPresent(UserProfileEntity::withdraw);
                // Unlinking lets the same provider account sign up again.
                socialAuths.deleteByAccountId(account.id());
            });
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public long pendingUpperId() {
        try {
            return accounts.findWithdrawalUpperId();
        } catch (DataAccessException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public List<PendingWithdrawal> pendingAfter(long afterId, long upperId, int limit) {
        try {
            return accounts.findWithdrawalsAfter(afterId, upperId, PageRequest.of(0, limit)).stream()
                    .map(account -> new PendingWithdrawal(account.id(), UUID.fromString(account.uuid()))).toList();
        } catch (DataAccessException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public void completeCleanup(UUID accountId) {
        try {
            transaction.executeWithoutResult(status -> accounts.findByUuidForUpdate(accountId.toString())
                    .filter(AccountEntity::withdrawn).ifPresent(AccountEntity::completeWithdrawalCleanup));
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            throw new WithdrawalException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
