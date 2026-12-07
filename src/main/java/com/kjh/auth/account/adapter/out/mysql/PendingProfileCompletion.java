package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.login.application.port.out.CompletePendingProfilePort;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

public final class PendingProfileCompletion implements CompletePendingProfilePort {
    private final AccountRepository accounts;
    private final MemberProfilePort profiles;
    private final TransactionTemplate transaction;

    public PendingProfileCompletion(AccountRepository accounts, MemberProfilePort profiles,
            PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.profiles = profiles;
        transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean completeIfPresent(long accountId, UUID accountUuid) {
        AccountEntity current = accounts.findById(accountId).orElse(null);
        if (!canComplete(current, accountUuid) || current.profileSetupStatus() != ProfileSetupStatus.PENDING) {
            return false;
        }
        if (!profiles.profileExists(accountUuid.toString())) {
            return false;
        }
        Boolean completed = transaction.execute(status -> {
            AccountEntity account = accounts.findByIdForUpdate(accountId).orElse(null);
            if (!canComplete(account, accountUuid)) {
                return false;
            }
            if (account.profileSetupStatus() == ProfileSetupStatus.COMPLETED) {
                return true;
            }
            if (account.profileSetupStatus() != ProfileSetupStatus.PENDING) {
                return false;
            }
            account.updateProfileSetupStatus(ProfileSetupStatus.COMPLETED);
            return true;
        });
        return Boolean.TRUE.equals(completed);
    }

    private static boolean canComplete(AccountEntity account, UUID accountUuid) {
        return account != null && account.activeForProfileSetup()
                && account.uuid().equalsIgnoreCase(accountUuid.toString());
    }
}
