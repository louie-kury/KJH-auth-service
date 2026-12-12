package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.exception.MyAccountException.Error;
import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.out.MyAccountLookupPort;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;

public final class MysqlMyAccountLookup implements MyAccountLookupPort {
    private final AccountRepository accounts;

    public MysqlMyAccountLookup(AccountRepository accounts) {
        this.accounts = accounts;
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
}
