package com.kjh.auth.account.application.port.out;

import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import java.util.Optional;
import java.util.UUID;

public interface MyAccountStorePort {
    /** Empty unless the account is ACTIVE and not withdrawn. Never reads the password hash. */
    Optional<MyAccountResult> findActive(UUID accountId);

    /** Locks and rechecks the active account, commits all supplied fields, or rolls back on failure. */
    MyAccountResult updateActive(UUID accountId, UpdateMyAccountCommand command);
}
