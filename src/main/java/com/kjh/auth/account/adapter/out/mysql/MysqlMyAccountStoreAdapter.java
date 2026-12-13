package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.exception.MyAccountException.Error;
import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.out.MyAccountStorePort;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import jakarta.persistence.PersistenceException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

public final class MysqlMyAccountStoreAdapter implements MyAccountStorePort {
    private final AccountRepository accounts;
    private final TransactionTemplate transaction;

    public MysqlMyAccountStoreAdapter(AccountRepository accounts, PlatformTransactionManager transactions) {
        this.accounts = accounts;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<MyAccountResult> findActive(UUID accountId) {
        try {
            return accounts.findMyAccount(accountId.toString()).map(account -> new MyAccountResult(accountId,
                    account.loginId(), account.name(), account.phoneNumber(), account.email(), account.address(),
                    account.gender(), account.birthDate()));
        } catch (DataAccessException exception) {
            throw new MyAccountException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public MyAccountResult updateActive(UUID accountId, UpdateMyAccountCommand command) {
        try {
            return transaction.execute(status -> {
                // Withdrawal locks the same row before anonymizing personal data.
                var account = accounts.findByUuidForUpdate(accountId.toString())
                        .orElseThrow(() -> new MyAccountException(Error.AUTHENTICATION_REQUIRED));
                if (!account.activeForProfileSetup()) {
                    throw new MyAccountException(Error.AUTHENTICATION_REQUIRED);
                }
                account.updatePersonalInfo(command.name(), command.phoneNumber(), command.address());
                accounts.flush();
                return findActive(accountId)
                        .orElseThrow(() -> new MyAccountException(Error.AUTHENTICATION_REQUIRED));
            });
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            throw new MyAccountException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }
}
