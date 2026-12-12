package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

public final class ProfileSetupStoreAdapter implements ProfileSetupStore {
    private final AccountRepository accounts;
    private final LoginCredentialRepository credentials;
    private final UserProfileRepository profiles;
    private final TransactionTemplate transaction;

    public ProfileSetupStoreAdapter(AccountRepository accounts, LoginCredentialRepository credentials,
            UserProfileRepository profiles, PlatformTransactionManager manager) {
        this.accounts = accounts;
        this.credentials = credentials;
        this.profiles = profiles;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<String> findUuidByLoginId(String loginId) {
        try {
            return credentials.findForLogin(loginId).map(LoginCredentialSnapshot::accountUuid);
        } catch (DataAccessException exception) {
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public CaregiverSignupResult updateLocked(String uuid, UnaryOperator<Setup> operation) {
        try {
            return transaction.execute(tx -> {
                AccountEntity account = accounts.findByUuidForUpdate(uuid)
                        .orElseThrow(() -> new CaregiverSignupException(Error.SERVICE_UNAVAILABLE));
                // Social accounts have no login credential.
                LoginCredentialEntity credential = credentials.findByAccountIdForUpdate(account.id()).orElse(null);
                UserProfileEntity profile = profiles.findByAccountUuid(uuid)
                        .orElseThrow(() -> new CaregiverSignupException(Error.SERVICE_UNAVAILABLE));
                Setup setup = new Setup(uuid, credential == null ? null : credential.loginId(), account.email(),
                        credential == null ? null : credential.passwordHash(), profile.nickname(),
                        account.profileSetupStatus(), account.activeForProfileSetup());
                Setup updated = operation.apply(setup);
                account.updateProfileSetupStatus(updated.status());
                profile.updateNickname(updated.nickname());
                return new CaregiverSignupResult(uuid, setup.loginId(), updated.nickname(), updated.status());
            });
        } catch (DataAccessException | TransactionException exception) {
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public long pendingUpperId() {
        try {
            return accounts.findPendingUpperId();
        } catch (DataAccessException exception) {
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public List<PendingAccount> pendingAfter(long afterId, long upperId, int limit) {
        try {
            return accounts.findPendingAfter(afterId, upperId, PageRequest.of(0, limit)).stream()
                    .map(account -> new PendingAccount(account.id(), account.uuid())).toList();
        } catch (DataAccessException exception) {
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
    }
}
